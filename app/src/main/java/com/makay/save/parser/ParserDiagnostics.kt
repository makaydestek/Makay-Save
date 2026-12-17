package com.makay.save.parser

import com.makay.save.data.model.MediaItem
import com.makay.save.data.model.ParsedLink
import com.makay.save.data.model.SocialPlatform
import com.makay.save.util.LinkUtils

/**
 * Ayrıştırıcıları canlı HTML/JSON örnekleri üzerinde denemek için teşhis aracı.
 * Uygulama içinden (hata ayıklama ekranı) veya birim testlerinden çağrılabilir.
 *
 * Kullanım:
 * ```
 * val report = ParserDiagnostics.run("https://www.instagram.com/p/ABC/", html)
 * println(report)
 * ```
 */
object ParserDiagnostics {

    data class Report(
        val url: String,
        val platform: String,
        val kind: String,
        val itemCount: Int,
        val items: List<MediaItem>,
        val error: String? = null,
        val problemCode: String? = null
    ) {
        override fun toString(): String =
            "$platform/$kind → $itemCount medya" + (error?.let { " · hata: $it" } ?: "") +
                (problemCode?.let { " · teşhis: $it" } ?: "")
    }

    /** URL + sayfa kaynağından ilgili platform ayrıştırıcısını doğrudan çalıştırır (ağ yok). */
    fun run(url: String, html: String, quality: String = "best"): Report {
        val link = LinkUtils.parseLink(url)
        return try {
            val items = parseRaw(link, html, quality)
            if (items.isEmpty()) {
                val problem = ExtractionDiagnostics.classify(html, 200, link.platform.id)
                Report(url, link.platform.name, link.kind.name, 0, emptyList(), problem.userMessage, problem.name)
            } else {
                Report(url, link.platform.name, link.kind.name, items.size, items)
            }
        } catch (e: Exception) {
            Report(url, link.platform.name, link.kind.name, 0, emptyList(), e.message ?: e.javaClass.simpleName)
        }
    }

    /** Ham HTML'i platforma özel ayrıştırıcıya verir (ağ yok, sadece saf ayrıştırma). */
    fun parseRaw(link: ParsedLink, html: String, quality: String = "best"): List<MediaItem> {
        return when (link.platform) {
            SocialPlatform.INSTAGRAM -> InstagramParser.parse(html, link, quality)
            SocialPlatform.TIKTOK -> TikTokParser.parse(html, link, quality)
            SocialPlatform.FACEBOOK -> FacebookParser.parse(html, link, quality)
            SocialPlatform.TWITTER -> TwitterParser.parse(html, link, quality)
            SocialPlatform.YOUTUBE -> {
                val videoId = link.shortcode ?: run {
                    val uri = runCatching { java.net.URI(link.url) }.getOrNull()
                    uri?.query?.split('&')?.firstOrNull { it.startsWith("v=") }?.substringAfter("v=")
                }
                if (videoId.isNullOrBlank()) emptyList()
                else YouTubeParser.parse(html, link, videoId, quality)
            }
            SocialPlatform.PINTEREST -> PinterestParser.parse(html, link, quality)
            SocialPlatform.REDDIT -> RedditParser.parse(html, link, quality)
            SocialPlatform.THREADS -> GenericMetaParser.parse(html, link, quality, SocialPlatform.THREADS)
            SocialPlatform.LINKEDIN -> GenericMetaParser.parse(html, link, quality, SocialPlatform.LINKEDIN)
            SocialPlatform.SNAPCHAT -> GenericMetaParser.parse(html, link, quality, SocialPlatform.SNAPCHAT)
            SocialPlatform.GENERIC -> GenericMetaParser.parse(html, link, quality, SocialPlatform.GENERIC)
        }
    }

    /** Bir bağlantı için hızlı sağlık sonucu. */
    fun quickHealth(link: ParsedLink, html: String): Boolean = parseRaw(link, html).isNotEmpty()

    /** Desteklenen tüm platformlar için örnek (url, html) çifti üretir (demo/regresyon amaçlı). */
    fun sampleFor(platform: SocialPlatform): Pair<String, String> {
        return when (platform) {
            SocialPlatform.INSTAGRAM -> "https://www.instagram.com/p/ABC123/" to
                """<html><head><meta property="og:image" content="https://scontent.cdninstagram.com/photo.jpg"></head><body></body></html>"""
            SocialPlatform.TIKTOK -> "https://www.tiktok.com/@user/video/7391234567890" to
                """<html><body><script type="application/json">{"__DEFAULT_SCOPE__":{"webapp.video-detail":{"itemInfo":{"itemStruct":{"id":"7391234567890","desc":"demo","author":{"uniqueId":"user"},"video":{"playAddr":"https://v16.tiktokcdn.com/a.mp4","cover":"https://p16.tiktokcdn.com/c.jpg"}}}}}}</script></body></html>"""
            SocialPlatform.FACEBOOK -> "https://www.facebook.com/user/videos/123/" to
                """<html><head><meta property="og:image" content="https://scontent.xx.fbcdn.net/t.jpg"></head><body><script>{"hd_src":"https://video.xx.fbcdn.net/hd.mp4"}</script></body></html>"""
            SocialPlatform.TWITTER -> "https://x.com/user/status/123" to
                """<html><head><meta property="og:image" content="https://pbs.twimg.com/media/x.jpg"></head><body><script>{"video_info":{"variants":[{"url":"https://video.twimg.com/a.mp4","content_type":"video/mp4"}]}}</script></body></html>"""
            SocialPlatform.YOUTUBE -> "https://www.youtube.com/watch?v=abc123" to
                """<html><head><meta property="og:title" content="Demo"></head><body><script>var p={"streamingData":{"adaptiveFormats":[{"mimeType":"video/mp4","url":"https://rr1.googlevideo.com/videoplayback?id=720&itag=22","width":1280,"height":720,"qualityLabel":"720p"}]}};</script></body></html>"""
            SocialPlatform.PINTEREST -> "https://www.pinterest.com/pin/123/" to
                """<html><head><meta property="og:image" content="https://i.pinimg.com/236x/a.jpg"></head></html>"""
            SocialPlatform.REDDIT -> "https://www.reddit.com/r/test/comments/abc/t/" to
                """[{"kind":"Listing","data":{"children":[{"kind":"t3","data":{"title":"t","author":"u","permalink":"/r/test/comments/abc/t/","is_video":true,"secure_media":{"reddit_video":{"fallback_url":"https://v.redd.it/a/DASH_720.mp4"}}}}]}}]"""
            else -> "https://example.com/page" to
                """<html><head><meta property="og:image" content="https://cdn.example.com/i.jpg"><meta property="og:title" content="Demo"></head></html>"""
        }
    }
}
