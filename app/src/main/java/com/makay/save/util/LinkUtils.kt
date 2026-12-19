package com.makay.save.util

import com.makay.save.data.model.LinkKind
import com.makay.save.data.model.ParsedLink
import com.makay.save.data.model.SocialPlatform
import java.net.URI

/**
 * Paylaşılan metnin içinden sosyal medya bağlantısını ayıklar ve platform/tür bilgisini çözer.
 * Instagram, TikTok kısa linkleri, Facebook, X, YouTube, Pinterest, Threads, Reddit, LinkedIn,
 * Snapchat ve genel web sayfalarını destekler.
 */
object LinkUtils {

    private val URL_REGEX = Regex(
        """https?://[^\s<>"']+""",
        RegexOption.IGNORE_CASE
    )

    private val SHORT_INSTAGRAM_HOSTS = setOf("instagr.am", "l.instagram.com")
    private val FACEBOOK_HOSTS = setOf("fb.watch")

    /** Metindeki ilk http(s) URL'yi döner. */
    fun extractFirstUrl(text: String?): String? {
        val raw = text?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val match = URL_REGEX.find(raw)?.value ?: return null
        return cleanUrl(match)
    }

    /** Metindeki tüm URL'leri döner. */
    fun extractUrls(text: String?): List<String> {
        val raw = text?.trim().orEmpty()
        if (raw.isEmpty()) return emptyList()
        return URL_REGEX.findAll(raw).map { cleanUrl(it.value) }.filter { it.isNotEmpty() }.toList()
    }

    /** Sondaki yaygın noktalama / parantez / kopyalama kalıntılarını temizler. */
    fun cleanUrl(url: String): String {
        var u = url.trim()
        // Instagram/TikTok paylaşımından kopyalama bazen sona "==" ekler (base64 URL parçası gibi görünür)
        while (u.endsWith("==") || u.endsWith("=")) {
            val trimmed = u.trimEnd('=')
            if (trimmed.isEmpty() || trimmed.endsWith("://")) break
            u = trimmed
        }
        u = u.trimEnd(')', ']', '}', ',', '.', ';', ':', '"', '\'', '>', '<')
        // "?" veya "&" ile biten kullanılamaz kuyrukları at
        while (u.endsWith('?') || u.endsWith('&') || u.endsWith('#')) {
            u = u.dropLast(1)
        }
        return u
    }

    /**
     * Instagram bağlantılarında takip parametrelerini (igsh, utm_*, img_index vb.) temizler;
     * paylaşılan kopyada gelen ekstra parçalar ayrıştırıcıyı bozmasın.
     */
    fun normalizeForFetch(url: String): String {
        val clean = cleanUrl(url)
        return runCatching {
            val uri = java.net.URI(clean)
            val host = (uri.host ?: return@runCatching clean).lowercase()
            if (!host.contains("instagram.com") && !host.contains("instagr.am")) return@runCatching clean
            val query = uri.query
            if (query.isNullOrBlank()) return@runCatching clean
            val keep = query.split('&').filter { part ->
                val key = part.substringBefore('=').lowercase()
                // İçerik kimliğini etkilemeyen takip parametreleri
                key !in setOf("igsh", "igshid", "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content", "hl", "img_index", "utm_name", "s", "share_id")
            }
            if (keep.isEmpty()) {
                // Sorgu tamamen gereksizse at
                val withoutQuery = clean.substringBefore('?')
                return@runCatching withoutQuery
            }
            clean
        }.getOrDefault(clean)
    }

    /** Host'u normalize eder (www./m. öneklerini kaldırır). */
    fun normalizedHost(uri: URI): String {
        val raw = uri.host?.lowercase() ?: ""
        return raw.removePrefix("www.").removePrefix("m.").removePrefix("mobile.")
    }

    /**
     * URL'yi platform, tür, kullanıcı adı ve shortcode bilgisine dönüştürür.
     * Tanınamazsa GENERIC platformu ve UNKNOWN türü döner.
     */
    fun parseLink(rawUrl: String): ParsedLink {
        val url = cleanUrl(rawUrl)
        val uri = runCatching { URI(url) }.getOrNull()
            ?: return ParsedLink(url, SocialPlatform.GENERIC, LinkKind.UNKNOWN)
        val host = normalizedHost(uri)
        if (host.isEmpty()) return ParsedLink(url, SocialPlatform.GENERIC, LinkKind.UNKNOWN)
        val path = uri.path.orEmpty().trim('/')
        val segments = if (path.isEmpty()) emptyList() else path.split('/')

        return when {
            host.endsWith("instagram.com") || SHORT_INSTAGRAM_HOSTS.any { host == it || host.endsWith(".$it") } ->
                parseInstagram(url, segments)

            host == "vm.tiktok.com" || host == "vt.tiktok.com" ->
                ParsedLink(url, SocialPlatform.TIKTOK, LinkKind.SHORT)
            host == "tiktok.com" || host.endsWith(".tiktok.com") ->
                parseTikTok(url, segments)

            host == "facebook.com" || host.endsWith(".facebook.com") || host == "fb.watch" ->
                parseFacebook(url, segments, host)

            host == "x.com" || host == "twitter.com" || host.endsWith(".twitter.com") ->
                parseTwitter(url, segments)

            host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com") ->
                parseYouTube(url, segments, host)

            host == "pinterest.com" || host.endsWith(".pinterest.com") || host == "pin.it" ->
                parsePinterest(url, segments, host)

            host == "threads.net" || host.endsWith(".threads.net") || host == "threads.com" || host.endsWith(".threads.com") ->
                parseThreads(url, segments)

            host == "reddit.com" || host.endsWith(".reddit.com") || host == "redd.it" ->
                parseReddit(url, segments, host)

            host == "linkedin.com" || host.endsWith(".linkedin.com") ->
                ParsedLink(url, SocialPlatform.LINKEDIN, LinkKind.POST, shortcode = segments.getOrNull(1))

            host == "snapchat.com" || host.endsWith(".snapchat.com") ->
                ParsedLink(
                    url, SocialPlatform.SNAPCHAT, LinkKind.POST,
                    username = segments.firstOrNull()?.takeIf { it.startsWith("@") }?.removePrefix("@")
                )

            else -> ParsedLink(url, SocialPlatform.GENERIC, LinkKind.UNKNOWN)
        }
    }

    private fun parseInstagram(url: String, segments: List<String>): ParsedLink {
        val first = segments.firstOrNull()?.lowercase().orEmpty()
        val second = segments.getOrNull(1)
        val third = segments.getOrNull(2)?.lowercase()
        return when {
            first == "p" -> ParsedLink(url, SocialPlatform.INSTAGRAM, LinkKind.POST, shortcode = second)
            first == "reel" || first == "reels" ->
                ParsedLink(url, SocialPlatform.INSTAGRAM, LinkKind.REEL, shortcode = second?.takeIf { it.isNotEmpty() && it != "audio" })
            first == "tv" -> ParsedLink(url, SocialPlatform.INSTAGRAM, LinkKind.VIDEO, shortcode = second)
            first == "stories" -> ParsedLink(
                url, SocialPlatform.INSTAGRAM, LinkKind.STORY,
                username = second, shortcode = segments.getOrNull(2)
            )
            first == "explore" -> {
                if (second == "locations" || second == "tags") {
                    ParsedLink(url, SocialPlatform.INSTAGRAM, LinkKind.POST, shortcode = segments.getOrNull(2))
                } else {
                    ParsedLink(url, SocialPlatform.INSTAGRAM, LinkKind.UNKNOWN, shortcode = second)
                }
            }
            first == "accounts" || first == "direct" || first == "developer" || first == "legal" ||
                first == "about" || first == "privacy" || first == "terms" ->
                ParsedLink(url, SocialPlatform.INSTAGRAM, LinkKind.UNKNOWN)
            first.isEmpty() -> ParsedLink(url, SocialPlatform.INSTAGRAM, LinkKind.PROFILE)
            else -> {
                val kind = when (third) {
                    "p" -> LinkKind.POST
                    "reel", "reels" -> LinkKind.REEL
                    "tv" -> LinkKind.VIDEO
                    "highlight", "stories" -> LinkKind.HIGHLIGHT
                    else -> LinkKind.PROFILE
                }
                val code = when (third) {
                    "p", "reel", "reels", "tv" -> segments.getOrNull(3)
                    else -> null
                }
                val username = first.removePrefix("@").takeIf { it.isNotEmpty() && it != "explore" }
                ParsedLink(url, SocialPlatform.INSTAGRAM, kind, username = username, shortcode = code)
            }
        }
    }

    private fun parseTikTok(url: String, segments: List<String>): ParsedLink {
        val first = segments.firstOrNull()?.lowercase().orEmpty()
        val second = segments.getOrNull(1)
        return when {
            first == "t" || first == "v" -> ParsedLink(url, SocialPlatform.TIKTOK, LinkKind.SHORT)
            first == "share" -> ParsedLink(url, SocialPlatform.TIKTOK, LinkKind.SHORT)
            first.startsWith("@") -> {
                val kind = when (second?.lowercase()) {
                    "video" -> LinkKind.VIDEO
                    "photo" -> LinkKind.POST
                    "live" -> LinkKind.STORY
                    else -> LinkKind.PROFILE
                }
                ParsedLink(url, SocialPlatform.TIKTOK, kind, username = first.removePrefix("@"), shortcode = segments.getOrNull(2))
            }
            first == "embed" -> ParsedLink(url, SocialPlatform.TIKTOK, LinkKind.VIDEO, shortcode = second)
            first == "discover" || first == "tag" -> ParsedLink(url, SocialPlatform.TIKTOK, LinkKind.VIDEO, shortcode = second)
            else -> ParsedLink(url, SocialPlatform.TIKTOK, LinkKind.UNKNOWN)
        }
    }

    private fun parseFacebook(url: String, segments: List<String>, host: String): ParsedLink {
        val first = segments.firstOrNull()?.lowercase().orEmpty()
        val second = segments.getOrNull(1)
        return when {
            host == "fb.watch" -> ParsedLink(url, SocialPlatform.FACEBOOK, LinkKind.VIDEO, shortcode = first)
            first == "reel" || first == "reels" ->
                ParsedLink(url, SocialPlatform.FACEBOOK, LinkKind.REEL, shortcode = second)
            first == "watch" || first == "video" ->
                ParsedLink(url, SocialPlatform.FACEBOOK, LinkKind.VIDEO, shortcode = second)
            first == "stories" -> ParsedLink(url, SocialPlatform.FACEBOOK, LinkKind.STORY, username = second, shortcode = segments.getOrNull(2))
            first == "story.php" || first == "permalink.php" -> ParsedLink(url, SocialPlatform.FACEBOOK, LinkKind.POST, shortcode = second)
            first == "share" -> ParsedLink(url, SocialPlatform.FACEBOOK, LinkKind.POST, shortcode = second)
            first == "photo" -> ParsedLink(url, SocialPlatform.FACEBOOK, LinkKind.POST, shortcode = second)
            first.isEmpty() -> ParsedLink(url, SocialPlatform.FACEBOOK, LinkKind.UNKNOWN)
            else -> ParsedLink(url, SocialPlatform.FACEBOOK, LinkKind.PROFILE, username = first)
        }
    }

    private fun parseTwitter(url: String, segments: List<String>): ParsedLink {
        val first = segments.firstOrNull()?.lowercase().orEmpty()
        val second = segments.getOrNull(1)?.lowercase().orEmpty()
        val third = segments.getOrNull(2)
        return when {
            first in setOf("i", "intent", "share") -> ParsedLink(url, SocialPlatform.TWITTER, LinkKind.POST, shortcode = third)
            second == "status" || second == "statuses" -> ParsedLink(url, SocialPlatform.TWITTER, LinkKind.POST, username = first, shortcode = third)
            first == "search" || first == "home" || first == "explore" -> ParsedLink(url, SocialPlatform.TWITTER, LinkKind.UNKNOWN)
            first.isEmpty() -> ParsedLink(url, SocialPlatform.TWITTER, LinkKind.UNKNOWN)
            else -> ParsedLink(url, SocialPlatform.TWITTER, LinkKind.PROFILE, username = first)
        }
    }

    private fun parseYouTube(url: String, segments: List<String>, host: String): ParsedLink {
        val first = segments.firstOrNull()?.lowercase().orEmpty()
        val second = segments.getOrNull(1)
        // Oynatma listesi: list= parametresi var ve tek video (v=) yok → profil listesi gibi gösterilir
        val queryParts = runCatching { URI(url).rawQuery }.getOrNull()?.split('&').orEmpty()
        val listId = queryParts.firstOrNull { it.startsWith("list=") }?.substringAfter("list=")
        val hasVideo = queryParts.any { it.startsWith("v=") }
        if (!listId.isNullOrBlank() && !hasVideo) {
            return ParsedLink(url, SocialPlatform.YOUTUBE, LinkKind.PROFILE, shortcode = listId)
        }
        return when {
            host == "youtu.be" -> ParsedLink(url, SocialPlatform.YOUTUBE, LinkKind.VIDEO, shortcode = first)
            first == "shorts" -> ParsedLink(url, SocialPlatform.YOUTUBE, LinkKind.SHORT, shortcode = second)
            first == "watch" -> ParsedLink(url, SocialPlatform.YOUTUBE, LinkKind.VIDEO)
            first == "live" -> ParsedLink(url, SocialPlatform.YOUTUBE, LinkKind.VIDEO, shortcode = second)
            first.startsWith("@") || first == "channel" || first == "c" || first == "user" ->
                ParsedLink(url, SocialPlatform.YOUTUBE, LinkKind.PROFILE, username = first.removePrefix("@"))
            else -> ParsedLink(url, SocialPlatform.YOUTUBE, LinkKind.VIDEO)
        }
    }

    private fun parsePinterest(url: String, segments: List<String>, host: String): ParsedLink {
        val first = segments.firstOrNull()?.lowercase().orEmpty()
        val second = segments.getOrNull(1)
        return when {
            host == "pin.it" -> ParsedLink(url, SocialPlatform.PINTEREST, LinkKind.PIN, shortcode = first)
            first == "pin" -> ParsedLink(url, SocialPlatform.PINTEREST, LinkKind.PIN, shortcode = second)
            first.isEmpty() -> ParsedLink(url, SocialPlatform.PINTEREST, LinkKind.UNKNOWN)
            else -> ParsedLink(url, SocialPlatform.PINTEREST, LinkKind.PROFILE, username = first)
        }
    }

    private fun parseThreads(url: String, segments: List<String>): ParsedLink {
        val first = segments.firstOrNull()?.takeIf { it.startsWith("@") }?.removePrefix("@")
        val kind = if (segments.getOrNull(1)?.lowercase() == "post") LinkKind.POST else LinkKind.PROFILE
        return ParsedLink(
            url, SocialPlatform.THREADS, kind,
            username = first,
            shortcode = if (kind == LinkKind.POST) segments.getOrNull(2) else null
        )
    }

    private fun parseReddit(url: String, segments: List<String>, host: String): ParsedLink {
        if (host == "redd.it") return ParsedLink(url, SocialPlatform.REDDIT, LinkKind.POST, shortcode = segments.firstOrNull())
        val second = segments.getOrNull(1)?.lowercase().orEmpty()
        val third = segments.getOrNull(2)
        return when (second) {
            "comments" -> ParsedLink(url, SocialPlatform.REDDIT, LinkKind.POST, shortcode = third)
            "r" -> ParsedLink(url, SocialPlatform.REDDIT, LinkKind.POST, username = null, shortcode = segments.getOrNull(1))
            "user", "u" -> ParsedLink(url, SocialPlatform.REDDIT, LinkKind.PROFILE, username = third)
            else -> ParsedLink(url, SocialPlatform.REDDIT, LinkKind.POST)
        }
    }

    /** Hızlı önizleme: URL'nin platformunu döner. */
    fun quickPlatformOf(url: String): SocialPlatform = parseLink(url).platform
}
