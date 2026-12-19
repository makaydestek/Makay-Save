package com.makay.save.worker

import java.net.URI

/**
 * HLS (m3u8) çalma listesi ayrıştırıcısı (saf). İki tür desteklenir:
 *  - Master playlist (`#EXT-X-STREAM-INF`): en yüksek bant genişlikli varyant seçilir
 *  - Media playlist (`#EXTINF`): segment URL'leri ve varsa `#EXT-X-MAP:URI="..."` init bölümü
 *
 * Parçalı yayınlarda (canlı / `#EXT-X-ENDLIST` yok) tek dosya indirilemez; [Media.isLive]
 * true döner ve çağıran taraf bunu desteklenmiyor olarak ele alır.
 */
object HlsPlaylist {

    data class Variant(val url: String, val bandwidth: Long)
    data class Media(
        val isMaster: Boolean,
        val variants: List<Variant>,
        val segments: List<String>,
        val initUrl: String?,
        val isLive: Boolean
    )

    fun parse(text: String, baseUrl: String): Media? {
        if (text.isBlank()) return null
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.none { it.startsWith("#EXTM3U") }) return null

        if (lines.any { it.startsWith("#EXT-X-STREAM-INF") }) {
            val variants = mutableListOf<Variant>()
            var pendingBandwidth = -1L
            for (line in lines) {
                if (line.startsWith("#EXT-X-STREAM-INF")) {
                    pendingBandwidth = Regex("BANDWIDTH=(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                } else if (!line.startsWith("#") && pendingBandwidth >= 0L) {
                    val resolved = resolve(baseUrl, line) ?: continue
                    variants.add(Variant(resolved, pendingBandwidth))
                    pendingBandwidth = -1L
                }
            }
            if (variants.isEmpty()) return null
            return Media(isMaster = true, variants = variants, segments = emptyList(), initUrl = null, isLive = false)
        }

        val segments = mutableListOf<String>()
        var initUrl: String? = null
        var isLive = true
        for (line in lines) {
            when {
                line.startsWith("#EXT-X-MAP") -> {
                    val uri = Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.get(1)
                    if (uri != null) initUrl = resolve(baseUrl, uri)
                }
                line.startsWith("#EXT-X-ENDLIST") || line.startsWith("#EXT-X-PLAYLIST-TYPE") -> {
                    if (line.startsWith("#EXT-X-ENDLIST")) isLive = false
                }
                line.startsWith("#EXT-X-PLAYLIST-TYPE:VOD") -> isLive = false
                !line.startsWith("#") -> resolve(baseUrl, line)?.let { segments.add(it) }
            }
        }
        if (segments.isEmpty()) return null
        return Media(isMaster = false, variants = emptyList(), segments = segments, initUrl = initUrl, isLive = isLive)
    }

    fun resolve(baseUrl: String, ref: String): String? {
        if (ref.isBlank()) return null
        return runCatching {
            val u = URI(ref)
            if (u.isAbsolute) ref else URI(baseUrl).resolve(ref).toString()
        }.getOrNull()
    }
}
