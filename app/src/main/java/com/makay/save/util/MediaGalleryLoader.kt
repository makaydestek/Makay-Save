package com.makay.save.util

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.makay.save.data.model.MediaType
import com.makay.save.data.model.SocialPlatform

/**
 * Uygulamanın kayıt klasöründeki (Pictures/MakaySave, Movies/MakaySave, Music/MakaySave)
 * medyayı MediaStore üzerinden listeler. Uygulama içi galeri için kullanılır.
 */
object MediaGalleryLoader {

    data class GalleryMedia(
        val id: String,
        val uri: Uri,
        val displayName: String,
        val relativePath: String,
        val sizeBytes: Long,
        val dateAdded: Long,
        val mime: String,
        val type: MediaType,
        val width: Int = 0,
        val height: Int = 0,
        val durationMs: Long = 0L
    ) {
        /** Dosya adından platform etiketi türetir (instagram_@user_video_... biçiminden). */
        val platform: SocialPlatform
            get() = SocialPlatform.entries.firstOrNull { displayName.startsWith(it.id + "_", ignoreCase = true) } ?: SocialPlatform.GENERIC

        val username: String?
            get() = displayName.split('_').firstOrNull { it.startsWith("@") }?.removePrefix("@")
    }

    private val TYPES = listOf(MediaType.PHOTO, MediaType.VIDEO, MediaType.AUDIO)

    /** Kayıt klasöründeki tüm medyayı en yeniden eskiye döner. */
    fun load(context: Context, folder: String): List<GalleryMedia> {
        val cleanFolder = Sanitize.folder(folder)
        return TYPES.flatMap { type -> query(context, collectionFor(type), cleanFolder, type) }
            .sortedByDescending { it.dateAdded }
    }

    private fun collectionFor(type: MediaType): Uri = when (type) {
        MediaType.PHOTO, MediaType.GIF -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        MediaType.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        MediaType.AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    }

    private fun query(context: Context, collection: Uri, folder: String, type: MediaType): List<GalleryMedia> {
        val out = mutableListOf<GalleryMedia>()
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.MediaColumns.MIME_TYPE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(MediaStore.MediaColumns.RELATIVE_PATH)
            if (type == MediaType.PHOTO) {
                add(MediaStore.Images.ImageColumns.WIDTH)
                add(MediaStore.Images.ImageColumns.HEIGHT)
            }
            if (type == MediaType.VIDEO) {
                add(MediaStore.Video.VideoColumns.WIDTH)
                add(MediaStore.Video.VideoColumns.HEIGHT)
                add(MediaStore.Video.VideoColumns.DURATION)
            }
        }.toTypedArray()
        val selection: String
        val args: Array<String>
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
            args = arrayOf("%$folder%")
        } else {
            selection = "${MediaStore.MediaColumns.DATA} LIKE ?"
            args = arrayOf("%/$folder/%")
        }
        runCatching {
            context.contentResolver.query(collection, projection, selection, args, "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val dateCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val mimeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val relCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH) else -1
                val wCol = c.getColumnIndex("width")
                val hCol = c.getColumnIndex("height")
                val dCol = c.getColumnIndex("duration")
                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    val name = c.getString(nameCol) ?: continue
                    val uri = ContentUris.withAppendedId(collection, id)
                    out.add(
                        GalleryMedia(
                            id = "${type.id}_$id",
                            uri = uri,
                            displayName = name,
                            relativePath = if (relCol >= 0) c.getString(relCol) ?: "" else "",
                            sizeBytes = c.getLong(sizeCol),
                            dateAdded = c.getLong(dateCol) * 1000L,
                            mime = c.getString(mimeCol) ?: "",
                            type = type,
                            width = if (wCol >= 0) c.getInt(wCol) else 0,
                            height = if (hCol >= 0) c.getInt(hCol) else 0,
                            durationMs = if (dCol >= 0) c.getLong(dCol) else 0L
                        )
                    )
                }
            }
        }.onFailure { SoftErrorLogger.warn("MediaGallery", "Medya sorgulanamadı ($type)", it) }
        return out
    }
}
