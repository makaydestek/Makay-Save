package com.makay.save.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.makay.save.MakaySaveApplication
import com.makay.save.util.SoftErrorLogger
import java.util.concurrent.TimeUnit

/**
 * WorkManager tabanlı arka plan indirme kuyruğu.
 * Uygulama kapalıyken / süreç öldürüldükten sonra da bekleyen kuyruğu işlemek için kullanılır:
 * - [schedulePump] : süreç sonlandığında ve hâlâ `queued` kayıt varsa başlar
 * - [schedulePeriodic] : düzenli (15 dk) güvenlik ağı; üstelik ağ bağlantısı gerektirir
 *
 * Not: İndirmeler tamamen aynı [DownloadManagerEngine] kuyruğundan akar; bu worker sadece
 * kuyruğu "uyandırır" (yeni HTTP kodu yoktur).
 */
class QueuedDownloadWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? MakaySaveApplication ?: return Result.failure()
        val pending = app.downloadsRepo.getActive()
        if (pending.isEmpty()) return Result.success()
        SoftErrorLogger.debug("QueuedDownloadWorker", "Bekleyen kuyruk uyandırılıyor: ${pending.size}")
        app.engine.resume()
        // Kuyruk işlenirken worker'ı erken bitirmeden kısa süre bekle; asıl iş süreç-geneli motorda sürer.
        val deadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < deadline) {
            val active = app.engine.active.value
            if (active.isEmpty() && app.downloadsRepo.getActive().isEmpty()) break
            kotlinx.coroutines.delay(500)
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "makay_save_download_pump"
        private const val PERIODIC_NAME = "makay_save_download_periodic"
        private const val KEY_REASON = "reason"

        /** Bekleyen kuyruk varsa ağ bağlantısı gereken tek seferlik worker planlar. */
        fun schedulePump(context: Context, reason: String = "process") {
            runCatching {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val request = OneTimeWorkRequestBuilder<QueuedDownloadWorker>()
                    .setConstraints(constraints)
                    .setInputData(workDataOf(KEY_REASON to reason))
                    .addTag("makay_download_pump")
                    .build()
                WorkManager.getInstance(context).enqueueUniqueWork(
                    WORK_NAME, ExistingWorkPolicy.KEEP, request
                )
            }.onFailure { SoftErrorLogger.warn("QueuedDownloadWorker", "schedulePump başarısız", it) }
        }

        /** Düzenli (15 dk) güvenlik ağı: ağ varken bekleyen kuyruğu işler. */
        fun schedulePeriodic(context: Context) {
            runCatching {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val request = PeriodicWorkRequestBuilder<QueuedDownloadWorker>(15, TimeUnit.MINUTES)
                    .setConstraints(constraints)
                    .addTag("makay_download_periodic")
                    .build()
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    PERIODIC_NAME, ExistingPeriodicWorkPolicy.KEEP, request
                )
            }.onFailure { SoftErrorLogger.warn("QueuedDownloadWorker", "schedulePeriodic başarısız", it) }
        }

        fun cancelAll(context: Context) {
            runCatching {
                WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
                WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_NAME)
            }
        }
    }
}
