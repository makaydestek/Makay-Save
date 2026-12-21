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

    /**
     * Süresi dolmuş CDN URL'si için kaynağı yeniden çözer (403/410 vb.).
     * [MakaySaveApplication] tarafından bağlanır: bağlantıyı yeniden ayrıştırıp aynı medyanın
     * taze URL'sini döndürür. null dönerse kayıt başarısız sayılır.
     */
    @Volatile
    var reResolver: ((DownloadRecord) -> String?)? = null

    companion object {
        private const val MAX_ATTEMPTS = DownloadRetryPolicy.MAX_ATTEMPTS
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

    /** Yarım kalan indirmelerin `.part` dosyaları (Range ile devam için). */
    private val partialStore by lazy {
        PartialDownloadStore(java.io.File(app.filesDir, "download_partials"))
    }

    /** Kayıt silinmişse yetim `.part`/`.meta` dosyalarını temizler. */
    fun pruneOrphanPartials(validIds: Set<String>) = partialStore.prune(validIds)

    /** Dahili depolama (geçici .part dosyaları) boş bayt; bilinmiyorsa -1. */
    private fun internalFreeBytes(): Long = runCatching {
        android.os.StatFs(app.filesDir.absolutePath).availableBytes
    }.getOrDefault(-1L)

    /** Harici depolama (MediaStore hedefi) boş bayt; bilinmiyorsa -1. */
    private fun externalFreeBytes(): Long = runCatching {
        val ext = android.os.Environment.getExternalStorageDirectory()
        if (ext != null && ext.exists()) android.os.StatFs(ext.absolutePath).availableBytes else -1L
    }.getOrDefault(-1L)

    /** İki birimden küçük olan boş alanı döner (indirme her ikisine de yazacak). */
    private fun minFreeBytes(): Long {
        val a = internalFreeBytes()
        val b = externalFreeBytes()
        return when {
            a < 0 -> b
            b < 0 -> a
            else -> minOf(a, b)
        }
    }

    /** Tek kayıt indirme denemesi (semaphore içinde çağrılır). */
    private suspend fun runRecord(record: DownloadRecord) {
        try {
            val settings = settingsStore.get()
            // Daha önce yarım kalmış bir .part varsa ilerlemeyi oradan başlat
            val resumeBytes = partialStore.length(record.id)
            var current = record.copy(
                status = DownloadRecord.STATUS_RUNNING,
                fileName = buildFileName(record, settings.saveOriginalName),
                progress = 0,
                downloadedBytes = if (resumeBytes > 0) resumeBytes else 0L,
                error = null
            )
            val displayName = current.fileName ?: buildFileName(record, settings.saveOriginalName)
            downloadsRepo.update(current)
            updateActive(record.id, displayName, 0, resumeBytes, 0, current.platformId)

            // Disk alanı ön kontrolü: cihazda yer yoksa boşuna indirmeye başlama
            val startSpace = StoragePolicy.canStart(minFreeBytes())
            if (!startSpace.ok) {
                val msg = startSpace.message ?: "Depolama alanı yetersiz"
                downloadsRepo.update(
                    current.copy(status = DownloadRecord.STATUS_FAILED, error = msg, retryCount = record.retryCount + 1)
                )
                _failed.value = (record.id to msg)
                removeActive(record.id)
                return
            }

            var mime = MediaStoreSaver.resolveMime(current.type, extOf(current.url))
            var lastError: String? = null
            var done = false
            var attempt = 0
            var reResolveTried = false
            while (attempt < MAX_ATTEMPTS && !done) {
                attempt++
                if (paused.get()) return
                try {
                    val activeRecord = current
                    val saved = withContext(Dispatchers.IO) {
                        // 1) Yarım kalan dosyaya Range ile devam ederek indir (kaynak tüketilmez)
                        downloadToPartial(activeRecord, partialStore) { read, total ->
                            onProgress(activeRecord, read, total)
                        }
                        // 1b) Video-only akışsa ayrı ses akışını indirip MediaMuxer ile birleştir
                        ensureMuxedAudio(activeRecord, partialStore) { read, total ->
                            onProgress(activeRecord, read, total)
                        }
                        // 2) Tamamlanan .part dosyasını MediaStore'a kaydet
                        val result = MediaStoreSaver.save(
                            context = app,
                            folder = settings.subFolder,
                            fileName = displayName,
                            type = activeRecord.type,
                            mime = mime,
                            input = { partialStore.partFile(activeRecord.id).inputStream() },
                            caption = if (settings.saveMetadata) activeRecord.caption else null,
                            sourceUrl = if (settings.saveMetadata) activeRecord.permalink ?: activeRecord.sourceUrl else null
                        )
                        partialStore.discard(activeRecord.id)
                        result
                    }
                    downloadsRepo.update(
                        current.copy(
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
                } catch (ve: MediaValidationException) {
                    // Deterministik doğrulama hatası: aynı URL'yi tekrar denemek sonucu değiştirmez
                    lastError = ve.message ?: "İçerik doğrulaması başarısız"
                    SoftErrorLogger.warn(TAG, "İçerik doğrulama hatası ${current.url.take(80)}", ve)
                    partialStore.discard(current.id)
                    done = false
                    break
                } catch (se: InsufficientStorageException) {
                    // Disk doldu: .part korunur, kullanıcı yer açıp tekrar deneyebilir
                    lastError = se.message ?: "Depolama alanı yetersiz"
                    SoftErrorLogger.warn(TAG, "Depolama alanı yetersiz ${current.url.take(80)}", se)
                    done = false
                    break
                } catch (he: HttpStatusException) {
                    lastError = he.message ?: "HTTP ${he.code}"
                    SoftErrorLogger.warn(TAG, "İndirme HTTP ${he.code} (deneme $attempt) ${current.url.take(80)}", he)
                    // Süresi dolmuş / yetkisiz CDN URL'si: kaynağı bir kez yeniden çöz
                    if (!reResolveTried && he.code in EXPIRED_URL_CODES) {
                        reResolveTried = true
                        val newUrl = runCatching { reResolver?.invoke(current) }.getOrNull()
                        if (!newUrl.isNullOrBlank() && newUrl != current.url) {
                            current = current.copy(
                                url = newUrl,
                                originalName = FileNaming.originalNameFromUrl(newUrl) ?: current.originalName,
                                error = null
                            )
                            mime = MediaStoreSaver.resolveMime(current.type, extOf(current.url))
                            downloadsRepo.update(current)
                            SoftErrorLogger.debug(TAG, "URL yeniden çözüldü: ${current.url.take(80)}")
                            attempt-- // yeniden çözüm denemeyi tüketmesin
                            continue
                        }
                    }
                    // Geçici olmayan 4xx (404, 410 vb.) için tekrar denemek anlamsız
                    if (!DownloadRetryPolicy.isRetryableHttp(he.code) && he.code != 403) break
                    if (attempt < MAX_ATTEMPTS) delay(DownloadRetryPolicy.delayForAttempt(attempt))
                } catch (e: Exception) {
                    lastError = e.message ?: e.javaClass.simpleName
                    SoftErrorLogger.warn(TAG, "İndirme hatası (deneme $attempt) ${current.url.take(80)}", e)
                    if (attempt < MAX_ATTEMPTS) delay(DownloadRetryPolicy.delayForAttempt(attempt))
                }
            }
            if (!done) {
                downloadsRepo.update(
                    current.copy(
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

    /** Süresi dolmuş olabilecek CDN yanıtları: yeniden çözme denemesi yapılır. */
    private val EXPIRED_URL_CODES = setOf(401, 403, 404, 410)

    /** Referer/çerez başlıklarıyla yanıt açar (aretimi yönetmeden; çağıran kapatır). */
    private fun openDownloadResponse(request: Request): okhttp3.Response {
        return try {
            client.newCall(request).execute()
        } catch (e: Exception) {
            Http.client.newCall(request).execute()
        }
    }

    /**
     * Medyayı `.part` dosyasına indirir; önceki yarım dosya varsa `Range` + `If-Range` ile
     * kaldığı bayttan devam eder. Sunucu aralığı yok sayarsa (200) dosya baştan yazılır.
     *
     * Doğrulama: Content-Type, boyut alt sınırı ve magic byte (kısmi dosyanın ilk baytları).
     * Hata durumunda `.part` dosyası KORUNUR → sonraki deneme kaldığı yerden devam eder.
     */
    private fun downloadToPartial(
        record: DownloadRecord,
        store: PartialDownloadStore,
        onProgress: (Long, Long) -> Unit
    ) {
        val partial = store.partFile(record.id)
        val savedMeta = store.readMeta(record.id)
        // URL değiştiyse (ör. süresi dolmuş CDN linkinin yeniden çözümü) eski parçayı kullanma
        if (savedMeta != null && savedMeta.url != record.url) {
            store.discard(record.id)
        }
        val meta = if (savedMeta != null && savedMeta.url == record.url) savedMeta else null
        val existing = if (partial.isFile) partial.length() else 0L

        // HLS (m3u8) yayını: segmentleri sırayla indirip tek dosyada birleştir
        if (record.url.contains(".m3u8", ignoreCase = true)) {
            downloadHlsToPart(record, store, partial, onProgress)
            return
        }

        val requestedOffset = if (meta != null && existing > 0) existing else 0L
        if (requestedOffset == 0L && partial.exists()) partial.delete()

        // Büyük dosyalarda çoklu bağlantılı (paralel) indirme; başarısız olursa tek akışa düş
        if (requestedOffset == 0L) {
            val parallelDone = runCatching { tryParallelDownload(record, store, partial, onProgress) }.getOrElse { e ->
                if (e is MediaValidationException) throw e
                false
            }
            if (parallelDone) return
        }

        val builder = mediaRequestBuilder(record)
        if (requestedOffset > 0) {
            ResumePolicy.rangeHeader(requestedOffset)?.let { builder.header("Range", it) }
            ResumePolicy.ifRangeValidator(meta?.etag, meta?.lastModified)?.let {
                builder.header("If-Range", it)
            }
        }
        val request = builder.build()

        val response = openDownloadResponse(request)
        try {
            if (!response.isSuccessful) {
                val code = response.code
                response.close()
                // Kısmi dosya geçersiz aralık (416): parçayı sil ve baştan dene
                if (code == 416 && requestedOffset > 0) {
                    store.discard(record.id)
                    throw HttpStatusException(408, "HTTP 416: kısmi dosya yeniden başlatılıyor")
                }
                // 401/403/407/410: platform oturumu istiyor olabilir — oturumlu istemciyle bir kez daha dene
                if (DownloadRetryPolicy.isAuthRecoverable(code)) {
                    val retry = runCatching { Http.authedClient.newCall(request).execute() }.getOrNull()
                    if (retry != null && retry.isSuccessful) {
                        return consumeToPart(retry, record, partial, store, requestedOffset, onProgress)
                    }
                    retry?.close()
                }
                throw HttpStatusException(code, "HTTP $code: medya sunucusu isteği reddetti")
            }
            consumeToPart(response, record, partial, store, requestedOffset, onProgress)
        } catch (e: Exception) {
            runCatching { response.close() }
            throw e
        }
    }

    /**
     * Kayıtta ayrı ses akışı (audioUrl) varsa sesi indirir ve video .part dosyasıyla
     * MediaMuxer kullanarak tek MP4'te birleştirir. Başarısız olursa video-only dosya korunur.
     */
    private fun ensureMuxedAudio(
        record: DownloadRecord,
        store: PartialDownloadStore,
        onProgress: (Long, Long) -> Unit
    ) {
        val audioUrl = record.audioUrl?.takeIf { it.isNotBlank() } ?: return
        if (record.type != MediaType.VIDEO) return
        val videoPart = store.partFile(record.id)
        if (!videoPart.isFile || videoPart.length() < 1024) return
        val audioPart = java.io.File(videoPart.parentFile, record.id + ".audio.part")
        val muxedPart = java.io.File(videoPart.parentFile, record.id + ".muxed.part")
        try {
            if (!audioPart.isFile || audioPart.length() < 1024) {
                val req = mediaRequestBuilder(record, audioUrl).build()
                val resp = openDownloadResponse(req)
                resp.use { r ->
                    if (!r.isSuccessful) {
                        SoftErrorLogger.warn(TAG, "Ses akışı HTTP ${r.code}")
                        return
                    }
                    val body = r.body ?: return
                    audioPart.parentFile?.let { if (!it.exists()) it.mkdirs() }
                    body.byteStream().use { inp ->
                        audioPart.outputStream().use { out -> inp.copyTo(out, 64 * 1024) }
                    }
                }
            }
            if (!audioPart.isFile || audioPart.length() < 1024) return
            val ok = MediaMuxerHelper.mux(videoPart, audioPart, muxedPart)
            if (ok && muxedPart.isFile && muxedPart.length() > 1024) {
                // Muxed içeriği video .part dosyasına kopyala (renameTo mevcut hedefte güvenilmez)
                runCatching {
                    muxedPart.inputStream().use { inp ->
                        videoPart.outputStream().use { out -> inp.copyTo(out, 64 * 1024) }
                    }
                }.onSuccess {
                    SoftErrorLogger.debug(TAG, "Video+ses birleştirildi: ${videoPart.length()} bayt")
                    onProgress(videoPart.length(), videoPart.length())
                }.onFailure { e ->
                    SoftErrorLogger.warn(TAG, "Birleştirilen dosya kopyalanamadı", e)
                }
            } else {
                SoftErrorLogger.warn(TAG, "Video+ses birleştirilemedi; video tek başına kaydediliyor")
            }
        } catch (e: Exception) {
            SoftErrorLogger.warn(TAG, "Ses birleştirme hatası", e)
        } finally {
            runCatching { if (muxedPart.exists()) muxedPart.delete() }
            runCatching { if (audioPart.exists()) audioPart.delete() }
        }
    }

    /**
     * Medya isteği için platforma özel başlıklar:
     *  - Instagram: girişte kullanılan UA + X-IG-App-ID (oturum UA'ya bağlı)
     *  - Diğer platformlar: mobil UA + o platformun webOrigin Referer'ı (CDN'ler kaynağa göre
     *    farklı davranabilir; ör. TikTok/Pinterest kendi alan adından gelmeyen isteği kısıtlar)
     */
    private fun mediaRequestBuilder(record: DownloadRecord, url: String = record.url): Request.Builder {
        val platform = record.platform
        val referer = record.permalink?.takeIf { it.isNotBlank() }
            ?: record.sourceUrl?.takeIf { it.isNotBlank() }
            ?: platform.webOrigin.ifBlank { "https://www.instagram.com/" }
        val ua = when (platform) {
            SocialPlatform.INSTAGRAM -> Http.instagramUserAgent?.takeIf { it.isNotBlank() } ?: Http.MOBILE_UA
            SocialPlatform.YOUTUBE -> Http.DESKTOP_UA
            else -> Http.MOBILE_UA
        }
        return Request.Builder()
            .url(url)
            .header("User-Agent", ua)
            .header("Accept", "*/*")
            .header("Accept-Language", "tr-TR,tr;q=0.9,en;q=0.8")
            .apply {
                if (referer.isNotEmpty()) header("Referer", referer)
                when (platform) {
                    SocialPlatform.INSTAGRAM -> {
                        header("X-IG-App-ID", "936619743392459")
                        header("X-ASBD-ID", "129477")
                        header("X-IG-WWW-Claim", "0")
                    }
                    SocialPlatform.TIKTOK -> {
                        header("X-Requested-With", "XMLHttpRequest")
                    }
                    SocialPlatform.TWITTER -> {
                        header("Sec-Fetch-Dest", "video")
                    }
                    SocialPlatform.REDDIT -> {
                        header("Sec-Fetch-Dest", "video")
                    }
                    else -> Unit
                }
            }
    }

    /**
     * Çoklu bağlantılı (paralel) parça indirme: sunucu aralık (Range/206) destekliyorsa ve
     * dosya büyükse dosya [ParallelDownloadPolicy] ile parçalara bölünüp eşzamanlı indirilir.
     * Herhangi bir sorunda `.part` silinir ve `false` dönülür → çağıran tek akışla devam eder.
     */
    private fun tryParallelDownload(
        record: DownloadRecord,
        store: PartialDownloadStore,
        partial: java.io.File,
        onProgress: (Long, Long) -> Unit
    ): Boolean {
        // Önce 64 baytlık aralık isteğiyle sunucunun aralık desteği ve toplam boyut öğrenilir
        val probeReq = mediaRequestBuilder(record).header("Range", "bytes=0-63").build()
        val probe = openDownloadResponse(probeReq)
        val total: Long
        val etag: String?
        val lastModified: String?
        val head = ByteArray(64)
        var headLen = 0
        try {
            if (probe.code != 206) return false
            val cr = probe.header("Content-Range")
            total = ResumePolicy.parseTotalFromContentRange(cr) ?: return false
            if (!ParallelDownloadPolicy.shouldParallel(total, 0L, supportsRanges = true)) return false
            MediaContentValidator.validateHeaders(probe.header("Content-Type"), total, record.type).let {
                if (!it.ok) throw MediaValidationException(it.reason!!)
            }
            etag = probe.header("ETag")
            lastModified = probe.header("Last-Modified")
            val body = probe.body
            if (body != null) {
                body.byteStream().use { inp ->
                    var n = inp.read(head, 0, head.size)
                    while (n > 0 && headLen < head.size) {
                        headLen += n
                        n = inp.read(head, headLen, head.size - headLen)
                    }
                }
            }
        } finally {
            runCatching { probe.close() }
        }
        MediaContentValidator.validateMagicBytes(if (headLen > 0) head.copyOf(headLen) else null, record.type).let {
            if (!it.ok) throw MediaValidationException(it.reason!!)
        }

        val parts = ParallelDownloadPolicy.parts(total)
        if (parts.size <= 1) return false

        val executor = java.util.concurrent.Executors.newFixedThreadPool(parts.size)
        try {
            partial.parentFile?.let { if (!it.exists()) it.mkdirs() }
            val raf = java.io.RandomAccessFile(partial, "rw")
            try {
                raf.setLength(total)
                val done = java.util.concurrent.atomic.AtomicLong(0L)
                val lastReport = java.util.concurrent.atomic.AtomicLong(0L)
                val futures = parts.map { range ->
                    executor.submit {
                        val req = mediaRequestBuilder(record)
                            .header("Range", ParallelDownloadPolicy.rangeHeader(range))
                            .build()
                        val resp = openDownloadResponse(req)
                        resp.use { r ->
                            if (r.code != 206) throw java.io.IOException("Parçalı indirme HTTP ${r.code}")
                            val b = r.body ?: throw java.io.IOException("Boş parça gövdesi")
                            b.byteStream().use { inp ->
                                var pos = range.first
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    val n = inp.read(buf)
                                    if (n < 0) break
                                    synchronized(raf) {
                                        raf.seek(pos)
                                        raf.write(buf, 0, n)
                                    }
                                    pos += n
                                    val totalRead = done.addAndGet(n.toLong())
                                    val now = System.currentTimeMillis()
                                    if (now - lastReport.get() > 150L) {
                                        lastReport.set(now)
                                        onProgress(totalRead, total)
                                    }
                                }
                                if (pos != range.last + 1) throw java.io.IOException("Eksik parça")
                            }
                        }
                    }
                }
                futures.forEach { it.get() }
            } finally {
                runCatching { raf.close() }
            }
        } catch (e: Exception) {
            executor.shutdownNow()
            runCatching { partial.delete() }
            return false
        } finally {
            runCatching { executor.shutdown() }
        }

        val actual = partial.length()
        if (actual != total) {
            runCatching { partial.delete() }
            return false
        }
        MediaContentValidator.validateFinalSize(actual, record.type).let {
            if (!it.ok) {
                runCatching { partial.delete() }
                throw MediaValidationException(it.reason!!)
            }
        }
        store.writeMeta(record.id, PartialDownloadStore.Meta(record.url, etag, lastModified, total))
        onProgress(total, total)
        return true
    }

    /**
     * HLS (m3u8) yayınını indirir: master listeden en yüksek bant genişlikli varyant seçilir,
     * varsa init bölümü (`EXT-X-MAP`) ve tüm segmentler sırayla tek `.part` dosyasına yazılır.
     * Canlı yayınlar (ENDLIST yok) tek dosya olarak kaydedilemez → desteklenmiyor hatası.
     */
    private fun downloadHlsToPart(
        record: DownloadRecord,
        store: PartialDownloadStore,
        partial: java.io.File,
        onProgress: (Long, Long) -> Unit
    ) {
        if (partial.exists()) partial.delete()
        fun fetchText(url: String): String {
            val resp = openDownloadResponse(mediaRequestBuilder(record, url).build())
            resp.use { r ->
                if (!r.isSuccessful) throw HttpStatusException(r.code, "HLS listesi HTTP ${r.code}")
                return r.body?.string() ?: throw IllegalStateException("HLS listesi boş")
            }
        }

        val first = fetchText(record.url)
        var media = HlsPlaylist.parse(first, record.url)
            ?: throw MediaValidationException("HLS çalma listesi okunamadı")
        if (media.isMaster) {
            val best = media.variants.maxByOrNull { it.bandwidth }
                ?: throw MediaValidationException("HLS varyantı bulunamadı")
            val variantText = fetchText(best.url)
            media = HlsPlaylist.parse(variantText, best.url)
                ?: throw MediaValidationException("HLS medya listesi okunamadı")
        }
        if (media.isMaster || media.segments.isEmpty()) {
            throw MediaValidationException("HLS segmentleri bulunamadı")
        }
        if (media.isLive) {
            throw MediaValidationException("Canlı yayın tek dosya olarak kaydedilemez")
        }

        val urls = listOfNotNull(media.initUrl) + media.segments
        partial.parentFile?.let { if (!it.exists()) it.mkdirs() }
        var written = 0L
        var idx = 0
        java.io.FileOutputStream(partial, false).use { out ->
            for (u in urls) {
                val resp = openDownloadResponse(mediaRequestBuilder(record, u).build())
                resp.use { r ->
                    if (!r.isSuccessful) throw HttpStatusException(r.code, "HLS segment HTTP ${r.code}")
                    val body = r.body ?: throw IllegalStateException("Boş segment")
                    body.byteStream().use { inp -> written += inp.copyTo(out, 64 * 1024) }
                }
                idx++
                onProgress(idx.toLong(), urls.size.toLong())
            }
            out.flush()
            runCatching { out.fd.sync() }
        }
        val head = runCatching {
            partial.inputStream().use { inp ->
                val buf = ByteArray(64)
                val n = inp.read(buf)
                if (n > 0) buf.copyOf(n) else null
            }
        }.getOrNull()
        MediaContentValidator.validateMagicBytes(head, record.type).let {
            if (!it.ok) {
                store.discard(record.id)
                throw MediaValidationException(it.reason!!)
            }
        }
        MediaContentValidator.validateFinalSize(written, record.type).let {
            if (!it.ok) {
                store.discard(record.id)
                throw MediaValidationException(it.reason!!)
            }
        }
        // HLS tek dosya olarak birleştirildi; kaldığı yerden devam (Range) desteklenmez
        onProgress(written, written)
    }

    /** Açık HTTP yanıtını `.part` dosyasına işler (206 ise ekler, 200 ise baştan yazar). */
    private fun consumeToPart(
        response: okhttp3.Response,
        record: DownloadRecord,
        partial: java.io.File,
        store: PartialDownloadStore,
        requestedOffset: Long,
        onProgress: (Long, Long) -> Unit
    ) {
        try {
            val status = response.code
            val contentRange = response.header("Content-Range")
            var offset = ResumePolicy.effectiveOffset(requestedOffset, status)
            // 206 yanıtında aralık başlangıcı istenen ofsetle uyuşmuyorsa baştan yaz
            if (status == 206 && offset > 0) {
                val start = ResumePolicy.parseStartFromContentRange(contentRange)
                if (start != null && start != offset) offset = 0L
            }
            val body = response.body ?: throw IllegalStateException("Boş yanıt gövdesi")
            val remaining = body.contentLength()
            val total: Long = when {
                status == 206 -> ResumePolicy.parseTotalFromContentRange(contentRange)
                    ?: if (remaining > 0) offset + remaining else -1L
                remaining > 0 -> remaining
                else -> -1L
            }
            // Doğrulama 1: Content-Type + (toplam biliniyorsa) boyut alt sınırı
            MediaContentValidator.validateHeaders(response.header("Content-Type"), total, record.type).let {
                if (!it.ok) throw MediaValidationException(it.reason!!)
            }
            // Doğrulama 2: magic byte — baştan indiriliyorsa yanıttan, devam ediliyorsa mevcut parçadan
            val head: ByteArray? = if (offset == 0L) {
                runCatching { response.peekBody(64L).bytes() }.getOrNull()
            } else {
                runCatching {
                    partial.inputStream().use { inp ->
                        val buf = ByteArray(64)
                        val n = inp.read(buf)
                        if (n > 0) buf.copyOf(n) else null
                    }
                }.getOrNull()
            }
            MediaContentValidator.validateMagicBytes(head, record.type).let {
                if (!it.ok) throw MediaValidationException(it.reason!!)
            }

            // Disk alanı kontrolü: kalan bayt + pay için yer var mı? (boyut bilinmiyorsa sert alt sınır)
            val remainingToWrite = if (total > 0) (total - offset).coerceAtLeast(0) else remaining
            val writeSpace = StoragePolicy.canWrite(minFreeBytes(), remainingToWrite)
            if (!writeSpace.ok) {
                throw InsufficientStorageException(writeSpace.message ?: "Depolama alanı yetersiz")
            }

            // Devam bilgisini hemen kaydet (süreç ölürse sonraki açılışta kullanılsın)
            store.writeMeta(
                record.id,
                PartialDownloadStore.Meta(
                    url = record.url,
                    etag = response.header("ETag"),
                    lastModified = response.header("Last-Modified"),
                    totalBytes = total
                )
            )

            partial.parentFile?.let { if (!it.exists()) it.mkdirs() }
            var written = 0L
            var lastReport = 0L
            java.io.FileOutputStream(partial, offset > 0).use { out ->
                val source = body.byteStream()
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = source.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    written += n
                    val now = System.currentTimeMillis()
                    if (now - lastReport > 150L) {
                        lastReport = now
                        onProgress(offset + written, total)
                    }
                }
                out.flush()
                runCatching { out.fd.sync() }
            }
            onProgress(offset + written, total)

            // Boyut kontrolü: sunucu toplam boyut bildirdiyse dosya tam olmalı
            val actual = partial.length()
            if (total > 0 && actual != total) {
                if (actual > total) {
                    // Beklenenden büyük: bozuk parça, baştan indir
                    store.discard(record.id)
                }
                throw java.io.IOException("İndirme tamamlanamadı ($actual/$total bayt)")
            }
            // Boyut bilinmiyorsa (chunked) nihai dosya yine de alt sınırı aşmalı:
            // logo/ikon boyutunda küçük bir görsel "medya" olarak kaydedilmesin.
            if (total <= 0) {
                MediaContentValidator.validateFinalSize(actual, record.type).let {
                    if (!it.ok) {
                        store.discard(record.id)
                        throw MediaValidationException(it.reason!!)
                    }
                }
            }
        } finally {
            runCatching { response.close() }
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

/** Medya sunucusunun başarısız HTTP yanıtı (yeniden deneme kararı durum koduna göre verilir). */
class HttpStatusException(val code: Int, message: String) : IllegalStateException(message)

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

    /**
     * CDN/medya URL'sinin yolundan orijinal dosya adını çıkarır (ör. `.../xyz_123_n.jpg` → `xyz_123_n`).
     * Instagram/TikTok CDN URL'leri genelde son parçada orijinal adı veya tekil bir kimlik taşır.
     */
    fun originalNameFromUrl(url: String): String? {
        val path = runCatching { java.net.URI(url).path ?: url }.getOrDefault(url)
        val seg = path.substringAfterLast('/').substringBefore('?').trim()
        if (seg.isEmpty()) return null
        val ext = seg.substringAfterLast('.', "").lowercase()
        val base = if (ext in KNOWN_EXT) seg.substringBeforeLast('.') else seg
        // Tek karakterli / tamamen sayısal kısa kimlikleri atla; anlamlı kısa adları (ör. "video") koru
        if (base.length < 3) return null
        if (base.all { it.isDigit() } && base.length < 6) return null
        return base.take(80)
    }

    /**
     * Dosya adı için güvenli, anlamlı ve benzersiz taban (uzantısız) üretir.
     * Sıra:
     *  1) Açıklama metni (orijinal=true ise) → kullanıcıların beklediği "kendi adı"
     *  2) CDN URL'sinin yolundan çıkan orijinal dosya adı
     *  3) Kullanıcı adı + içerik kimliği (shortcode) → ör. "nasa_DhDhSkbDZNc"
     */
    private fun baseNameFor(record: DownloadRecord, original: Boolean): String {
        val fromUrl = record.originalName?.trim()?.takeIf { it.isNotEmpty() }
            ?: originalNameFromUrl(record.url)
        val fromCaption = record.caption?.trim()?.takeIf { it.isNotBlank() }
        val user = record.username?.takeIf { it.isNotBlank() }?.let { FormatUtils.sanitizeFileName(it, 24) }
        val permalinkId = record.permalink?.let { LinkId.of(it) } ?: LinkId.of(record.sourceUrl.orEmpty())
        val idPart = permalinkId ?: (record.createdAt / 1000).toString()
        // Instagram CDN adı "123456789_12345_n" gibi yalnızca sayı/alt çizgi içeren anlamsız bir kimlikse
        // onu kullanma; açıklama yoksa kullanıcı adı + shortcode daha anlamlıdır.
        val meaningfulUrlName = fromUrl?.takeIf { name ->
            val letters = name.count { it.isLetter() }
            val digits = name.count { it.isDigit() }
            name.length >= 6 && letters >= 2 && letters + digits >= name.length - 2
        }

        val raw = when {
            fromCaption != null && original && fromCaption.length >= 3 -> fromCaption.take(60)
            meaningfulUrlName != null -> meaningfulUrlName
            fromCaption != null && fromCaption.length >= 3 -> fromCaption.take(60)
            user != null && permalinkId != null -> "${user}_${permalinkId}"
            user != null -> "${user}_${idPart}"
            else -> "makaysave_${idPart}"
        }
        val sanitized = FormatUtils.sanitizeFileName(raw, 80)
        return if (record.orderIndex > 0) "${sanitized}_${record.orderIndex}" else sanitized
    }

    /** Orijinal/anlamlı dosya adı (uzantı dahil) üretir. */
    fun fileNameFor(record: DownloadRecord, original: Boolean = true): String {
        val ext = urlExtension(record.url).ifEmpty {
            when (record.type) {
                MediaType.VIDEO -> "mp4"
                MediaType.GIF -> "gif"
                MediaType.AUDIO -> "m4a"
                else -> "jpg"
            }
        }
        val base = baseNameFor(record, original)
        return if (base.endsWith(".$ext", ignoreCase = true)) base else "$base.$ext"
    }
}

/** Bağlantı URL'sinden kısa içerik kimliği çıkarır (Instagram shortcode, TikTok video id). */
object LinkId {
    private val patterns = listOf(
        Regex("""/(?:p|reel|reels|tv|status|video|shorts|pin|watch)/([A-Za-z0-9_-]{5,})"""),
        Regex("""[?&](?:v|id)=([A-Za-z0-9_-]{5,})"""),
        Regex("""/([A-Za-z0-9_-]{8,})(?:/|$|\?)""")
    )

    fun of(url: String): String? {
        if (url.isBlank()) return null
        for (p in patterns) {
            val m = p.find(url) ?: continue
            val id = m.groupValues[1]
            if (id.length in 5..30 && !id.equals("instagram", true) && !id.equals("reels", true)) return id
        }
        return null
    }
}


