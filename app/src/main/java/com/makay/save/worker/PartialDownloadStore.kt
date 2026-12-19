package com.makay.save.worker

import java.io.File
import java.util.Properties

/**
 * Yarım kalan indirmelerin `.part` dosyaları ve yanındaki `.meta` (URL, ETag, Last-Modified,
 * toplam boyut) bilgisini yönetir. Amaç: ağ kesintisi veya süreç ölümünden sonra indirmeye
 * kaldığı bayttan devam edebilmek.
 */
class PartialDownloadStore(private val dir: File) {

    data class Meta(
        val url: String,
        val etag: String? = null,
        val lastModified: String? = null,
        val totalBytes: Long = -1L
    )

    fun partFile(id: String): File = File(dir, "$id.part")
    private fun metaFile(id: String): File = File(dir, "$id.meta")

    /** Kayıtlı kısmi dosyanın uzunluğu (yoksa 0). */
    fun length(id: String): Long = partFile(id).takeIf { it.isFile }?.length() ?: 0L

    fun readMeta(id: String): Meta? = runCatching {
        val f = metaFile(id)
        if (!f.isFile) return null
        val props = Properties()
        f.inputStream().use { props.load(it) }
        val url = props.getProperty("url") ?: return null
        Meta(
            url = url,
            etag = props.getProperty("etag"),
            lastModified = props.getProperty("lastModified"),
            totalBytes = props.getProperty("totalBytes")?.toLongOrNull() ?: -1L
        )
    }.getOrNull()

    fun writeMeta(id: String, meta: Meta) {
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            val props = Properties()
            props.setProperty("url", meta.url)
            meta.etag?.let { props.setProperty("etag", it) }
            meta.lastModified?.let { props.setProperty("lastModified", it) }
            props.setProperty("totalBytes", meta.totalBytes.toString())
            metaFile(id).outputStream().use { props.store(it, null) }
        }
    }

    /** Kısmi dosya ve metadata'sını siler (tamamlanınca veya geçersiz kalınca). */
    fun discard(id: String) {
        runCatching { partFile(id).delete() }
        runCatching { metaFile(id).delete() }
    }

    /** Silinmiş kayıtlara ait yetim `.part`/`.meta` dosyalarını temizler. */
    fun prune(validIds: Set<String>) {
        runCatching {
            if (!dir.isDirectory) return
            dir.listFiles()?.forEach { f ->
                val id = f.name.substringBeforeLast('.', "")
                if (id.isNotEmpty() && id !in validIds) f.delete()
            }
        }
    }
}
