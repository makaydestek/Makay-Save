package com.makay.save.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.makay.save.data.model.DownloadRecord
import com.makay.save.data.model.ResolvedLinkRecord
import com.makay.save.data.model.SaveSettings
import com.makay.save.security.SecureStorage
import com.makay.save.util.SoftErrorLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/**
 * Dosya tabanlÄ±, iÅŸlem-gÃ¼venli JSON deposu (Room'a alternatif hafif kalÄ±cÄ±lÄ±k).
 *
 * Atomik yazma: veri Ã¶nce `*.tmp` dosyasÄ±na yazÄ±lÄ±r ve `fsync` ile diske oturtulur;
 * Ã¶nceki saÄŸlam dosya `*.bak` olarak saklanÄ±r; sonra tek adÄ±mda atomik taÅŸÄ±ma yapÄ±lÄ±r.
 * Okuamada bozulma olursa `*.bak` denenir, bozuk dosya `*.corrupt` olarak saklanÄ±r.
 * (Eski sÃ¼rÃ¼m Ã¶nce hedefi silip sonra rename deniyordu; arada Ã§Ã¶kme tÃ¼m kayÄ±tlarÄ± siliyordu.)
 */
class JsonFileStore<T>(
    context: Context,
    private val fileName: String,
    private val type: TypeToken<T>,
    private val schemaVersion: Int = JsonStoreSchema.CURRENT_VERSION,
    private val migrate: (fromVersion: Int, data: com.google.gson.JsonElement) -> com.google.gson.JsonElement? = { _, d -> d }
) {
    private val dir = context.applicationContext.filesDir
    private val file = java.io.File(dir, fileName)
    private val tmp = java.io.File(dir, "$fileName.tmp")
    private val backup = java.io.File(dir, "$fileName.bak")
    private val corrupt = java.io.File(dir, "$fileName.corrupt")
    private val gson = Gson()
    private val lock = ReentrantReadWriteLock()

    /**
     * Okur. Eski sÃ¼rÃ¼m (ham biÃ§im veya dÃ¼ÅŸÃ¼k ÅŸema) baÅŸarÄ±yla Ã§Ã¶zÃ¼lÃ¼rse dosya yeni zarf
     * biÃ§iminde yeniden yazÄ±lÄ±r. Gelecek sÃ¼rÃ¼m dosyasÄ±na DOKUNULMAZ (veri kaybÄ± olmasÄ±n).
     */
    fun read(): T? {
        var upgradedValue: T? = null
        val value = lock.read {
            val main = readFrom(file, allowUpgradeWrite = true)
            if (main != null) {
                upgradedValue = main.upgrade
                return@read main.value
            }
            if (backup.exists()) {
                val b = readFrom(backup, allowUpgradeWrite = false)
                if (b != null) {
                    SoftErrorLogger.warn("JsonFileStore", "$fileName bozuk; yedekten kurtarÄ±ldÄ±")
                    upgradedValue = b.upgrade
                    return@read b.value
                }
            }
            null
        }
        // YÃ¼kseltilen veriyi zarf biÃ§iminde diske yaz (kilit dÄ±ÅŸÄ±nda gÃ¼venli)
        upgradedValue?.let { v -> write(v) }
        return value
    }

    private data class ReadResult<T>(val value: T?, val upgrade: T? = null)

    private fun readFrom(f: java.io.File, allowUpgradeWrite: Boolean): ReadResult<T>? {
        if (!f.exists()) return null
        return try {
            val text = f.readText()
            if (text.isBlank()) return ReadResult<T>(null)
            val decoded = JsonStoreSchema.decode(text, schemaVersion, migrate)
            if (decoded == null) {
                SoftErrorLogger.warn("JsonFileStore", "${f.name} ÅŸema Ã§Ã¶zÃ¼mlemesi baÅŸarÄ±sÄ±z")
                if (f == file) runCatching { f.copyTo(corrupt, overwrite = true) }
                return ReadResult<T>(null)
            }
            if (decoded.futureVersion) {
                SoftErrorLogger.warn("JsonFileStore", "${f.name} daha yeni ÅŸema sÃ¼rÃ¼mÃ¼ (${decoded.fromVersion}); dokunulmuyor")
                return ReadResult<T>(null)
            }
            val data = decoded.data ?: return ReadResult<T>(null)
            val value: T = gson.fromJson<T>(data, type.type)
            ReadResult<T>(value, upgrade = if (decoded.upgraded && allowUpgradeWrite) value else null)
        } catch (e: Exception) {
            SoftErrorLogger.warn("JsonFileStore", "${f.name} okunamadÄ±", e)
            if (f == file) runCatching { f.copyTo(corrupt, overwrite = true) }
            ReadResult<T>(null)
        }
    }

    fun write(value: T) = lock.write {
        try {
            if (!dir.exists()) dir.mkdirs()
            val json = JsonStoreSchema.encode(gson.toJsonTree(value), schemaVersion)
            java.io.FileOutputStream(tmp).use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
                out.flush()
                runCatching { out.fd.sync() }
            }
            // Ã–nceki saÄŸlam dosyayÄ± yedekle (atomik taÅŸÄ±madan Ã¶nce)
            if (file.exists() && file.length() > 0) {
                runCatching { file.copyTo(backup, overwrite = true) }
            }
            moveAtomically(tmp, file)
        } catch (e: Exception) {
            SoftErrorLogger.warn("JsonFileStore", "$fileName yazÄ±lamadÄ±", e)
            runCatching { tmp.delete() }
        }
    }

    private fun moveAtomically(src: java.io.File, dst: java.io.File) {
        try {
            java.nio.file.Files.move(
                src.toPath(), dst.toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING
            )
        } catch (e: Exception) {
            // ATOMIC_MOVE desteklenmezse: renameTo (Android/Linux'te mevcut hedefin Ã¼zerine atomik taÅŸÄ±r)
            if (!src.renameTo(dst)) {
                src.copyTo(dst, overwrite = true)
                src.delete()
            }
        }
    }

    fun exists(): Boolean = file.exists() || backup.exists()
}

/** Ä°ndirme kayÄ±tlarÄ± deposu: kalÄ±cÄ± JSON dosyasÄ± + canlÄ± StateFlow. */
class DownloadsRepository private constructor(context: Context) {

    private val store = JsonFileStore(context, "downloads.json", object : TypeToken<List<DownloadRecord>>() {})
    private val _records = MutableStateFlow<List<DownloadRecord>>(emptyList())
    val records: StateFlow<List<DownloadRecord>> = _records.asStateFlow()

    companion object {
        @Volatile
        private var instance: DownloadsRepository? = null

        /**
         * Tekil Ã¶rnek: UI (SaveViewModel) ve indirme motoru aynÄ± StateFlow'u gÃ¶rsÃ¼n.
         * Ä°ki ayrÄ± Ã¶rnek oluÅŸursa motorun gÃ¼ncellediÄŸi kayÄ±tlar arayÃ¼zde gÃ¶rÃ¼nmez.
         */
        fun get(context: Context): DownloadsRepository =
            instance ?: synchronized(this) {
                instance ?: DownloadsRepository(context.applicationContext).also { instance = it }
            }
    }

    init {
        _records.value = store.read() ?: emptyList()
    }

    private fun persist() {
        store.write(_records.value)
    }

    /**
     * Yeni kayÄ±tlarÄ± ekler; aynÄ± URL zaten kuyrukta/indiriliyor/tamamlandÄ±ysa Ã§ift eklenmez.
     * @return gerÃ§ekten eklenen kayÄ±t sayÄ±sÄ±
     */
    fun addAll(newRecords: List<DownloadRecord>): Int {
        if (newRecords.isEmpty()) return 0
        var added = 0
        _records.update { current ->
            val ids = current.map { it.id }.toSet()
            val blockingUrls = current
                .filter { com.makay.save.worker.DownloadDedupePolicy.isBlocking(it.status) }
                .map { it.url.trim() }
                .toHashSet()
            val fresh = newRecords.filter { it.id !in ids && it.url.trim() !in blockingUrls }
            added = fresh.size
            current + fresh
        }
        if (added > 0) persist()
        return added
    }

    fun update(record: DownloadRecord) {
        _records.update { current ->
            if (current.any { it.id == record.id }) current.map { if (it.id == record.id) record else it }
            else current + record
        }
        persist()
    }

    fun updateProgress(id: String, progress: Int, downloadedBytes: Long, sizeBytes: Long) {
        _records.update { current ->
            current.map { r ->
                if (r.id == id) r.copy(
                    progress = progress,
                    downloadedBytes = downloadedBytes,
                    sizeBytes = if (sizeBytes > 0) sizeBytes else r.sizeBytes
                ) else r
            }
        }
    }

    fun updateStatus(id: String, status: String, error: String? = null) {
        _records.update { current ->
            current.map { r -> if (r.id == id) r.copy(status = status, error = error) else r }
        }
        persist()
    }

    fun remove(id: String) {
        _records.update { current -> current.filterNot { it.id == id } }
        persist()
    }

    fun clearCompleted() {
        _records.update { current ->
            current.filterNot { it.status == DownloadRecord.STATUS_DONE || it.status == DownloadRecord.STATUS_CANCELLED }
        }
        persist()
    }

    fun clearAll() {
        _records.value = emptyList()
        persist()
    }

    fun getQueued(): List<DownloadRecord> =
        _records.value.filter { it.status == DownloadRecord.STATUS_QUEUED }

    fun getActive(): List<DownloadRecord> =
        _records.value.filter { it.status == DownloadRecord.STATUS_RUNNING || it.status == DownloadRecord.STATUS_QUEUED }

    /** Uygulama yeniden aÃ§Ä±lÄ±rken "running" kalmÄ±ÅŸ kayÄ±tlarÄ± kuyruÄŸa geri koyar.
     *  Ä°lerleme baytlarÄ± korunur: kÄ±smi .part dosyasÄ± varsa indirme kaldÄ±ÄŸÄ± yerden sÃ¼rer. */
    fun requeueInterrupted(): Int {
        var count = 0
        _records.update { current ->
            current.map { r ->
                if (r.status == DownloadRecord.STATUS_RUNNING) {
                    count++
                    r.copy(status = DownloadRecord.STATUS_QUEUED, error = null)
                } else r
            }
        }
        if (count > 0) persist()
        return count
    }
}

/** Ã‡Ã¶zÃ¼len baÄŸlantÄ± geÃ§miÅŸi. */
class HistoryRepository(context: Context) {

    private val store = JsonFileStore(context, "history.json", object : TypeToken<List<ResolvedLinkRecord>>() {})
    private val _items = MutableStateFlow<List<ResolvedLinkRecord>>(emptyList())
    val items: StateFlow<List<ResolvedLinkRecord>> = _items.asStateFlow()

    init {
        _items.value = store.read() ?: emptyList()
    }

    fun add(record: ResolvedLinkRecord) {
        _items.update { current ->
            listOf(record) + current.filterNot { it.url == record.url }
        }
        store.write(_items.value.take(200))
        _items.value = _items.value.take(200)
    }

    fun remove(id: String) {
        _items.update { current -> current.filterNot { it.id == id } }
        store.write(_items.value)
    }

    fun clear() {
        _items.value = emptyList()
        store.write(emptyList<ResolvedLinkRecord>())
    }
}

/**
 * Ayarlar deposu: uygulama genelinde tekil; deÄŸiÅŸiklikler anÄ±nda akÄ±ÅŸa yansÄ±r.
 */
class AppSettingsStore private constructor(context: Context) {

    private val secure = SecureStorage(context.applicationContext)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<SaveSettings> = _settings.asStateFlow()

    private fun load(): SaveSettings {
        return SaveSettings(
            subFolder = secure.getString(KEY_SUBFOLDER, "MakaySave"),
            wifiOnly = secure.getBoolean(KEY_WIFI_ONLY, false),
            concurrentDownloads = secure.getInt(KEY_CONCURRENT, 3).coerceIn(1, 6),
            quality = secure.getString(KEY_QUALITY, SaveSettings.QUALITY_BEST),
            autoDetectClipboard = secure.getBoolean(KEY_AUTO_CLIPBOARD, true),
            saveOriginalName = secure.getBoolean(KEY_ORIGINAL_NAME, true),
            saveMetadata = secure.getBoolean(KEY_METADATA, true),
            encryptSessions = secure.getBoolean(KEY_ENCRYPT_SESSIONS, true),
            firstLaunchDone = secure.getBoolean(KEY_FIRST_LAUNCH, false),
            autoDownloadOnShare = secure.getBoolean(KEY_AUTO_SHARE, false)
        )
    }

    fun get(): SaveSettings = _settings.value

    fun update(transform: (SaveSettings) -> SaveSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        persist(next)
    }

    private fun persist(s: SaveSettings) {
        secure.saveString(KEY_SUBFOLDER, s.subFolder)
        secure.saveBoolean(KEY_WIFI_ONLY, s.wifiOnly)
        secure.saveInt(KEY_CONCURRENT, s.concurrentDownloads)
        secure.saveString(KEY_QUALITY, s.quality)
        secure.saveBoolean(KEY_AUTO_CLIPBOARD, s.autoDetectClipboard)
        secure.saveBoolean(KEY_ORIGINAL_NAME, s.saveOriginalName)
        secure.saveBoolean(KEY_METADATA, s.saveMetadata)
        secure.saveBoolean(KEY_ENCRYPT_SESSIONS, s.encryptSessions)
        secure.saveBoolean(KEY_FIRST_LAUNCH, s.firstLaunchDone)
        secure.saveBoolean(KEY_AUTO_SHARE, s.autoDownloadOnShare)
    }

    companion object {
        private const val KEY_SUBFOLDER = "cfg_subfolder"
        private const val KEY_WIFI_ONLY = "cfg_wifi_only"
        private const val KEY_CONCURRENT = "cfg_concurrent"
        private const val KEY_QUALITY = "cfg_quality"
        private const val KEY_AUTO_CLIPBOARD = "cfg_auto_clipboard"
        private const val KEY_ORIGINAL_NAME = "cfg_original_name"
        private const val KEY_METADATA = "cfg_metadata"
        private const val KEY_ENCRYPT_SESSIONS = "cfg_encrypt_sessions"
        private const val KEY_FIRST_LAUNCH = "cfg_first_launch"
        private const val KEY_AUTO_SHARE = "cfg_auto_share"

        @Volatile
        private var instance: AppSettingsStore? = null

        fun get(context: Context): AppSettingsStore =
            instance ?: synchronized(this) {
                instance ?: AppSettingsStore(context).also { instance = it }
            }
    }
}

/** IO dispatcher Ã¼zerinde gÃ¼venli Ã§aÄŸrÄ±. */
suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }
