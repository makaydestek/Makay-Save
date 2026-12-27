package com.makay.save.worker

import com.makay.save.data.model.DownloadRecord
import com.makay.save.data.model.MediaType
import com.makay.save.util.FormatUtils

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
