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
import okhttp3.HttpUrl.Companion.toHttpUrl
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
            val result = when (link.platform) {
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
            filterJunkItems(result)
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

    /** Tüm platformlarda logo/ikon/avatar gibi medya olmayan URL'leri ayıklar. */
    private fun filterJunkItems(result: MediaExtractionResult): MediaExtractionResult {
        if (result.items.isEmpty()) return result
        val filtered = result.items.filter { !isJunkMediaUrl(it.url) }
        return if (filtered.size == result.items.size) result else result.copy(items = filtered)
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
            if (isJunkMediaUrl(rawUrl)) return@forEachIndexed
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

    /** Son HTTP yanıt kodu (teşhis sınıflandırması için). */
    @Volatile
    private var lastHttpCode: Int? = null

    /** Instagram oturumu giriş sırasındaki UA'ya bağlı olabilir; aynı UA kullanılır. */
    private fun instagramUa(): String = Http.instagramUserAgent?.takeIf { it.isNotBlank() } ?: Http.DESKTOP_UA

    private fun fetchHtml(url: String, mobile: Boolean = false, platformId: String? = null): String? {
        val client = if (platformId != null && platformId.isNotEmpty()) Http.authedClient else Http.client
        val isIg = platformId == "instagram"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", if (isIg) instagramUa() else if (mobile) Http.MOBILE_UA else Http.DESKTOP_UA)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "tr-TR,tr;q=0.9,en-US;q=0.8,en;q=0.7")
            .apply {
                if (isIg) {
                    header("X-IG-App-ID", "936619743392459")
                    header("X-ASBD-ID", "129477")
                    header("X-IG-WWW-Claim", "0")
                    header("Sec-Fetch-Site", "same-origin")
                    header("Sec-Fetch-Mode", "navigate")
                    header("Sec-Fetch-Dest", "document")
                    header("Upgrade-Insecure-Requests", "1")
                    igCsrf().takeIf { it.isNotBlank() }?.let { header("X-CSRFToken", it) }
                }
            }
            .build()
        return try {
            client.newCall(request).execute().use { resp ->
                lastHttpCode = resp.code
                if (!resp.isSuccessful) SoftErrorLogger.warn("Scraper", "HTTP ${resp.code} $url")
                resp.body?.string()
            }
        } catch (e: Exception) {
            lastHttpCode = null
            SoftErrorLogger.warn("Scraper", "fetchHtml hata $url", e)
            null
        }
    }

    private fun failure(
        link: ParsedLink,
        platform: SocialPlatform = link.platform,
        platformId: String = platform.id,
        html: String? = null,
        sourceUrl: String = link.url
    ): MediaExtractionResult {
        val problem = ExtractionDiagnostics.classify(html, lastHttpCode, platformId)
        return MediaExtractionResult(
            sourceUrl = sourceUrl,
            platform = platform,
            kind = link.kind,
            items = emptyList(),
            username = link.username,
            requiresLogin = problem == ExtractionProblem.LOGIN_REQUIRED || problem == ExtractionProblem.PRIVATE_ACCOUNT,
            errorMessage = problem.userMessage,
            problemCode = problem.name
        )
    }

    private fun fetchText(url: String, platformId: String? = null): String? {
        val client = if (platformId != null) Http.authedClient else Http.client
        val ua = if (platformId == "reddit") Http.MOBILE_UA else Http.DESKTOP_UA
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", ua)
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
        fun resultOf(items: List<MediaItem>) = MediaExtractionResult(
            sourceUrl = link.url,
            platform = SocialPlatform.INSTAGRAM,
            kind = link.kind,
            items = items,
            username = link.username ?: items.firstOrNull()?.username,
            caption = items.firstOrNull()?.caption
        )

        val diag = StringBuilder()
        // Oturum varsa ve gönderi/kısa-kodlu içerikse: önce API (carousel'in TÜM slaytlarını döner),
        // sonra sayfa HTML'i. Sayfa HTML'i tek slaytlık (img_index) içerik döndürebildiği için
        // API öncelikli tutulur — aksi hâlde carousel'de yalnızca 1 medya gelir.
        val shortcode = link.shortcode
        val apiFirst = !shortcode.isNullOrBlank() && link.kind != LinkKind.PROFILE && hasInstagramSession()
        if (apiFirst) {
            val apiItems = resolveInstagramViaApi(link, quality, diag)
            if (apiItems.isNotEmpty()) {
                SoftErrorLogger.debug("Scraper", "IG çözümü: API → ${apiItems.size} medya")
                return resultOf(apiItems)
            }
        }

        val html = fetchHtml(link.url, mobile = false, platformId = "instagram")
        val htmlItems = html?.let { InstagramParser.parse(it, link, quality) }
            ?.filter { item -> !isJunkMediaUrl(item.url) }
            .orEmpty()
        if (htmlItems.isNotEmpty()) {
            SoftErrorLogger.debug("Scraper", "IG çözümü: HTML → ${htmlItems.size} medya (apiFirst=$apiFirst)")
            return resultOf(htmlItems)
        }

        if (!apiFirst) {
            val apiItems = resolveInstagramViaApi(link, quality, diag)
            if (apiItems.isNotEmpty()) return resultOf(apiItems)
        }

        if (html == null) return failure(link, platformId = "instagram")
        val base = failure(link, platformId = "instagram", html = html)
        val detail = diag.toString().trim()
        val baseMsg = base.errorMessage.orEmpty()
        return if (detail.isNotEmpty() && !baseMsg.contains("HTTP")) {
            base.copy(errorMessage = baseMsg + " [" + detail.take(120) + "]")
        } else base
    }

    private fun igCsrf(): String = runCatching {
        Http.authedClient.cookieJar.loadForRequest("https://www.instagram.com/".toHttpUrl())
            .firstOrNull { it.name == "csrftoken" }?.value.orEmpty()
    }.getOrDefault("")

    private fun igMid(): String = runCatching {
        Http.authedClient.cookieJar.loadForRequest("https://www.instagram.com/".toHttpUrl())
            .firstOrNull { it.name == "mid" }?.value.orEmpty()
    }.getOrDefault("")

    /**
     * Oturum çerezleriyle (sessionid) Instagram API'sinden medya çözer.
     * WebView'ın sayfa çizemediği cihazlarda da oturumlu indirme sağlar.
     * Denemeler [diag] içine yazılır (Teşhis raporu ve hata mesajı için).
     */
    private fun resolveInstagramViaApi(link: ParsedLink, quality: String, diag: StringBuilder): List<MediaItem> {
        if (!hasInstagramSession()) {
            SoftErrorLogger.debug("Scraper", "IG API: oturum çerezi (sessionid) yok, atlanıyor")
            diag.append("oturum çerezi yok; ")
            return emptyList()
        }
        val pk = link.shortcode?.let { mediaIdFromShortcode(it) }
        SoftErrorLogger.debug("Scraper", "IG API: shortcode=${link.shortcode} pk=$pk ua=${instagramUa().take(40)}")
        var lastCode = -1
        for (apiUrl in igApiUrls(link, pk).distinct()) {
            val (code, body) = fetchAuthedInstagram(apiUrl, link.shortcode)
            lastCode = code
            val clean = body?.trimStart() ?: ""
            val looksJson = clean.startsWith("{") || clean.startsWith("[")
            SoftErrorLogger.debug(
                "Scraper",
                "IG API yanıtı: HTTP $code len=${clean.length} json=$looksJson ${apiUrl.substringAfter("://").take(60)}"
            )
            diag.append("HTTP $code")
            if (code in 200..299 && looksJson && clean.length > 20) {
                val parsed = runCatching { InstagramParser.parseJson(clean, link, quality) }.getOrNull().orEmpty()
                if (parsed.isNotEmpty()) {
                    SoftErrorLogger.debug("Scraper", "IG API çözümü: ${parsed.size} medya")
                    diag.append(" → ${parsed.size} medya; ")
                    return parsed
                }
                diag.append("(json,medya yok) ")
            } else if (clean.isNotEmpty() && !looksJson) {
                SoftErrorLogger.debug("Scraper", "IG API HTML: ${clean.replace(Regex("\\s+"), " ").take(80)}")
                diag.append("(html) ")
            } else {
                diag.append(" ")
            }
        }
        SoftErrorLogger.warn("Scraper", "IG API: medya çözülemedi (son HTTP $lastCode)")
        return emptyList()
    }

    private fun igApiUrls(link: ParsedLink, pk: String?): List<String> {
        val full: MutableList<String> = mutableListOf()
        if (pk != null) {
            // Mobil API önce (web oturumu genelde burada çalışır), sonra web API
            full += "https://i.instagram.com/api/v1/media/$pk/info/"
            full += "https://www.instagram.com/api/v1/media/$pk/info/"
            full += "https://www.instagram.com/api/graphql"
        }
        val sc = link.shortcode
        if (!sc.isNullOrBlank()) {
            full += "https://www.instagram.com/p/$sc/?__a=1&__d=dis"
            full += "https://www.instagram.com/p/$sc/?__a=1&__d=dis&__hl=tr"
        }
        full += link.url
        return full
    }

    private fun hasInstagramSession(): Boolean = runCatching {
        val client = Http.authedClient
        val url = "https://www.instagram.com/".toHttpUrl()
        client.cookieJar.loadForRequest(url).any { it.name == "sessionid" && it.value.isNotBlank() }
    }.getOrDefault(false)

    /** Kavanozdaki Instagram çerezlerini `ad=değer` başlığına çevirir. */
    private fun instagramCookieHeader(url: String): String = runCatching {
        val httpUrl = url.toHttpUrl()
        Http.authedClient.cookieJar.loadForRequest(httpUrl)
            .joinToString("; ") { it.name + "=" + it.value }
    }.getOrDefault("")

    /** Oturumlu Instagram isteği: giriş UA'sı + tüm kimlik doğrulama başlıkları + açık Cookie. */
    private fun fetchAuthedInstagram(url: String, shortcodeHint: String? = null): Pair<Int, String?> = runCatching {
        val isGraphQl = url.contains("/api/graphql")
        val shortcode = shortcodeHint ?: Regex("/p/([^/?]+)").find(url)?.groupValues?.getOrNull(1)
        val referer = if (shortcode != null) "https://www.instagram.com/p/$shortcode/" else "https://www.instagram.com/"
        val cookieHeader = instagramCookieHeader(url)
        val csrf = igCsrf()
        val mid = igMid()
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", instagramUa())
            .header("Accept", "*/*")
            .header("Accept-Language", "tr-TR,tr;q=0.9,en;q=0.8")
            .header("X-IG-App-ID", "936619743392459")
            .header("X-ASBD-ID", "129477")
            .header("X-IG-WWW-Claim", "0")
            .header("X-Instagram-AJAX", "1")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", referer)
            .header("Origin", "https://www.instagram.com")
            .header("Sec-Fetch-Site", "same-origin")
            .header("Sec-Fetch-Mode", "cors")
            .header("Sec-Fetch-Dest", "empty")
            .apply {
                if (cookieHeader.isNotBlank()) header("Cookie", cookieHeader)
                if (csrf.isNotBlank()) header("X-CSRFToken", csrf)
                if (mid.isNotBlank()) header("X-Mid", mid)
                if (isGraphQl) {
                    val sc = shortcode ?: ""
                    val vars = "{\"shortcode\":\"$sc\",\"fetch_tagged_user_count\":null,\"hoisted_comment_id\":null,\"hoisted_reply_id\":null}"
                    val form = okhttp3.FormBody.Builder()
                        .add("doc_id", "8845758582119845")
                        .add("variables", vars)
                        .build()
                    header("Content-Type", "application/x-www-form-urlencoded")
                    post(form)
                }
            }
        Http.authedClient.newCall(builder.build()).execute().use { resp ->
            lastHttpCode = resp.code
            val text = runCatching { resp.body?.string() }.getOrNull()
            resp.code to text
        }
    }.getOrElse { e ->
        SoftErrorLogger.warn("Scraper", "IG API istek hatası", e)
        (-1) to null
    }

    // ---------------------------------------------------------------------
    // TikTok
    // ---------------------------------------------------------------------

    private fun resolveTikTok(link: ParsedLink, quality: String): MediaExtractionResult {
        val finalUrl = if (link.kind == LinkKind.SHORT) resolveFinalUrl(link.url, "tiktok") else link.url
        val parsed = LinkUtils.parseLink(finalUrl).takeIf { it.platform == SocialPlatform.TIKTOK } ?: link
        val html = fetchHtml(finalUrl, mobile = true, platformId = "tiktok")
            ?: return failure(parsed, platform = SocialPlatform.TIKTOK, platformId = "tiktok", sourceUrl = finalUrl)
        val items = TikTokParser.parse(html, parsed, quality)
        if (items.isEmpty()) {
            val lower = html.lowercase()
            val structureChanged = !lower.contains("__default_scope__") && !lower.contains("itemstruct") &&
                !lower.contains("itemlist") && !lower.contains("iteminfolist")
            val base = failure(parsed, platform = SocialPlatform.TIKTOK, platformId = "tiktok", html = html, sourceUrl = finalUrl)
            if (structureChanged) {
                SoftErrorLogger.warn("Scraper", "TikTok: sayfa yapısı değişmiş olabilir (beklenen JSON işaretleri yok)")
                return base.copy(
                    errorMessage = (base.errorMessage ?: "Medya bulunamadı") + " [tiktok: sayfa yapısı değişmiş olabilir]"
                )
            }
            return base
        }
        return MediaExtractionResult(
            sourceUrl = finalUrl,
            platform = SocialPlatform.TIKTOK,
            kind = parsed.kind,
            items = items,
            username = parsed.username ?: items.firstOrNull()?.username,
            caption = items.firstOrNull()?.caption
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
            ?: return failure(link, platform = SocialPlatform.FACEBOOK, platformId = "facebook")
        val items = FacebookParser.parse(html, link.copy(url = mobileUrl), quality)
        if (items.isEmpty()) return failure(link, platform = SocialPlatform.FACEBOOK, platformId = "facebook", html = html)
        return MediaExtractionResult(
            sourceUrl = link.url,
            platform = SocialPlatform.FACEBOOK,
            kind = link.kind,
            items = items,
            username = link.username,
            caption = items.firstOrNull()?.caption
        )
    }

    // ---------------------------------------------------------------------
    // X (Twitter)
    // ---------------------------------------------------------------------

    private fun resolveTwitter(link: ParsedLink, quality: String): MediaExtractionResult {
        val html = fetchHtml(link.url, platformId = "twitter")
            ?: return failure(link, platform = SocialPlatform.TWITTER, platformId = "twitter")
        val items = TwitterParser.parse(html, link, quality)
        if (items.isEmpty()) return failure(link, platform = SocialPlatform.TWITTER, platformId = "twitter", html = html)
        return MediaExtractionResult(
            sourceUrl = link.url,
            platform = SocialPlatform.TWITTER,
            kind = link.kind,
            items = items,
            username = link.username,
            caption = items.firstOrNull()?.caption
        )
    }

    // ---------------------------------------------------------------------
    // YouTube
    // ---------------------------------------------------------------------

    private fun resolveYouTube(link: ParsedLink, quality: String): MediaExtractionResult {
        // Oynatma listesi (playlist?list=...) veya kanal/profil (@handle, /channel/...) → video listesi
        if (link.kind == LinkKind.PROFILE && link.url.contains("list=")) {
            return resolveYouTubePlaylist(link)
        }
        if (link.kind == LinkKind.PROFILE) {
            return resolveYouTubeChannel(link)
        }
        val videoId = link.shortcode ?: run {
            val uri = runCatching { java.net.URI(link.url) }.getOrNull()
            uri?.query?.split('&')?.firstOrNull { it.startsWith("v=") }?.substringAfter("v=")
        }
        if (videoId.isNullOrBlank()) {
            return MediaExtractionResult(
                link.url, SocialPlatform.YOUTUBE, link.kind, emptyList(), link.username,
                errorMessage = "Video kimliği bulunamadı", problemCode = ExtractionProblem.NOT_FOUND.name
            )
        }
        val html = fetchHtml("https://www.youtube.com/watch?v=$videoId", mobile = true, platformId = "youtube")
            ?: return failure(link, platform = SocialPlatform.YOUTUBE, platformId = "youtube")
        val items = YouTubeParser.parse(html, link, videoId, quality)
        if (items.isEmpty()) return failure(link, platform = SocialPlatform.YOUTUBE, platformId = "youtube", html = html)
        return MediaExtractionResult(
            sourceUrl = link.url,
            platform = SocialPlatform.YOUTUBE,
            kind = link.kind,
            items = items,
            username = link.username,
            caption = items.firstOrNull()?.caption
        )
    }

    /** YouTube oynatma listesini (playlist) video bağlantıları listesine çevirir. */
    private fun resolveYouTubePlaylist(link: ParsedLink): MediaExtractionResult {
        val html = fetchHtml(link.url, mobile = false, platformId = "youtube")
            ?: return failure(link, platform = SocialPlatform.YOUTUBE, platformId = "youtube")
        val ids = Regex("\"videoId\"\\s*:\\s*\"([A-Za-z0-9_-]{11})\"")
            .findAll(html).map { it.groupValues[1] }.distinct().take(100).toList()
        val items = ids.map { id ->
            MediaItem(
                id = "youtube_pl_$id",
                platform = SocialPlatform.YOUTUBE,
                type = MediaType.VIDEO,
                url = "https://www.youtube.com/watch?v=$id",
                thumbnailUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
                caption = null,
                username = link.username,
                shortcode = id,
                permalink = "https://www.youtube.com/watch?v=$id"
            )
        }
        if (items.isEmpty()) return failure(link, platform = SocialPlatform.YOUTUBE, platformId = "youtube", html = html)
        return MediaExtractionResult(
            sourceUrl = link.url,
            platform = SocialPlatform.YOUTUBE,
            kind = LinkKind.PROFILE,
            items = items,
            username = link.username,
            caption = null
        )
    }

    /** YouTube kanal/@handle sayfasını video bağlantıları listesine çevirir. */
    private fun resolveYouTubeChannel(link: ParsedLink): MediaExtractionResult {
        val html = fetchHtml(link.url, mobile = false, platformId = "youtube")
            ?: return failure(link, platform = SocialPlatform.YOUTUBE, platformId = "youtube")
        val ids = Regex("\"videoId\"\\s*:\\s*\"([A-Za-z0-9_-]{11})\"")
            .findAll(html).map { it.groupValues[1] }.distinct().take(100).toList()
        val items = ids.map { id ->
            MediaItem(
                id = "youtube_ch_$id",
                platform = SocialPlatform.YOUTUBE,
                type = MediaType.VIDEO,
                url = "https://www.youtube.com/watch?v=$id",
                thumbnailUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
                caption = null,
                username = link.username,
                shortcode = id,
                permalink = "https://www.youtube.com/watch?v=$id"
            )
        }
        if (items.isEmpty()) {
            return MediaExtractionResult(
                sourceUrl = link.url,
                platform = SocialPlatform.YOUTUBE,
                kind = LinkKind.PROFILE,
                items = emptyList(),
                username = link.username,
                errorMessage = "Kanalda video bulunamadı",
                problemCode = ExtractionProblem.NOT_FOUND.name
            )
        }
        return MediaExtractionResult(
            sourceUrl = link.url,
            platform = SocialPlatform.YOUTUBE,
            kind = LinkKind.PROFILE,
            items = items,
            username = link.username,
            caption = null
        )
    }

    // ---------------------------------------------------------------------
    // Pinterest
    // ---------------------------------------------------------------------

    private fun resolvePinterest(link: ParsedLink, quality: String): MediaExtractionResult {
        val finalUrl = if (link.kind == LinkKind.PIN && link.url.contains("pin.it")) resolveFinalUrl(link.url, "pinterest") else link.url
        val parsed = LinkUtils.parseLink(finalUrl).takeIf { it.platform == SocialPlatform.PINTEREST } ?: link
        val html = fetchHtml(finalUrl, mobile = false, platformId = "pinterest")
            ?: return failure(parsed, platform = SocialPlatform.PINTEREST, platformId = "pinterest", sourceUrl = finalUrl)
        val items = PinterestParser.parse(html, parsed, quality)
        if (items.isEmpty()) return failure(parsed, platform = SocialPlatform.PINTEREST, platformId = "pinterest", html = html, sourceUrl = finalUrl)
        return MediaExtractionResult(
            sourceUrl = finalUrl,
            platform = SocialPlatform.PINTEREST,
            kind = parsed.kind,
            items = items,
            username = parsed.username,
            caption = items.firstOrNull()?.caption
        )
    }

    // ---------------------------------------------------------------------
    // Threads / Reddit / LinkedIn / Snapchat (genel JSON odaklı)
    // ---------------------------------------------------------------------

    private fun resolveThreads(link: ParsedLink, quality: String): MediaExtractionResult {
        val html = fetchHtml(link.url, platformId = "threads")
            ?: return failure(link, platform = SocialPlatform.THREADS, platformId = "threads")
        // Threads, Instagram benzeri gömülü JSON (image_versions2 / video_versions / carousel_media) kullanır
        val jsonItems = runCatching { InstagramParser.parse(html, link, quality) }.getOrNull().orEmpty()
            .filter { !isJunkMediaUrl(it.url) }
            .map { it.copy(platform = SocialPlatform.THREADS) }
        val items = if (jsonItems.isNotEmpty()) jsonItems else GenericMetaParser.parse(html, link, quality, SocialPlatform.THREADS)
        if (items.isEmpty()) return failure(link, platform = SocialPlatform.THREADS, platformId = "threads", html = html)
        return MediaExtractionResult(link.url, SocialPlatform.THREADS, link.kind, items, link.username, items.firstOrNull()?.caption)
    }

    private fun resolveReddit(link: ParsedLink, quality: String): MediaExtractionResult {
        val jsonUrl = link.url.trimEnd('/') + ".json"
        val text = fetchText(jsonUrl, "reddit")
        val html = text ?: fetchHtml(link.url, platformId = "reddit")
        if (html == null) return failure(link, platform = SocialPlatform.REDDIT, platformId = "reddit")
        val items = RedditParser.parse(html, link, quality)
        if (items.isEmpty()) return failure(link, platform = SocialPlatform.REDDIT, platformId = "reddit", html = html)
        return MediaExtractionResult(link.url, SocialPlatform.REDDIT, link.kind, items, link.username, items.firstOrNull()?.caption)
    }

    private fun resolveLinkedIn(link: ParsedLink, quality: String): MediaExtractionResult {
        val html = fetchHtml(link.url, platformId = "linkedin")
            ?: return failure(link, platform = SocialPlatform.LINKEDIN, platformId = "linkedin")
        val items = GenericMetaParser.parse(html, link, quality, SocialPlatform.LINKEDIN)
        if (items.isEmpty()) return failure(link, platform = SocialPlatform.LINKEDIN, platformId = "linkedin", html = html)
        return MediaExtractionResult(link.url, SocialPlatform.LINKEDIN, link.kind, items, link.username, items.firstOrNull()?.caption)
    }

    private fun resolveSnapchat(link: ParsedLink, quality: String): MediaExtractionResult {
        val html = fetchHtml(link.url, platformId = "snapchat")
            ?: return failure(link, platform = SocialPlatform.SNAPCHAT, platformId = "snapchat")
        val items = GenericMetaParser.parse(html, link, quality, SocialPlatform.SNAPCHAT)
        if (items.isEmpty()) {
            // Snapchat içerikleri pratikte yalnız platform API'si + oturumla erişilebilir;
            // og: meta çoğu gönderide medya içermez. Kullanıcıya net neden bildir.
            val base = failure(link, platform = SocialPlatform.SNAPCHAT, platformId = "snapchat", html = html)
            return base.copy(
                requiresLogin = true,
                problemCode = ExtractionProblem.LOGIN_REQUIRED.name,
                errorMessage = "Snapchat içerikleri yalnızca oturumla ve platform API'si üzerinden erişilebilir",
                username = link.username
            )
        }
        return MediaExtractionResult(link.url, SocialPlatform.SNAPCHAT, link.kind, items, link.username, items.firstOrNull()?.caption)
    }

    private fun resolveGeneric(link: ParsedLink, quality: String): MediaExtractionResult {
        val html = fetchHtml(link.url)
            ?: return failure(link, platform = SocialPlatform.GENERIC, platformId = "generic")
        val items = GenericMetaParser.parse(html, link, quality, SocialPlatform.GENERIC)
        if (items.isEmpty()) return failure(link, platform = SocialPlatform.GENERIC, platformId = "generic", html = html)
        return MediaExtractionResult(link.url, SocialPlatform.GENERIC, link.kind, items, null, items.firstOrNull()?.caption)
    }


    // ---------------------------------------------------------------------
    // Kalite + tür yardımcıları
    // ---------------------------------------------------------------------

    /**
     * Seçilen global kalite tercihini (medium/low) medya varyantlarına uygular.
     * Ayrıştırıcılar tüm varyantları `item.variants` içinde döndürür; "best" dışındaki
     * tercih seçilince en yakın varyant (boyut/çözünürlük sıralı) ana URL olarak seçilir.
     */
    fun applyQualitySelection(result: MediaExtractionResult, quality: String): MediaExtractionResult {
        if (quality == "best" || result.items.isEmpty() || result.items.none { it.variants.isNotEmpty() }) return result
        return result.copy(items = result.items.map { applyQualityToItem(it, quality) })
    }

    fun applyQualityToItem(item: MediaItem, quality: String): MediaItem {
        if (quality == "best" || item.variants.isEmpty()) return item
        val sameType = item.variants.filter { it.type == item.type }
        val pool = sameType.ifEmpty { item.variants }
        val sorted = pool.sortedBy { variantRank(it) }
        val chosen = when (quality) {
            "low" -> sorted.first()
            "medium" -> sorted[sorted.size / 2]
            else -> return item
        }
        return item.copy(
            url = applyQuality(chosen.url, quality),
            type = chosen.type,
            width = chosen.width ?: item.width,
            height = chosen.height ?: item.height
        )
    }

    private fun variantRank(v: MediaVariant): Long {
        val w = (v.width ?: 0).toLong()
        val h = (v.height ?: 0).toLong()
        if (w > 0 || h > 0) return w * 10000 + h
        // Boyut yoksa kalite etiketindeki sayı (ör. "720p", "1080px") kullanılır
        return Regex("\\d+").find(v.quality)?.value?.toLongOrNull() ?: 0L
    }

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

    /**
     * Aynı medyayı tekilleştirir.
     * Instagram/TikTok CDN URL'lerinde benzersizlik `?` öncesindeki dosya adında (ve imza parametresinde) saklıdır;
     * bu yüzden yalnızca path'i değil, tam URL'yi (sorgu ile) anahtar olarak kullanırız.
     * Aksi hâlde bir gönderinin 10 farklı fotoğrafı aynı "scontent-.../..." path'iyle çakışıp tek medyaya düşebilir.
     */
    fun dedupeItems(items: List<MediaItem>): List<MediaItem> {
        val seen = HashSet<String>()
        val out = mutableListOf<MediaItem>()
        items.forEach { item ->
            val key = item.url.trim().trimEnd('/')
            if (seen.add(key)) {
                out.add(item)
            } else {
                // Aynı URL: var olanı koru, eksik varyantları birleştir
                val idx = out.indexOfFirst { it.url.trim().trimEnd('/') == key }
                if (idx >= 0) {
                    val old = out[idx]
                    val merged = old.copy(variants = (old.variants + item.variants).distinctBy { it.url })
                    out[idx] = merged
                }
            }
        }
        return out
    }

    /** Aynı dosya adını (path'in son parçası) taşıyan varlıkları tekilleştirmek için yardımcı anahtar. */
    private fun dedupeKey(url: String): String {
        return url.trim()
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
     * Profil sayfasındaki "daha fazla yükle" imlecini (cursor / max_id) sayfa kaynağından çıkarır.
     * WebView sonsuz kaydırma yedek yol olarak kalır; bu imleç API tabanlı sayfalama için kullanılır.
     */
    fun nextCursor(url: String): String? {
        val platform = LinkUtils.parseLink(url).platform
        val html = fetchHtml(url, platformId = platform.id.takeIf { !platform.isGeneric }) ?: return null
        return extractNextCursor(html)
    }

    companion object {
        private val decodeRegex = Regex("""%([0-9A-Fa-f]{2})""")

        /**
         * Sayfa kaynağındaki sonraki sayfa imlecini bulur (`end_cursor`, `next_max_id`, `max_id`).
         * JSON kaçışları çözülür; yoksa null döner.
         */
        fun extractNextCursor(html: String?): String? {
            if (html.isNullOrBlank()) return null
            val patterns = listOf(
                Regex("\"end_cursor\"\\s*:\\s*\"([^\"]+)\""),
                Regex("\"next_max_id\"\\s*:\\s*\"([^\"]+)\""),
                Regex("\"max_id\"\\s*:\\s*\"([^\"]+)\"")
            )
            for (rx in patterns) {
                val m = rx.find(html) ?: continue
                val cursor = unescapeJsonString(m.groupValues[1]).trim()
                if (cursor.isNotEmpty() && cursor != "null") return cursor
            }
            return null
        }

        /**
         * Instagram shortcode'u (ör. "Dg74rqNj37P") medya kimliğine (pk) çevirir.
         * Base64 alfabesiyle kodlanmış 64 tabanlı sayıdır; API uç noktaları bu kimliği ister.
         */
        fun mediaIdFromShortcode(shortcode: String): String? {
            val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
            if (shortcode.isEmpty()) return null
            var id = java.math.BigInteger.ZERO
            val base = java.math.BigInteger.valueOf(64)
            for (ch in shortcode) {
                val idx = alphabet.indexOf(ch)
                if (idx < 0) return null
                id = id.multiply(base).add(java.math.BigInteger.valueOf(idx.toLong()))
            }
            return id.toString()
        }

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
