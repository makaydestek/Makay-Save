package com.makay.save.worker

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.makay.save.data.DownloadsRepository
import com.makay.save.data.AppSettingsStore
import com.makay.save.data.model.DownloadRecord
import com.makay.save.data.model.MediaType
import com.makay.save.data.model.SaveSettings
import com.makay.save.data.model.SocialPlatform
import com.makay.save.net.Http
import com.makay.save.util.FormatUtils
import com.makay.save.util.MediaStoreSaver
import com.makay.save.util.SoftErrorLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * İndirme kuyruğu motoru (uygulama kapsamında tekil):
 *  - Eşzamanlılık sınırı, iptal, tekrar deneme, Wi-Fi kontrolü, yüzde ilerleme
 *  - Platforma göre oturum çerezleri (authedClient) — giriş gereken CDN'ler için
 */
class DownloadManagerEngine private constructor(private val app: Application) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Tekil depo: UI (SaveViewModel.graph.downloadsRepo) ile aynı örnek olmalı ki kuyruk görünür olsun. */
    private val downloadsRepo = DownloadsRepository.get(app)
    private val settingsStore = AppSettingsStore.get(app)

    data class ActiveDownload(val recordId: String, val fileName: String, val progress: Int, val bytes: Long, val total: Long, val platform: String)

    private val _active = MutableStateFlow<Map<String, ActiveDownload>>(emptyMap())
    val active: StateFlow<Map<String, ActiveDownload>> = _active.asStateFlow()

    /** Tamamlanan (done) kayıtların mesaj kuyruğu: UI anlık bildirim gösterebilsin. */
    private val _completed = MutableStateFlow<Pair<String, String>?>(null)
    val completedNotice: StateFlow<Pair<String, String>?> = _completed.asStateFlow()

    /** Hatalı kayıtlar için kısa bildirim (kayıt id -> hata mesajı). */
    private val _failed = MutableStateFlow<Pair<String, String>?>(null)
    val failedNotice: StateFlow<Pair<String, String>?> = _failed.asStateFlow()

    fun clearCompletedNotice() { _completed.value = null }
    fun clearFailedNotice() { _failed.value = null }

    private val jobs = mutableMapOf<String, Job>()
    private val runningJobs = java.util.concurrent.ConcurrentHashMap<String, Job>()
    private val paused = java.util.concurrent.atomic.AtomicBoolean(true)
    private val semaphore = java.util.concurrent.atomic.AtomicReference<Semaphore?>(null)
    private var configuredConcurrency = -1

    /** Son ilerleme DB yazma zamanı (her yüzde için DB yazmayı önle). */
    private val lastDbWrite = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val lastDbProgress = java.util.concurrent.ConcurrentHashMap<String, Int>()

    companion object {
        private const val MAX_ATTEMPTS = 3
        private const val TAG = "DownloadEngine"

        @Volatile
        private var instance: DownloadManagerEngine? = null

        fun get(context: Context): DownloadManagerEngine =
            instance ?: synchronized(this) {
                instance ?: DownloadManagerEngine(context.applicationContext as Application).also { instance = it }
            }
    }

    /** İndirme istemcisi: uygulama çerezleri + uzun okuma süresi. */
    private val client: OkHttpClient by lazy {
        Http.authedClient.newBuilder()
            .readTimeout(120, TimeUnit.SECONDS)
            .connectTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    /** Kuyruğu çalıştırır. */
    fun resume() {
        paused.set(false)
        scope.launch { pump() }
    }

    /** Uygulama arka plana giderken yeni başlatmaları durdurur; aktif indirmeler devam eder. */
    fun pause() {
        paused.set(true)
    }

    fun isPaused(): Boolean = paused.get()

    /** Kuyruğa yeni kayıtlar ekler (durum: queued) ve işlemeye başlar. */
    fun enqueue(records: List<DownloadRecord>) {
        if (records.isEmpty()) return
        scope.launch {
            downloadsRepo.addAll(records)
            paused.set(false)
            pump()
        }
    }

    private fun ensureSemaphore() {
        val desired = settingsStore.get().concurrentDownloads.coerceIn(1, 6)
        val current = semaphore.get()
        if (current == null || configuredConcurrency != desired) {
            configuredConcurrency = desired
            semaphore.set(Semaphore(desired))
        }
    }

    /** Kuyruktaki "queued" kayıtları başlatır (kapasite varsa). */
    private suspend fun pump() {
        if (paused.get()) return
        ensureSemaphore()
        val settings = settingsStore.get()
        if (settings.wifiOnly && !isWifiConnected()) {
            SoftErrorLogger.debug(TAG, "Wi-Fi yok; kuyruk bekliyor")
            return
        }
        val queued = downloadsRepo.getQueued()
        if (queued.isEmpty()) return
        val sem = semaphore.get() ?: return
        queued.forEach { record ->
            if (runningJobs.containsKey(record.id)) return@forEach
            val job = scope.launch {
                sem.withPermit { runRecord(record) }
            }
            runningJobs[record.id] = job
        }
    }

    /** Tek kayıt indirme denemesi (semaphore içinde çağrılır). */
    private suspend fun runRecord(record: DownloadRecord) {
        try {
            val settings = settingsStore.get()
            val displayName = buildFileName(record, settings.saveOriginalName)
            val updated = record.copy(
                status = DownloadRecord.STATUS_RUNNING, fileName = displayName, progress = 0, error = null
            )
            downloadsRepo.update(updated)
            updateActive(record.id, displayName, 0, 0, 0, record.platformId)

            val mime = MediaStoreSaver.resolveMime(record.type, extOf(record.url))
            var lastError: String? = null
            var done = false
            var attempt = 0
            while (attempt < MAX_ATTEMPTS && !done) {
                attempt++
                if (paused.get()) return
                try {
                    val saved = withContext(Dispatchers.IO) {
                        MediaStoreSaver.save(
                            context = app,
                            folder = settings.subFolder,
                            fileName = displayName,
                            type = record.type,
                            mime = mime,
                            input = { openStream(record, settings) { read, total -> onProgress(record, read, total) } }
                        )
                    }
                    downloadsRepo.update(
                        updated.copy(
                            status = DownloadRecord.STATUS_DONE,
                            progress = 100,
                            localPath = saved.displayPath,
                            mime = mime,
                            sizeBytes = saved.sizeBytes,
                            downloadedBytes = saved.sizeBytes,
                            completedAt = System.currentTimeMillis(),
                            error = null
                        )
                    )
                    removeActive(record.id)
                    _completed.value = (record.id to displayName)
                    done = true
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    lastError = e.message ?: e.javaClass.simpleName
                    SoftErrorLogger.warn(TAG, "İndirme hatası (deneme $attempt) ${record.url.take(80)}", e)
                    if (attempt < MAX_ATTEMPTS) delay(1200L * attempt)
                }
            }
            if (!done) {
                downloadsRepo.update(
                    updated.copy(
                        status = DownloadRecord.STATUS_FAILED,
                        error = lastError ?: "İndirme başarısız",
                        retryCount = record.retryCount + 1
                    )
                )
                _failed.value = (record.id to (lastError ?: "İndirme başarısız"))
                removeActive(record.id)
            }
        } finally {
            runningJobs.remove(record.id)
            // Slot boşaldı; sıradaki kaydı başlat
            scope.launch { pump() }
        }
    }

    /** Referer/çerez başlıklarıyla akış açar, ilerleme geri çağrısı yapar. */
    private fun openStream(
        record: DownloadRecord,
        settings: SaveSettings,
        onProgress: (Long, Long) -> Unit
    ): InputStream {
        val referer = record.permalink ?: record.sourceUrl ?: record.platform.webOrigin
        val request = Request.Builder()
            .url(record.url)
            .header("User-Agent", Http.MOBILE_UA)
            .header("Accept", "*/*")
            .header("Accept-Language", "tr-TR,tr;q=0.9,en;q=0.8")
            .apply {
                if (referer.isNotEmpty()) header("Referer", referer)
                if (record.platform == SocialPlatform.INSTAGRAM) {
                    header("X-IG-App-ID", "936619743392459")
                }
            }
            .build()
        val response = try {
            client.newCall(request).execute()
        } catch (e: Exception) {
            Http.client.newCall(request).execute()
        }
        if (!response.isSuccessful) {
            val code = response.code
            response.close()
            // 401/403/407/410: platform oturumu istiyor olabilir — oturumlu istemciyle bir kez daha dene
            if (DownloadRetryPolicy.isAuthRecoverable(code)) {
                val retry = runCatching { Http.authedClient.newCall(request).execute() }.getOrNull()
                if (retry != null && retry.isSuccessful) {
                    return wrapStream(retry, onProgress)
                }
                retry?.close()
            }
            throw IllegalStateException("HTTP $code: medya sunucusu isteği reddetti")
        }
        return wrapStream(response, onProgress)
    }

    private fun wrapStream(
        response: okhttp3.Response,
        onProgress: (Long, Long) -> Unit
    ): InputStream {
        val body = response.body ?: throw IllegalStateException("Boş yanıt gövdesi")
        val total = body.contentLength()
        val source = body.byteStream()
        return object : InputStream() {
            private var read = 0L
            private var lastReport = 0L

            override fun read(): Int {
                val b = source.read()
                if (b >= 0) {
                    read++
                    report()
                }
                return b
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val n = source.read(b, off, len)
                if (n > 0) {
                    read += n
                    report()
                }
                return n
            }

            private fun report() {
                val now = System.currentTimeMillis()
                if (now - lastReport < 150L) return
                lastReport = now
                onProgress(read, total)
            }

            override fun close() {
                onProgress(read, total)
                runCatching { source.close() }
                runCatching { response.close() }
            }
        }
    }


    private fun onProgress(record: DownloadRecord, read: Long, total: Long) {
        if (total <= 0) return
        val pct = ((read * 100) / total).toInt().coerceIn(0, 100)
        updateActive(record.id, record.fileName ?: "", pct, read, total, record.platformId)
        val last = lastDbWrite[record.id] ?: 0L
        val lastPct = lastDbProgress[record.id] ?: -1
        val now = System.currentTimeMillis()
        if (now - last > 650L || pct - lastPct >= 10 || pct >= 100) {
            lastDbWrite[record.id] = now
            lastDbProgress[record.id] = pct
            scope.launch { runCatching { downloadsRepo.updateProgress(record.id, pct, read, total) } }
        }
    }

    private fun updateActive(id: String, name: String, pct: Int, bytes: Long, total: Long, platform: String) {
        _active.value = _active.value + (id to ActiveDownload(id, name, pct, bytes, total, platform))
    }

    private fun removeActive(id: String) {
        _active.value = _active.value - id
        lastDbWrite.remove(id)
        lastDbProgress.remove(id)
    }

    fun cancel(recordId: String) {
        runningJobs.remove(recordId)?.cancel()
        scope.launch {
            downloadsRepo.updateStatus(recordId, DownloadRecord.STATUS_CANCELLED, "İptal edildi")
            removeActive(recordId)
        }
    }

    fun cancelAll() {
        runningJobs.values.forEach { it.cancel() }
        runningJobs.clear()
        scope.launch {
            downloadsRepo.getActive().forEach { r ->
                downloadsRepo.updateStatus(r.id, DownloadRecord.STATUS_CANCELLED, "İptal edildi")
            }
            _active.value = emptyMap()
        }
    }

    fun retry(record: DownloadRecord) {
        scope.launch {
            downloadsRepo.update(
                record.copy(
                    status = DownloadRecord.STATUS_QUEUED,
                    progress = 0,
                    downloadedBytes = 0,
                    error = null,
                    completedAt = null
                )
            )
            paused.set(false)
            pump()
        }
    }

    private fun buildFileName(record: DownloadRecord, original: Boolean): String = FileNaming.fileNameFor(record, original)

    private fun extOf(url: String): String = FileNaming.urlExtension(url)

    private fun isWifiConnected(): Boolean {
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    fun shutdown() {
        scope.cancel()
    }
}

/** İndirme kayıtları için dosya adlandırma yardımcıları. */
object FileNaming {
    private val KNOWN_EXT = setOf(
        "jpg", "jpeg", "png", "webp", "gif", "mp4", "mov", "webm", "mkv", "3gp",
        "mp3", "m4a", "aac", "ogg", "opus", "wav"
    )

    /** URL yolundan dosya uzantısını güvenle çıkarır (boşsa ""). */
    fun urlExtension(url: String): String {
        val path = runCatching { java.net.URI(url).path ?: url }.getOrDefault(url)
        val candidate = path.substringAfterLast('/').substringAfterLast('.', "").lowercase()
        return if (candidate in KNOWN_EXT) candidate else ""
    }

    /** Anlamlı ve benzersiz dosya adı (uzantı dahil) üretir. */
    fun fileNameFor(record: DownloadRecord, original: Boolean): String {
        val ext = urlExtension(record.url)
        val base = if (original && !record.caption.isNullOrBlank()) {
            FormatUtils.sanitizeFileName(record.caption, 60)
        } else {
            val user = record.username?.takeIf { it.isNotBlank() }?.let { "@$it" } ?: "@makay"
            val tag = when {
                record.platform.isGeneric -> "web"
                record.type == MediaType.VIDEO -> "video"
                record.type == MediaType.GIF -> "gif"
                record.type == MediaType.AUDIO -> "audio"
                else -> "photo"
            }
            "${record.platform.id}_${user}_${tag}_${record.createdAt / 1000}"
        }
        val safeBase = FormatUtils.sanitizeFileName(base, 70)
        return if (ext.isNotEmpty()) "$safeBase.$ext" else safeBase
    }
}


