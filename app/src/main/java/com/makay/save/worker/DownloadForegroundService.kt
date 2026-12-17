package com.makay.save.worker

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.makay.save.MainActivity
import com.makay.save.MakaySaveApplication
import com.makay.save.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Aktif indirmeler sırasında ön plan bildirimi gösterir: süreç öldürülmesin,
 * kullanıcı ilerlemeyi görsün. İlk kayıt başladığında [start], kuyruk boşalınca [stop].
 */
class DownloadForegroundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectJob: Job? = null

    companion object {
        private const val NOTIFICATION_ID = 0x4D53 // "MS"
        private const val ACTION_START = "com.makay.save.action.START_DOWNLOAD_FG"
        private const val ACTION_STOP = "com.makay.save.action.STOP_DOWNLOAD_FG"

        fun start(context: Context) {
            runCatching {
                val intent = Intent(context, DownloadForegroundService::class.java).setAction(ACTION_START)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent) else context.startService(intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, DownloadForegroundService::class.java))
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundCompat(buildNotification("İndirme hazırlanıyor…", 0))
        startObserving()
        return START_STICKY
    }

    private fun startForegroundCompat(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            // Android 12+ arka planda FGS başlatma kısıtı (uygulama önde ise sorun olmaz)
            com.makay.save.util.SoftErrorLogger.warn("FgService", "startForeground başarısız", e)
        }
    }

    private fun startObserving() {
        if (collectJob != null) return
        try {
            val engine = DownloadManagerEngine.get(applicationContext)
            collectJob = scope.launch {
                engine.active.collectLatest { active ->
                    if (active.isEmpty()) {
                        // Aktif kalmadıysa bir süre sonra servisten çık
                        stopSelfSafely()
                    } else {
                        val first = active.values.first()
                        val percent = first.progress.coerceIn(0, 100)
                        val title = if (active.size > 1) "${active.size} dosya indiriliyor" else first.fileName.ifBlank { "Medya indiriliyor" }
                        updateNotification(title, percent, first)
                    }
                }
            }
        } catch (e: Exception) {
            com.makay.save.util.SoftErrorLogger.warn("FgService", "observe başarısız", e)
        }
    }

    private fun stopSelfSafely() {
        runCatching {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun buildNotification(title: String, percent: Int): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(this, MakaySaveApplication.NOTIF_CHANNEL_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(title)
            .setContentIntent(pending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        if (percent in 1..99) {
            builder.setProgress(100, percent, false)
        } else if (percent <= 0) {
            builder.setProgress(0, 0, true)
        } else {
            builder.setProgress(0, 0, false)
        }
        return builder.build()
    }

    private fun updateNotification(title: String, percent: Int, active: DownloadManagerEngine.ActiveDownload) {
        runCatching {
            val manager = getSystemService(NotificationManager::class.java)
            val text = if (active.total > 0) {
                "${com.makay.save.util.FormatUtils.bytes(active.bytes)} / ${com.makay.save.util.FormatUtils.bytes(active.total)} · %$percent"
            } else {
                "%$percent"
            }
            manager?.notify(NOTIFICATION_ID, buildNotification("$title · $text", percent))
        }
    }

    override fun onDestroy() {
        collectJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }
}
