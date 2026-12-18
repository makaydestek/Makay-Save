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
 * Dosya tabanlı, işlem-güvenli JSON deposu (Room'a alternatif hafif kalıcılık).
 * Tüm yazmalar atomik (temp dosya + rename) ve kilitlidir.
 */
class JsonFileStore<T>(
    context: Context,
    private val fileName: String,
    private val type: TypeToken<T>
) {
    private val file = java.io.File(context.applicationContext.filesDir, fileName)
    private val tmp = java.io.File(context.applicationContext.filesDir, "$fileName.tmp")
    private val gson = Gson()
    private val lock = ReentrantReadWriteLock()

    fun read(): T? = lock.read {
        try {
            if (!file.exists()) return@read null
            val text = file.readText()
            if (text.isBlank()) return@read null
            gson.fromJson(text, type.type)
        } catch (e: Exception) {
            SoftErrorLogger.warn("JsonFileStore", "$fileName okunamadı", e)
            null
        }
    }

    fun write(value: T) = lock.write {
        try {
            if (!file.parentFile.exists()) file.parentFile?.mkdirs()
            tmp.writeText(gson.toJson(value))
            if (file.exists()) file.delete()
            if (!tmp.renameTo(file)) {
                file.writeText(gson.toJson(value))
                tmp.delete()
            }
        } catch (e: Exception) {
            SoftErrorLogger.warn("JsonFileStore", "$fileName yazılamadı", e)
        }
    }

    fun exists(): Boolean = file.exists()
}

/** İndirme kayıtları deposu: kalıcı JSON dosyası + canlı StateFlow. */
class DownloadsRepository private constructor(context: Context) {

    private val store = JsonFileStore(context, "downloads.json", object : TypeToken<List<DownloadRecord>>() {})
    private val _records = MutableStateFlow<List<DownloadRecord>>(emptyList())
    val records: StateFlow<List<DownloadRecord>> = _records.asStateFlow()

    companion object {
        @Volatile
        private var instance: DownloadsRepository? = null

        /**
         * Tekil örnek: UI (SaveViewModel) ve indirme motoru aynı StateFlow'u görsün.
         * İki ayrı örnek oluşursa motorun güncellediği kayıtlar arayüzde görünmez.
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

    fun addAll(newRecords: List<DownloadRecord>) {
        if (newRecords.isEmpty()) return
        _records.update { current ->
            val ids = current.map { it.id }.toSet()
            current + newRecords.filter { it.id !in ids }
        }
        persist()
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

    /** Uygulama yeniden açılırken "running" kalmış kayıtları kuyruğa geri koyar. */
    fun requeueInterrupted(): Int {
        var count = 0
        _records.update { current ->
            current.map { r ->
                if (r.status == DownloadRecord.STATUS_RUNNING) {
                    count++
                    r.copy(status = DownloadRecord.STATUS_QUEUED, progress = 0, downloadedBytes = 0)
                } else r
            }
        }
        if (count > 0) persist()
        return count
    }
}

/** Çözülen bağlantı geçmişi. */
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
 * Ayarlar deposu: uygulama genelinde tekil; değişiklikler anında akışa yansır.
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
            saveOriginalName = secure.getBoolean(KEY_ORIGINAL_NAME, false),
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

/** IO dispatcher üzerinde güvenli çağrı. */
suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }
