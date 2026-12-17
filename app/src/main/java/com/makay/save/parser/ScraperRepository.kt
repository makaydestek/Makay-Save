package com.makay.save.parser

import com.makay.save.data.model.LinkKind
import com.makay.save.data.model.MediaExtractionResult
import com.makay.save.data.model.MediaItem
import com.makay.save.data.model.MediaType
import com.makay.save.data.model.MediaVariant
import com.makay.save.data.model.ParsedLink
import com.makay.save.data.model.SocialPlatform
import com.makay.save.net.Http
import com.makay.save.util.LinkUtils
import com.makay.save.util.SoftErrorLogger
import okhttp3.Request
import okhttp3.ResponseBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.util.concurrent.TimeUnit

/**
 * Bağlantı çözme ana girişi:
 *  - Gömülü sayfa kaynağını (JSON/HTML/og etiketleri) ayrıştıran hızlı yol
 *  - Yedek: Kullanıcının gizli WebView'ında çalışan JS çıkarıcısının topladığı medya
 *  - Özel platform ayrıştırıcıları (Instagram/TikTok/YouTube/X/Twitter/Pinterest/Reddit...)
 */
class ScraperRepository {

    /** Gizli WebView'ın DOM'dan topladığı ham medya URL listesi. */
    data class CollectedMedia(val urls: List<String>, val pageUrl: String, val pageTitle: String? = null)

    /**
     * Hızlı yol: HTTP ile sayfa kaynağını al ve medyayı ayrıştır.
     * Gerekirse çağıran taraf [parseWithCollected] ile WebView sonucunu birleştirir.
     */
    fun resolve(url: String, quality: String = "best"): MediaExtractionResult {
        val link = LinkUtils.parseLink(url)
        if (link.platform.isGeneric && url.startsWith("http", ignoreCase = true)) {
            return resolveGeneric(link, quality)
        }
        return try {
            when (link.platform) {
                SocialPlatform.INSTAGRAM -> resolveInstagram(link, quality)
                SocialPlatform.TIKTOK -> resolveTikTok(link, quality)
                SocialPlatform.FACEBOOK -> resolveFacebook(link, quality)
                SocialPlatform.TWITTER -> resolveTwitter(link, quality)
                SocialPlatform.YOUTUBE -> resolveYouTube(link, quality)
                SocialPlatform.PINTEREST -> resolvePinterest(link, quality)
                SocialPlatform.THREADS -> resolveThreads(link, quality)
                SocialPlatform.REDDIT -> resolveReddit(link, quality)
                SocialPlatform.LINKEDIN -> resolveLinkedIn(link, quality)
                SocialPlatform.SNAPCHAT -> resolveSnapchat(link, quality)
                SocialPlatform.GENERIC -> resolveGeneric(link, quality)
            }
        } catch (e: Exception) {
            SoftErrorLogger.warn("Scraper", "resolve(${link.platform}) hata", e)
            MediaExtractionResult(
                sourceUrl = link.url,
                platform = link.platform,
                kind = link.kind,
                items = emptyList(),
                username = link.username,
                errorMessage = e.message ?: "Ayrıştırma hatası"
            )
        }
    }

    /**
     * WebView'ın topladığı medya URL'lerini mevcut sonuca ekler/öncelik verir.
     * Hızlı yol medya bulamadıysa ya da giriş gereken sayfalarda bu yol devreye girer.
     */
    fun mergeWithCollected(
        base: MediaExtractionResult,
        collected: CollectedMedia,
        quality: String = "best"
    ): MediaExtractionResult {
        if (collected.urls.isEmpty()) return base
        val existing = base.items.map { it.url }.toSet()
        val added = mutableListOf<MediaItem>()
        collected.urls.forEachIndexed { idx, rawUrl ->
            if (rawUrl in existing) return@forEachIndexed
            val type = guessType(rawUrl) ?: return@forEachIndexed
            val qualityUrl = applyQuality(rawUrl, quality)
            added.add(
                MediaItem(
                    id = "${base.platform.id}_collected_$idx",
                    platform = base.platform,
                    type = type,
                    url = qualityUrl,
                    thumbnailUrl = if (type == MediaType.VIDEO) base.items.firstOrNull()?.thumbnailUrl else qualityUrl,
                    caption = base.caption,
                    username = base.username,
                    shortcode = null,
                    permalink = base.sourceUrl
                )
            )
        }
        if (added.isEmpty()) return base
        return base.copy(items = dedupeItems(base.items + added), requiresLogin = false, errorMessage = null)
    }

    // ---------------------------------------------------------------------
    // HTTP yardımcıları
    // ---------------------------------------------------------------------

    private fun fetchHtml(url: String, mobile: Boolean = false, platformId: String? = null): String? {
        val client = if (platformId != null && platformId.isNotEmpty()) Http.authedClient else Http.client
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", if (mobile) Http.MOBILE_UA else Http.DESKTOP_UA)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "tr-TR,tr;q=0.9,en-US;q=0.8,en;q=0.7")
            .apply {
                if (platformId != null && platformId == "instagram") {
                    header("X-IG-App-ID", "936619743392459")
                    header("X-ASBD-ID", "198387")
                }
            }
            .build()
        return try {
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) SoftErrorLogger.warn("Scraper", "HTTP ${resp.code} $url")
                resp.body?.string()
            }
        } catch (e: Exception) {
            SoftErrorLogger.warn("Scraper", "fetchHtml hata $url", e)
            null
        }
    }

    private fun fetchText(url: String, platformId: String? = null): String? {
        val client = if (platformId != null) Http.authedClient else Http.client
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", Http.DESKTOP_UA)
            .header("Accept", "application/json,text/plain,*/*")
            .header("Accept-Language", "tr-TR,tr;q=0.9,en;q=0.8")
            .build()
        return runCatching {
            client.newCall(request).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
    }

    private fun resolveFinalUrl(url: String, platformId: String): String {
        return runCatching {
            val client = Http.authedClient
            val request = Request.Builder().url(url).header("User-Agent", Http.MOBILE_UA).build()
            client.newCall(request).execute().use { resp -> resp.request.url.toString() }
        }.getOrDefault(url)
    }

    // ---------------------------------------------------------------------
    // Instagram
    // ---------------------------------------------------------------------

    private fun resolveInstagram(link: ParsedLink, quality: String): MediaExtractionResult {
        val html = fetchHtml(link.url, mobile = false, platformId = "instagram")
            ?: return MediaExtractionResult(link.url, SocialPlatform.INSTAGRAM, link.kind, emptyList(), link.username, errorMessage = "Sayfa alınamadı")
        val requiresLogin = html.contains("accounts/login") && html.contains("loginForm") ||
            html.contains("\"LoginAndSignupPage\"") ||
            (html.length < 40_000 && html.contains("login", ignoreCase = true) && !html.contains("sharedData"))

        val items = InstagramParser.parse(html, link, quality)
        val needAuth = requiresLogin && items.isEmpty()
        return MediaExtractionResult(
            sourceUrl = link.url,
            platform = SocialPlatform.INSTAGRAM,
            kind = link.kind,
            items = items,
            username = link.username,
            caption = items.firstOrNull()?.caption,
            requiresLogin = needAuth,
            errorMessage = if (needAuth) "Giriş gerekli" else null
        )
    }

    // ---------------------------------------------------------------------
    // TikTok
    // ---------------------------------------------------------------------

    private fun resolveTikTok(link: ParsedLink, quality: String): MediaExtractionResult {
        val finalUrl = if (link.kind == LinkKind.SHORT) resolveFinalUrl(link.url, "tiktok") else link.url
        val parsed = LinkUtils.parseLink(finalUrl).takeIf { it.platform == SocialPlatform.TIKTOK } ?: link
        val html = fetchHtml(finalUrl, mobile = true, platformId = "tiktok")
            ?: return MediaExtractionResult(finalUrl, SocialPlatform.TIKTOK, parsed.kind, emptyList(), parsed.username, errorMessage = "Sayfa alınamadı")
        val items = TikTokParser.parse(html, parsed, quality)
        val needAuth = items.isEmpty() && (html.contains("captcha", true) || html.contains("login", true))
        return MediaExtractionResult(
            sourceUrl = finalUrl,
            platform = SocialPlatform.TIKTOK,
            kind = parsed.kind,
            items = items,
            username = parsed.username ?: items.firstOrNull()?.username,
            caption = items.firstOrNull()?.caption,
            requiresLogin = needAuth,
            errorMessage = if (needAuth) "Giriş gerekli" else null
        )
    }

    // ---------------------------------------------------------------------
    // Facebook
    // ---------------------------------------------------------------------

    private fun resolveFacebook(link: ParsedLink, quality: String): MediaExtractionResult {
        val finalUrl = if (link.kind == LinkKind.VIDEO && link.shortcode != null && link.url.contains("fb.watch")) {
            resolveFinalUrl(link.url, "facebook")
        } else link.url
        val mobileUrl = finalUrl.replace("://www.facebook.com", "://m.facebook.com")
            .replace("://facebook.com", "://m.facebook.com")
        val html = fetchHtml(mobileUrl, mobile = true, platformId = "facebook")
            ?: return MediaExtractionResult(link.url, SocialPlatform.FACEBOOK, link.kind, emptyList(), link.username, errorMessage = "Sayfa alınamadı")
        val items = FacebookParser.parse(html, link.copy(url = mobileUrl), quality)
        val needAuth = items.isEmpty() && (html.contains("loginform", true) || html.contains("checkpoint", true))
        return MediaExtractionResult(
            sourceUrl = link.url,
            platform = SocialPlatform.FACEBOOK,
            kind = link.kind,
            items = items,
            username = link.username,
            caption = items.firstOrNull()?.caption,
            requiresLogin = needAuth,
            errorMessage = if (needAuth) "Giriş gerekli" else null
        )
    }

    // ---------------------------------------------------------------------
    // X (Twitter)
    // ---------------------------------------------------------------------

    private fun resolveTwitter(link: ParsedLink, quality: String): MediaExtractionResult {
        val html = fetchHtml(link.url, platformId = "twitter")
            ?: return MediaExtractionResult(link.url, SocialPlatform.TWITTER, link.kind, emptyList(), link.username, errorMessage = "Sayfa alınamadı")
        val items = TwitterParser.parse(html, link, quality)
        val needAuth = items.isEmpty() && (html.contains("login", true) || html.contains("signin", true))
        return MediaExtractionResult(
            sourceUrl = link.url,
            platform = SocialPlatform.TWITTER,
            kind = link.kind,
            items = items,
            username = link.username,
            caption = items.firstOrNull()?.caption,
            requiresLogin = needAuth,
            errorMessage = if (needAuth) "Giriş gerekli" else null
        )
    }

    // ---------------------------------------------------------------------
    // YouTube
    // ---------------------------------------------------------------------

    private fun resolveYouTube(link: ParsedLink, quality: String): MediaExtractionResult {
        val videoId = link.shortcode ?: run {
            val uri = runCatching { java.net.URI(link.url) }.getOrNull()
            uri?.query?.split('&')?.firstOrNull { it.startsWith("v=") }?.substringAfter("v=")
        }
        if (videoId.isNullOrBlank()) {
            return MediaExtractionResult(link.url, SocialPlatform.YOUTUBE, link.kind, emptyList(), link.username, errorMessage = "Video kimliği bulunamadı")
        }
        val html = fetchHtml("https://www.youtube.com/watch?v=$videoId", mobile = true, platformId = "youtube")
            ?: return MediaExtractionResult(link.url, SocialPlatform.YOUTUBE, link.kind, emptyList(), errorMessage = "Sayfa alınamadı")
        val items = YouTubeParser.parse(html, link, videoId, quality)
        return MediaExtractionResult(
            sourceUrl = link.url,
            platform = SocialPlatform.YOUTUBE,
            kind = link.kind,
            items = items,
            username = link.username,
            caption = items.firstOrNull()?.caption,
            errorMessage = if (items.isEmpty()) "Video akışı bulunamadı" else null
        )
    }

    // ---------------------------------------------------------------------
    // Pinterest
    // ---------------------------------------------------------------------

    private fun resolvePinterest(link: ParsedLink, quality: String): MediaExtractionResult {
        val finalUrl = if (link.kind == LinkKind.PIN && link.url.contains("pin.it")) resolveFinalUrl(link.url, "pinterest") else link.url
        val parsed = LinkUtils.parseLink(finalUrl).takeIf { it.platform == SocialPlatform.PINTEREST } ?: link
        val html = fetchHtml(finalUrl, mobile = false, platformId = "pinterest")
            ?: return MediaExtractionResult(finalUrl, SocialPlatform.PINTEREST, parsed.kind, emptyList(), parsed.username, errorMessage = "Sayfa alınamadı")
        val items = PinterestParser.parse(html, parsed, quality)
        return MediaExtractionResult(
            sourceUrl = finalUrl,
            platform = SocialPlatform.PINTEREST,
            kind = parsed.kind,
            items = items,
            username = parsed.username,
            caption = items.firstOrNull()?.caption,
            errorMessage = if (items.isEmpty()) "Medya bulunamadı" else null
        )
    }

    // ---------------------------------------------------------------------
    // Threads / Reddit / LinkedIn / Snapchat (genel JSON odaklı)
    // ---------------------------------------------------------------------

    private fun resolveThreads(link: ParsedLink, quality: String): MediaExtractionResult {
        val html = fetchHtml(link.url, platformId = "threads")
            ?: return MediaExtractionResult(link.url, SocialPlatform.THREADS, link.kind, emptyList(), link.username, errorMessage = "Sayfa alınamadı")
        val items = GenericMetaParser.parse(html, link, quality, SocialPlatform.THREADS)
        return MediaExtractionResult(link.url, SocialPlatform.THREADS, link.kind, items, link.username, items.firstOrNull()?.caption, items.isEmpty())
    }

    private fun resolveReddit(link: ParsedLink, quality: String): MediaExtractionResult {
        val jsonUrl = link.url.trimEnd('/') + ".json"
        val text = fetchText(jsonUrl, "reddit")
            ?: fetchHtml(link.url, platformId = "reddit")
            ?: return MediaExtractionResult(link.url, SocialPlatform.REDDIT, link.kind, emptyList(), link.username, errorMessage = "Sayfa alınamadı")
        val items = RedditParser.parse(text, link, quality)
        return MediaExtractionResult(link.url, SocialPlatform.REDDIT, link.kind, items, link.username, items.firstOrNull()?.caption, items.isEmpty())
    }

    private fun resolveLinkedIn(link: ParsedLink, quality: String): MediaExtractionResult {
        val html = fetchHtml(link.url, platformId = "linkedin")
            ?: return MediaExtractionResult(link.url, SocialPlatform.LINKEDIN, link.kind, emptyList(), link.username, errorMessage = "Sayfa alınamadı")
        val items = GenericMetaParser.parse(html, link, quality, SocialPlatform.LINKEDIN)
        val needAuth = items.isEmpty() && (html.contains("authwall", true) || html.contains("login", true))
        return MediaExtractionResult(link.url, SocialPlatform.LINKEDIN, link.kind, items, link.username, items.firstOrNull()?.caption, needAuth)
    }

    private fun resolveSnapchat(link: ParsedLink, quality: String): MediaExtractionResult {
        val html = fetchHtml(link.url, platformId = "snapchat")
            ?: return MediaExtractionResult(link.url, SocialPlatform.SNAPCHAT, link.kind, emptyList(), link.username, errorMessage = "Sayfa alınamadı")
        val items = GenericMetaParser.parse(html, link, quality, SocialPlatform.SNAPCHAT)
        return MediaExtractionResult(link.url, SocialPlatform.SNAPCHAT, link.kind, items, link.username, items.firstOrNull()?.caption, items.isEmpty())
    }

    private fun resolveGeneric(link: ParsedLink, quality: String): MediaExtractionResult {
        val html = fetchHtml(link.url)
            ?: return MediaExtractionResult(link.url, SocialPlatform.GENERIC, link.kind, emptyList(), null, errorMessage = "Sayfa alınamadı")
        val items = GenericMetaParser.parse(html, link, quality, SocialPlatform.GENERIC)
        return MediaExtractionResult(link.url, SocialPlatform.GENERIC, link.kind, items, null, items.firstOrNull()?.caption)
    }

    // ---------------------------------------------------------------------
    // Kalite + tür yardımcıları
    // ---------------------------------------------------------------------

    /** URL'ye kalite parametresi ekler (SnapCDN/CDN, TikTok vb.). */
    fun applyQuality(url: String, quality: String): String {
        if (quality == "best") return url
        return runCatching {
            val lower = url.lowercase()
            val isCdn = lower.contains("tiktokcdn") || lower.contains("tiktokv") || lower.contains("byteoversea")
            if (isCdn && quality == "low") {
                // TikTok düşük kalite (576p) + bytevc1 yerine h264
                url.replace("bytevc1", "h264")
            } else url
        }.getOrDefault(url)
    }

    fun guessType(url: String): MediaType? {
        val path = runCatching { java.net.URI(url).path ?: url }.getOrDefault(url)
        val ext = path.substringAfterLast('.', "").substringBefore('?').substringBefore('&').lowercase()
        MediaType.fromExtension(ext)?.let { return it }
        val lower = url.lowercase()
        return when {
            lower.contains(".mp4") || lower.contains("video") || lower.contains("mime_type=video") -> MediaType.VIDEO
            lower.contains(".gif") -> MediaType.GIF
            lower.contains(".mp3") || lower.contains(".m4a") || lower.contains("audio") -> MediaType.AUDIO
            lower.contains(".jpg") || lower.contains(".jpeg") || lower.contains(".webp") || lower.contains(".png") || lower.contains("image") -> MediaType.PHOTO
            else -> null
        }
    }

    fun dedupeItems(items: List<MediaItem>): List<MediaItem> {
        val seen = HashSet<String>()
        val out = mutableListOf<MediaItem>()
        items.forEach { item ->
            // Aynı URL veya aynı ayrıntı tekrarını ele
            val key = item.url.substringBefore('?').trimEnd('/')
            if (seen.add(key)) out.add(item) else {
                // Var olanı koru; eksik varyantı birleştir
                val idx = out.indexOfFirst { it.url.substringBefore('?').trimEnd('/') == key }
                if (idx >= 0) {
                    val old = out[idx]
                    val merged = old.copy(variants = (old.variants + item.variants).distinctBy { it.url })
                    out[idx] = merged
                }
            }
        }
        return out
    }

    /** WebView'den gelen bir URL listesini indirme öğelerine çevirir. */
    fun itemsFromCollected(
        platform: SocialPlatform,
        urls: List<String>,
        quality: String = "best",
        caption: String? = null,
        username: String? = null,
        permalink: String? = null
    ): List<MediaItem> {
        return urls.mapNotNull { raw ->
            val type = guessType(raw) ?: return@mapNotNull null
            MediaItem(
                id = "${platform.id}_${raw.hashCode()}",
                platform = platform,
                type = type,
                url = applyQuality(raw, quality),
                thumbnailUrl = if (type == MediaType.VIDEO) null else raw,
                caption = caption,
                username = username,
                permalink = permalink
            )
        }
    }

    /**
     * Profil sayfasında "daha fazla yükle" (cursor) için sonraki sayfayı çeker.
     * Şu an ilk sayfa birleştirilir; ek sayfalar WebView sonsuz kaydırma ile gelir.
     */
    fun nextCursor(url: String): String? = null

    companion object {
        private val decodeRegex = Regex("""%([0-9A-Fa-f]{2})""")

        fun decodeUriComponent(value: String): String =
            runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

        fun unescapeJsonString(value: String): String {
            var s = value
                .replace("\\u0026", "&")
                .replace("\\u003d", "=")
                .replace("\\/", "/")
                .replace("\\u002F", "/")
                .replace("\\u0025", "%")
                .replace("\\u003F", "?")
                .replace("\\u003A", ":")
            s = decodeRegex.replace(s) { m ->
                val code = m.groupValues[1].toInt(16)
                if (code in 32..126) code.toChar().toString() else m.value
            }
            return s
        }
    }
}
