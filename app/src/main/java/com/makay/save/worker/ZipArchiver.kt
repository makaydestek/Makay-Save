package com.makay.save.worker

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.makay.save.data.model.MediaType
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * İndirilen medyayı tek bir ZIP arşivine toplar. Kayıtlar MediaStore URI'si ile değil,
 * uygulamanın kendi kayıt klasöründeki dosya yollarıyla okunur (DownloadRecord.localPath).
 *
 * ZIP dosyası "Download/MakaySave_xxx.zip" olarak MediaStore'a yazılır (Android 10+).
 */
object ZipArchiver {

    data class ArchiveResult(val displayPath: String, val entryCount: Int, val sizeBytes: Long)

    /**
     * Kayıtları tek ZIP'te toplar.
     * @param localPaths MediaStore göreli yolları (Pictures/MakaySave/ad.jpg) ya da mutlak yollar.
     * @param nameGenerator ZIP dosya adı üreticisi.
     */
    fun archive(
        context: Context,
        localPaths: List<String>,
        zipName: String,
        readEntry: (String) -> InputStream?,
        onProgress: ((Int, Long) -> Unit)? = null
    ): ArchiveResult {
        val resolver = context.contentResolver
        val safeZipName = zipName.replace(Regex("""[\\/:*?"<>|]+"""), "_").trim().ifBlank { "MakaySave_archive.zip" }
        val entries = localPaths.distinct()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = android.content.ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, if (safeZipName.endsWith(".zip")) safeZipName else "$safeZipName.zip")
                put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Download")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val uri = resolver.insert(collection, values) ?: throw IllegalStateException("ZIP kaydı oluşturulamadı")
            var count = 0
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    ZipOutputStream(out).use { zip ->
                        entries.forEach { path ->
                            val input = runCatching { readEntry(path) }.getOrNull() ?: return@forEach
                            val entryName = path.substringAfterLast('/').ifBlank { "media_$count" }
                            zip.putNextEntry(ZipEntry(entryName))
                            input.use { it.copyTo(zip) }
                            zip.closeEntry()
                            count++
                            onProgress?.invoke(entries.size, count.toLong())
                        }
                    }
                } ?: throw IllegalStateException("ZIP çıkış akışı açılamadı")
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
            val done = android.content.ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            runCatching { resolver.update(uri, done, null, null) }
            return ArchiveResult(displayPath = "Download/$safeZipName", entryCount = count, sizeBytes = 0L)
        } else {
            val dir = File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "")
            if (!dir.exists()) dir.mkdirs()
            val target = File(dir, if (safeZipName.endsWith(".zip")) safeZipName else "$safeZipName.zip")
            var count = 0
            ZipOutputStream(FileOutputStream(target)).use { zip ->
                entries.forEach { path ->
                    val input = runCatching { readEntry(path) }.getOrNull() ?: return@forEach
                    val entryName = path.substringAfterLast('/').ifBlank { "media_$count" }
                    zip.putNextEntry(ZipEntry(entryName))
                    input.use { it.copyTo(zip) }
                    zip.closeEntry()
                    count++
                }
            }
            return ArchiveResult(displayPath = target.absolutePath, entryCount = count, sizeBytes = target.length())
        }
    }

    /** MediaStore içerik URI'sinden akış açar. */
    fun openMediaStoreUri(context: Context, uri: Uri): InputStream? =
        runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()

    /** Kayıt yolundan (göreli Pictures/MakaySave/ad.jpg) görüntülenebilir/okunabilir akış açar. */
    fun openByDisplayPath(context: Context, displayPath: String, type: MediaType): InputStream? {
        val file = File(displayPath)
        if (file.isAbsolute && file.exists()) return runCatching { file.inputStream() }.getOrNull()
        val name = displayPath.substringAfterLast('/')
        val collection = when (type) {
            MediaType.PHOTO, MediaType.GIF -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            MediaType.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            MediaType.AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        return runCatching {
            context.contentResolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.DISPLAY_NAME}=?",
                arrayOf(name),
                "${MediaStore.MediaColumns.DATE_ADDED} DESC"
            )?.use { c ->
                if (c.moveToFirst()) {
                    val id = c.getLong(0)
                    val uri = android.content.ContentUris.withAppendedId(collection, id)
                    context.contentResolver.openInputStream(uri)
                } else null
            }
        }.getOrNull()
    }
}
