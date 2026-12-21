package com.makay.save.data.model

/** Medya içerik türü. */
enum class MediaType(val id: String) {
    PHOTO("photo"),
    VIDEO("video"),
    GIF("gif"),
    AUDIO("audio");

    companion object {
        fun fromId(id: String?): MediaType =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: PHOTO

        fun fromMime(mime: String?): MediaType? {
            val m = mime?.lowercase() ?: return null
            return when {
                m.startsWith("video/") -> VIDEO
                m == "image/gif" -> GIF
                m.startsWith("image/") -> PHOTO
                m.startsWith("audio/") -> AUDIO
                else -> null
            }
        }

        fun fromExtension(ext: String?): MediaType? {
            val e = ext?.lowercase() ?: return null
            return when (e) {
                "jpg", "jpeg", "png", "webp", "heic", "heif", "bmp" -> PHOTO
                "gif" -> GIF
                "mp4", "m4v", "mov", "webm", "mkv", "3gp", "ts" -> VIDEO
                "mp3", "m4a", "aac", "ogg", "opus", "wav" -> AUDIO
                else -> null
            }
        }
    }
}

/** Bir medya öğesinin indirilebilir varyantı (kalite seçenekleri). */
data class MediaVariant(
    val url: String,
    val quality: String = "",
    val width: Int? = null,
    val height: Int? = null,
    val type: MediaType,
    val label: String = ""
)

/** Ayrıştırılmış tek bir medya öğesi. */
data class MediaItem(
    val id: String,
    val platform: SocialPlatform,
    val type: MediaType,
    val url: String,
    val thumbnailUrl: String? = null,
    val caption: String? = null,
    val username: String? = null,
    val shortcode: String? = null,
    val permalink: String? = null,
    val durationMs: Long? = null,
    val width: Int? = null,
    val height: Int? = null,
    val fileSize: Long? = null,
    val variants: List<MediaVariant> = emptyList(),
    val isCarouselChild: Boolean = false,
    /** Video only akışlarda ayrı ses akışı URL'si (indirmede video+ses birleştirilir). */
    val audioUrl: String? = null
) {
    /** Bu öğe için indirilebilecek tüm varyantlar; ana URL her zaman ilk sıradadır. */
    val allVariants: List<MediaVariant>
        get() = buildList {
            add(MediaVariant(url = url, quality = "varsayılan", type = type, width = width, height = height, label = "Ana"))
            variants.forEach { v ->
                if (v.url != url && none { it.url == v.url }) add(v)
            }
        }

    fun key(): String = "$platform|$type|${url.hashCode()}"
}

/** Bir bağlantının genel ayrıştırma sonucu. */
data class MediaExtractionResult(
    val sourceUrl: String,
    val platform: SocialPlatform,
    val kind: LinkKind,
    val items: List<MediaItem>,
    val username: String? = null,
    val caption: String? = null,
    val requiresLogin: Boolean = false,
    val errorMessage: String? = null,
    /** [com.makay.save.parser.ExtractionProblem] adı (BOT_CHECK, LOGIN_REQUIRED, ...). */
    val problemCode: String? = null,
    /** Profil listelemesinde "next page" bilgisi (varsa). */
    val nextCursor: String? = null,
    val hasMore: Boolean = false,
    val fetchedAt: Long = System.currentTimeMillis()
) {
    val isEmpty: Boolean get() = items.isEmpty()

    /** Kullanıcıya gösterilecek eylem önerisi (bağlam menüsüne göre). */
    val problemHint: String? get() = problemCode?.let { code -> com.makay.save.parser.ExtractionProblem.entries.firstOrNull { it.name == code }?.hint }
}

/** Bir bağlantının geçmişte niçin çözüldüğünün kaydı. */
data class ResolvedLinkRecord(
    val id: String,
    val url: String,
    val platformId: String,
    val kind: String,
    val title: String?,
    val thumbnailUrl: String?,
    val mediaCount: Int,
    val timestamp: Long
)
