package com.makay.save.util

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.makay.save.data.model.MediaType
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * İndirilen akışı cihaza kaydeder:
 *  - Android 10+ : MediaStore (Scoped Storage) ile Pictures/MakaySave, Movies/MakaySave, Music/MakaySave
 *  - Android 9-  : Doğrudan genel klasör + MediaScanner
 */
object MediaStoreSaver {

    data class SavedFile(
        val uri: Uri,
        val displayPath: String,
        val sizeBytes: Long
    )

    fun resolveMime(type: MediaType, ext: String): String = when (type) {
        MediaType.PHOTO -> when (ext.lowercase()) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "heic", "heif" -> "image/heic"
            else -> "image/jpeg"
        }
        MediaType.GIF -> "image/gif"
        MediaType.VIDEO -> when (ext.lowercase()) {
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            else -> "video/mp4"
        }
        MediaType.AUDIO -> when (ext.lowercase()) {
            "mp3" -> "audio/mpeg"
            "ogg", "opus" -> "audio/ogg"
            "wav" -> "audio/x-wav"
            else -> "audio/mp4"
        }
    }

    fun defaultExt(type: MediaType, mime: String? = null): String = when (type) {
        MediaType.PHOTO -> "jpg"
        MediaType.GIF -> "gif"
        MediaType.VIDEO -> "mp4"
        MediaType.AUDIO -> "m4a"
    }.let { fallback ->
        when {
            mime?.contains("png") == true -> "png"
            mime?.contains("webp") == true -> "webp"
            mime?.contains("webm") == true -> "webm"
            mime?.contains("quicktime") == true -> "mov"
            mime?.contains("mpeg") == true && mime.startsWith("audio") -> "mp3"
            mime?.contains("ogg") == true -> "ogg"
            else -> fallback
        }
    }

    /** Galeri ayrıntılarında görünecek medya bilgisi: açıklama + kaynak bağlantı. */
    internal fun buildDescription(caption: String?, sourceUrl: String?): String? {
        val parts = listOfNotNull(
            caption?.trim()?.takeIf { it.isNotEmpty() },
            sourceUrl?.trim()?.takeIf { it.isNotEmpty() }
        )
        return if (parts.isEmpty()) null else parts.joinToString("\n").take(1000)
    }

    private fun subDirFor(type: MediaType): String = when (type) {
        MediaType.PHOTO, MediaType.GIF -> Environment.DIRECTORY_PICTURES
        MediaType.VIDEO -> Environment.DIRECTORY_MOVIES
        MediaType.AUDIO -> Environment.DIRECTORY_MUSIC
    }

    private fun relativePath(type: MediaType, folder: String): String {
        val clean = Sanitize.folder(folder)
        return "${subDirFor(type)}/$clean"
    }

    /**
     * Akışı dosyaya yazar.
     * @param folder Pictures/ altındaki klasör (ör. "MakaySave")
     * @param fileName uzantısız tam dosya adı
     * @param type medya türü (hedef MediaStore koleksiyonu için)
     * @param mime MIME türü
     * @param input açılacak akış sağlayıcı
     * @param caption Medya bilgisi açıklaması (ayarlarda "Medya bilgilerini kaydet" açıksa)
     * @param sourceUrl Kaynak gönderi bağlantısı (medya bilgisi olarak saklanır)
     */
    fun save(
        context: Context,
        folder: String,
        fileName: String,
        type: MediaType,
        mime: String,
        input: () -> InputStream,
        caption: String? = null,
        sourceUrl: String? = null
    ): SavedFile {
        val ext = defaultExt(type, mime)
        val displayName = if (fileName.contains('.')) fileName else "$fileName.$ext"
        val safeName = FormatUtils.sanitizeFileName(displayName, 120)

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveWithMediaStore(context, folder, safeName, type, mime, input, caption, sourceUrl)
        } else {
            saveLegacy(context, folder, safeName, type, mime, input)
        }
    }

    private fun saveWithMediaStore(
        context: Context,
        folder: String,
        displayName: String,
        type: MediaType,
        mime: String,
        input: () -> InputStream,
        caption: String? = null,
        sourceUrl: String? = null
    ): SavedFile {
        val resolver = context.contentResolver
        val collection = when (type) {
            MediaType.PHOTO, MediaType.GIF -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            MediaType.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            MediaType.AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        // Aynı klasörde aynı ada sahip dosya varsa benzersiz ad üret (ör. "ad (1).jpg"):
        // bazı cihazlarda aynı adla ikinci insert önceki dosyanın üzerine yazabiliyor.
        val uniqueName = uniqueDisplayName(resolver, collection, relativePath(type, folder), displayName)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, uniqueName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath(type, folder))
            put(MediaStore.MediaColumns.IS_PENDING, 1)
            // Medya bilgileri: açıklama + kaynak bağlantı (galeri ayrıntılarında görünür)
            val description = buildDescription(caption, sourceUrl)
            if (description != null) {
                runCatching { put("description", description) }
            }
        }
        val uri = resolver.insert(collection, values)
            ?: throw IllegalStateException("MediaStore kaydı oluşturulamadı")
        var size = 0L
        try {
            resolver.openOutputStream(uri)?.use { out ->
                size = input().use { inp -> inp.copyTo(out) }
            } ?: throw IllegalStateException("Çıkış akışı açılamadı")
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        // IS_PENDING = 0 → medya galeride görünür
        val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
        runCatching { resolver.update(uri, done, null, null) }
        return SavedFile(uri = uri, displayPath = "${relativePath(type, folder)}/$uniqueName", sizeBytes = size)
    }

    /**
     * Hedef klasörde aynı adlı dosya varsa "ad (1).ext", "ad (2).ext" ... biçiminde benzersiz ad üretir.
     * Sorgu başarısız olursa ad olduğu gibi döner (insert yine denenir).
     */
    internal fun uniqueDisplayName(
        resolver: ContentResolver,
        collection: Uri,
        relativePath: String,
        displayName: String
    ): String {
        val exists: (String) -> Boolean = { candidate ->
            runCatching {
                resolver.query(
                    collection,
                    arrayOf(MediaStore.MediaColumns._ID),
                    "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
                    arrayOf(relativePath, candidate),
                    null
                )?.use { it.moveToFirst() } ?: false
            }.getOrDefault(false)
        }
        if (!exists(displayName)) return displayName
        val base = displayName.substringBeforeLast('.', displayName)
        val ext = displayName.substringAfterLast('.', "")
        for (i in 1..999) {
            val candidate = if (ext.isEmpty()) "$base ($i)" else "$base ($i).$ext"
            if (!exists(candidate)) return candidate
        }
        return "${base}_${System.currentTimeMillis()}" + if (ext.isEmpty()) "" else ".$ext"
    }

    @Suppress("DEPRECATION")
    private fun saveLegacy(
        context: Context,
        folder: String,
        displayName: String,
        type: MediaType,
        mime: String,
        input: () -> InputStream
    ): SavedFile {
        val baseDir = when (type) {
            MediaType.PHOTO, MediaType.GIF -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
            MediaType.VIDEO -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
            MediaType.AUDIO -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
        }
        val dir = File(baseDir, Sanitize.folder(folder))
        if (!dir.exists() && !dir.mkdirs()) {
            throw IllegalStateException("Klasör oluşturulamadı: ${dir.absolutePath}")
        }
        val file = uniqueFile(dir, displayName)
        var size = 0L
        try {
            size = input().use { inp ->
                file.outputStream().use { out -> inp.copyTo(out) }
            }
        } catch (e: Exception) {
            runCatching { file.delete() }
            throw e
        }
        runCatching {
            MediaScannerConnection.scanFile(context.applicationContext, arrayOf(file.absolutePath), arrayOf(mime), null)
        }
        return SavedFile(uri = Uri.fromFile(file), displayPath = file.absolutePath, sizeBytes = size)
    }

    /** Aynı adlı dosya varsa "ad (1).ext" biçiminde benzersiz ad üretir. */
    private fun uniqueFile(dir: File, displayName: String): File {
        var target = File(dir, displayName)
        if (!target.exists()) return target
        val base = displayName.substringBeforeLast('.', displayName)
        val ext = displayName.substringAfterLast('.', "")
        var i = 1
        while (target.exists() && i < 10_000) {
            val name = if (ext.isEmpty()) "$base ($i)" else "$base ($i).$ext"
            target = File(dir, name)
            i++
        }
        return target
    }

    /** İndirilenler klasörünü açmaya yarayan Uri (Android 10+ için Pictures). */
    fun folderUri(folder: String): Uri =
        MediaStore.Files.getContentUri("external")

    /** Uygulamanın medya klasöründeki dosyaları listeler (yalnızca dahili hata ayıklama için). */
    fun deleteFile(context: Context, savedUri: Uri): Boolean =
        runCatching { context.contentResolver.delete(savedUri, null, null) > 0 }.getOrDefault(false)

    fun isMediaUri(uri: Uri): Boolean = uri.scheme == ContentResolver.SCHEME_CONTENT
}

/** Klasör adı temizliği. */
object Sanitize {
    fun folder(name: String): String =
        name.replace(Regex("""[\\/:*?"<>|\r\n\t.]+"""), "_").trim().trim('_').ifBlank { "MakaySave" }.take(40)
}
