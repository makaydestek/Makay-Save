package com.makay.save.parser

import com.google.gson.JsonObject
import com.makay.save.data.model.LinkKind
import com.makay.save.data.model.MediaItem
import com.makay.save.data.model.MediaType
import com.makay.save.data.model.MediaVariant
import com.makay.save.data.model.ParsedLink
import com.makay.save.data.model.SocialPlatform
import org.jsoup.Jsoup

/**
 * Platforma özel ayrıştırıcılar.
 * Her ayrıştırıcı hem gömülü JSON (script) hem de meta etiketleri / DOM üzerinden medya çeker.
 */

/**
 * Instagram'ın giriş gerektiren kabuk sayfalarında dönen statik logo / ikon / profil avatarı gibi
 * medya olmayan URL'leri ayıklar. Bunlar "12 medya" gibi görünüp indirilince Instagram logosu çıkar.
 *
 * Önemli: Instagram uygulama asset'lerini (logo, ikon, splash) `scontent.cdninstagram.com` üzerinde
 * `t39.` ile başlayan yol segmentinden de servis eder; host başına bakmak yetmez, yol deseni de
 * elenmelidir.
 */
internal val avatarAssetPathRegex = Regex("""/t\d+\.\d+(?:\.\d+)?-19/""")

internal fun isJunkMediaUrl(url: String): Boolean {
    val u = url.lowercase()
    // Instagram uygulama asset'leri (logo, ikon, splash) scontent.cdninstagram.com/v/t39.*/ yolundan
    // servis edilir. DİKKAT: Facebook fotoğrafları da t39.* kullanır ama fbcdn.net host'undadır;
    // bu yüzden t39 kuralı yalnızca Instagram CDN'lerine uygulanır.
    val isInstagramCdn = u.contains("cdninstagram.com") || u.contains("cdninstagram")
    return u.contains("rsrc.php") ||
        u.contains("static.cdninstagram.com") ||
        u.contains("/static/") ||
        u.contains(".ico") ||
        u.contains(".css") ||
        u.contains(".svg") ||       // vektör ikon/logo — gönderi medyası değildir
        u.contains("apple-touch-icon") ||
        u.contains("favicon") ||
        u.contains("splash-screen") ||
        u.contains("2885-19") ||     // Instagram profil fotoğrafı asset yolu (eski sabit desen)
        avatarAssetPathRegex.containsMatchIn(u) ||  // t51.*-19, t39.*-19 ... tüm avatar yolları
        (isInstagramCdn && u.contains("t39.")) ||   // scontent üzerinden servis edilen IG uygulama asset'leri (logo vb.)
        u.contains("s150x150") || u.contains("150x150") ||
        u.contains("s320x320") || u.contains("320x320") ||
        u.contains("s50x50") || u.contains("50x50") ||
        u.contains("64x64") || u.contains("110x110") || u.contains("240x240") ||
        u.contains("/emoji/") || u.contains("sprite") ||
        u.contains("placeholder") || u.contains("interstitial") ||
        u.contains("blank.gif") ||
        // CDN dosya adlarında geçen asset kelimeleri (ör. ".../logo_n.png", "..._icon.webp")
        u.contains("logo_") || u.contains("_logo") ||
        u.contains("icon_") || u.contains("_icon") ||
        u.contains("avatar_") || u.contains("_avatar") ||
        u.contains("splash") || u.contains("emoji") ||
        u.contains("/logo") || u.contains("logo.")
}

internal object InstagramParser {

    fun parse(html: String, link: ParsedLink, quality: String): List<MediaItem> {
        val items = mutableListOf<MediaItem>()
        val jsonObjects = JsonWalker.allJsonObjects(html)

        // TÜM JSON nesnelerini tara: gönderi verisi (shortcode_media / karusel / sidecar) sayfadaki
        // herhangi bir script bloğunda olabilir. Yalnızca ilk nesneyi almak carousel'de diğer
        // slaytların kaçmasına yol açıyordu.
        var rootUser: String? = null
        jsonObjects.forEach { obj ->
            if (rootUser == null) {
                rootUser = JsonWalker.firstString(
                    JsonWalker.findFirstObject(obj) { it.has("owner") && it.get("owner")?.isJsonObject == true }
                        ?.get("owner")?.takeIf { it.isJsonObject }?.asJsonObject,
                    listOf("username")
                ) ?: JsonWalker.firstString(
                    JsonWalker.findFirstObject(obj) { it.has("user") && it.get("user")?.isJsonObject == true }
                        ?.get("user")?.takeIf { it.isJsonObject }?.asJsonObject,
                    listOf("username")
                )
            }
            extractFromJson(obj, link, quality, items)
        }
        val withUser = if (rootUser != null) items.map { it.copy(username = it.username ?: rootUser) } else items
        items.clear(); items.addAll(withUser)
        extractFromMeta(html, link, quality, items)
        extractFromInlineRegex(html, link, quality, items)

        return ParserHelpers.dedupeItems(items)
    }

    private fun extractCaption(root: JsonObject): String? {
        val edges = JsonWalker.findFirstObject(root) { o ->
            val e = o.get("edges")
            e != null && e.isJsonArray && e.asJsonArray.any { edge ->
                edge.isJsonObject && edge.asJsonObject.get("node")?.isJsonObject == true &&
                    edge.asJsonObject.getAsJsonObject("node").has("text")
            }
        }
        val edgeText = edges?.get("edges")?.asJsonArray?.firstOrNull()?.asJsonObject
            ?.get("node")?.asJsonObject?.get("text")?.takeIf { it.isJsonPrimitive }?.asString
        if (!edgeText.isNullOrBlank()) return edgeText
        return JsonWalker.findFirstObject(root) { o ->
            val c = o.get("caption")
            c != null && c.isJsonObject && c.asJsonObject.get("text")?.isJsonPrimitive == true
        }?.get("caption")?.asJsonObject?.get("text")?.asString
    }

    private fun extractFromJson(root: JsonObject, link: ParsedLink, quality: String, out: MutableList<MediaItem>) {
        // 1) Eski GraphQL/web biçimi: edge_sidecar_to_children.edges[].node (tüm carousel slaytları)
        val sidecarParents = JsonWalker.findAllObjects(root, limit = 20) { it.has("edge_sidecar_to_children") }
        sidecarParents.forEach { parent ->
            val children = JsonWalker.firstObject(parent, listOf("edge_sidecar_to_children"))
            JsonWalker.arrayOf(children, "edges")?.forEachIndexed { idx, edge ->
                val node = edge.takeIf { it.isJsonObject }?.asJsonObject
                    ?.get("node")?.takeIf { it.isJsonObject }?.asJsonObject
                if (node != null) extractMediaNode(node, link, quality, out, isChild = idx > 0)
            }
        }
        // 2) API / polaris biçimi: carousel_media[] veya tek medya (image_versions2 / video_versions)
        val mediaObjs = JsonWalker.findAllObjects(root) { o ->
            o.has("video_url") || o.has("video_versions") || o.has("playable_url") ||
                o.has("carousel_media") || o.has("image_versions2")
        }
        mediaObjs.forEach { o ->
            if (o.has("carousel_media") && o.get("carousel_media").isJsonArray) {
                val arr = o.getAsJsonArray("carousel_media")
                arr.forEach { child ->
                    if (child.isJsonObject) extractMediaNode(child.asJsonObject, link, quality, out, isChild = true)
                }
            } else {
                // Sidecar çocukları (display_url) zaten eklendiyse aynı node'u tekrar ekleme
                if (o.has("display_url") && o.has("edge_sidecar_to_children")) return@forEach
                extractMediaNode(o, link, quality, out, isChild = false)
            }
        }
    }

    private fun extractMediaNode(node: JsonObject, link: ParsedLink, quality: String, out: MutableList<MediaItem>, isChild: Boolean) {
        val videoArr = node.get("video_versions")?.takeIf { it.isJsonArray }?.asJsonArray
        val playable = JsonWalker.firstString(node, listOf("video_url", "playable_url", "playable_url_quality_hd"))
        val username = JsonWalker.firstString(node, listOf("username", "owner_username"))
            ?: JsonWalker.firstString(node.get("owner")?.takeIf { it.isJsonObject }?.asJsonObject, listOf("username"))
            ?: link.username
        val shortcode = JsonWalker.firstString(node, listOf("code", "shortcode")) ?: link.shortcode
        val caption = extractCaption(node)
        val thumb = JsonWalker.firstString(node, listOf("display_url", "thumbnail_url"))
            ?: firstCandidateUrl(node)

        if ((videoArr != null && videoArr.size() > 0) || playable != null) {
            val variants = mutableListOf<MediaVariant>()
            var bestUrl = playable
            var bestWidth = 0
            videoArr?.forEach { v ->
                if (v.isJsonObject) {
                    val u = JsonWalker.firstString(v, listOf("url"))
                    val w = JsonWalker.firstInt(v, listOf("width")) ?: 0
                    val h = JsonWalker.firstInt(v, listOf("height"))
                    if (u != null) {
                        variants.add(MediaVariant(url = u, width = w, height = h, type = MediaType.VIDEO, quality = "${w}p"))
                        if (w >= bestWidth) { bestWidth = w; bestUrl = u }
                    }
                }
            }
            if (bestUrl != null && !isJunkMediaUrl(bestUrl)) {
                out.add(
                    MediaItem(
                        id = "${SocialPlatform.INSTAGRAM.id}_${bestUrl.hashCode()}",
                        platform = SocialPlatform.INSTAGRAM,
                        type = MediaType.VIDEO,
                        url = ParserHelpers.applyQuality(bestUrl, quality),
                        thumbnailUrl = thumb,
                        caption = caption,
                        username = username,
                        shortcode = shortcode,
                        permalink = link.url,
                        width = bestWidth.takeIf { it > 0 },
                        variants = variants,
                        isCarouselChild = isChild
                    )
                )
            }
        } else {
            val candidates = mutableListOf<MediaVariant>()
            var bestUrl: String? = null
            var bestWidth = 0
            val candidatesArr = JsonWalker.arrayOf(JsonWalker.firstObject(node, listOf("image_versions2", "image_candidates")), "candidates")
                ?: node.get("image_versions2")?.takeIf { it.isJsonObject }?.asJsonObject?.get("candidates")?.takeIf { it.isJsonArray }?.asJsonArray
            candidatesArr?.forEach { c ->
                if (c.isJsonObject) {
                    val u = JsonWalker.firstString(c, listOf("url"))
                    val w = JsonWalker.firstInt(c, listOf("width")) ?: 0
                    val h = JsonWalker.firstInt(c, listOf("height"))
                    if (u != null && !isJunkMediaUrl(u) && (w == 0 || w >= 300)) {
                        candidates.add(MediaVariant(url = u, width = w, height = h, type = MediaType.PHOTO, quality = "${w}px"))
                        if (w >= bestWidth) { bestWidth = w; bestUrl = u }
                    }
                }
            }
            val displayUrl = JsonWalker.firstString(node, listOf("display_url"))?.takeIf { !isJunkMediaUrl(it) }
            if (displayUrl != null && bestUrl == null) bestUrl = displayUrl
            // Profil avatarı / logo (küçük veya 2885-19 asset yolu) medya olarak alınmaz
            val photoIsUsable = bestUrl != null && !isJunkMediaUrl(bestUrl) && (bestWidth == 0 || bestWidth >= 300)
            if (photoIsUsable) {
                out.add(
                    MediaItem(
                        id = "${SocialPlatform.INSTAGRAM.id}_${bestUrl!!.hashCode()}",
                        platform = SocialPlatform.INSTAGRAM,
                        type = MediaType.PHOTO,
                        url = ParserHelpers.applyQuality(bestUrl, quality),
                        thumbnailUrl = displayUrl ?: thumb,
                        caption = caption,
                        username = username,
                        shortcode = shortcode,
                        permalink = link.url,
                        width = bestWidth.takeIf { it > 0 },
                        variants = candidates,
                        isCarouselChild = isChild
                    )
                )
            }
        }
    }

    private fun firstCandidateUrl(node: JsonObject): String? {
        val iv = node.get("image_versions2")?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        val arr = JsonWalker.arrayOf(iv, "candidates") ?: return null
        return JsonWalker.listOf(arr).firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject?.get("url")?.takeIf { it.isJsonPrimitive }?.asString
    }

    /**
     * API / raw JSON yanıtından medya çıkarır (WebView'sız oturumlu çözümleme).
     * Instagram `/api/v1/media/{id}/info/` yanıtı (`items[0]` içinde image_versions2/video_versions)
     * veya sayfa içi JSON için kullanılır.
     */
    fun parseJson(json: String, link: ParsedLink, quality: String): List<MediaItem> {
        val root = JsonWalker.parse(json) ?: return emptyList()
        if (!root.isJsonObject) return emptyList()
        val obj = root.asJsonObject
        val items = mutableListOf<MediaItem>()
        val ownerUser = JsonWalker.firstString(
            JsonWalker.findFirstObject(obj) { it.has("owner") && it.get("owner")?.isJsonObject == true }
                ?.takeIf { it.isJsonObject }?.asJsonObject?.get("owner")?.takeIf { it.isJsonObject }?.asJsonObject,
            listOf("username")
        ) ?: JsonWalker.firstString(
            JsonWalker.findFirstObject(obj) { it.has("user") && it.get("user")?.isJsonObject == true }
                ?.takeIf { it.isJsonObject }?.asJsonObject?.get("user")?.takeIf { it.isJsonObject }?.asJsonObject,
            listOf("username")
        )
        val jsonLink = link.copy(username = ownerUser ?: link.username)
        // Eski GraphQL/web formatı: carousel çocukları edge_sidecar_to_children.edges[].node içinde
        // (carousel_media yoksa bu formdan tüm slaytlar toplanır).
        val sidecar = JsonWalker.findFirstObject(obj) { it.has("edge_sidecar_to_children") }
        if (sidecar != null) {
            val children = JsonWalker.firstObject(sidecar, listOf("edge_sidecar_to_children"))
            val edges = JsonWalker.arrayOf(children, "edges")
            edges?.forEachIndexed { idx, edge ->
                val node = edge.takeIf { it.isJsonObject }?.asJsonObject
                    ?.get("node")?.takeIf { it.isJsonObject }?.asJsonObject
                if (node != null) extractMediaNode(node, jsonLink, quality, items, isChild = idx > 0)
            }
        }
        if (items.isEmpty()) {
            extractFromJson(obj, jsonLink, quality, items)
        }
        return ParserHelpers.dedupeItems(items.filter { !isJunkMediaUrl(it.url) })
    }

    private fun extractFromMeta(html: String, link: ParsedLink, quality: String, out: MutableList<MediaItem>) {
        // Kabuk (giriş duvarı) sayfalarında og:image/og:video güvenilmez: Instagram bu alanlara
        // logo, yer tutucu ya da avatar koyabilir. Yalnızca sayfada gerçek gönderi verisi
        // (gömülü JSON işaretleyicileri) varsa meta etiketleri medya kaynağı olarak kabul edilir.
        val lower = html.lowercase()
        val hasRealPostData = lower.contains("shortcode_media") || lower.contains("image_versions2") ||
            lower.contains("video_versions") || lower.contains("\"postpage\"") ||
            lower.contains("xigpolaris") || lower.contains("polaris_post")
        if (!hasRealPostData && out.isEmpty()) return
        val doc = runCatching { Jsoup.parse(html) }.getOrNull() ?: return
        val metas = doc.select("meta[property], meta[name]")
        val title = doc.selectFirst("meta[property=og:title]")?.attr("content")
            ?: doc.selectFirst("meta[name=twitter:title]")?.attr("content")
        fun metaContent(vararg keys: String): String? {
            keys.forEach { key ->
                metas.firstOrNull { it.attr("property") == key || it.attr("name") == key }
                    ?.attr("content")?.takeIf { it.isNotBlank() }?.let { return unescapeHtml(it) }
            }
            return null
        }
        val desc = metaContent("og:description", "twitter:description")
        val video = metaContent("og:video", "og:video:url", "og:video:secure_url", "twitter:player:stream")
            ?.takeIf { !isJunkMediaUrl(it) }
        val image = metaContent("og:image", "og:image:url", "twitter:image")
            ?.takeIf { !isJunkMediaUrl(it) }
        if (video != null && video.startsWith("http")) {
            out.add(
                MediaItem(
                    id = "${SocialPlatform.INSTAGRAM.id}_og_video_${video.hashCode()}",
                    platform = SocialPlatform.INSTAGRAM,
                    type = MediaType.VIDEO,
                    url = ParserHelpers.applyQuality(video, quality),
                    thumbnailUrl = image,
                    caption = desc ?: title,
                    username = link.username,
                    shortcode = link.shortcode,
                    permalink = link.url
                )
            )
        } else if (image != null && image.startsWith("http") && out.isEmpty() && link.kind != LinkKind.PROFILE) {
            out.add(
                MediaItem(
                    id = "${SocialPlatform.INSTAGRAM.id}_og_image_${image.hashCode()}",
                    platform = SocialPlatform.INSTAGRAM,
                    type = MediaType.PHOTO,
                    url = ParserHelpers.applyQuality(image, quality),
                    thumbnailUrl = image,
                    caption = desc ?: title,
                    username = link.username,
                    shortcode = link.shortcode,
                    permalink = link.url
                )
            )
        }
    }

    /** Sayfada gömülü JSON olmasa bile CDN URL'lerini yakala (küçük başarı şansı). */
    private fun extractFromInlineRegex(html: String, link: ParsedLink, quality: String, out: MutableList<MediaItem>) {
        if (out.isNotEmpty()) return
        // Yalnızca gerçek gönderi içeriği barındıran CDN (scontent) URL'lerini yakala;
        // static.cdninstagram.com/rsrc.php gibi logo/ikon/kabuk asset'leri dışarıda kalır.
        val urls = Regex("\"https:[^\"]*scontent[^\"]*\"")
            .findAll(html).map { it.value.trim('"').replace("\\/", "/").replace("\\u0026", "&") }
            .filter { !isJunkMediaUrl(it) }
            .filter { it.contains("/v/") || it.contains(".mp4") || it.contains(".jpg") || it.contains(".webp") }
            .distinct().take(12).toList()
        urls.forEachIndexed { idx, u ->
            val type = if (u.contains(".mp4")) MediaType.VIDEO else MediaType.PHOTO
            out.add(
                MediaItem(
                    id = "${SocialPlatform.INSTAGRAM.id}_inline_$idx",
                    platform = SocialPlatform.INSTAGRAM,
                    type = type,
                    url = u,
                    thumbnailUrl = if (type == MediaType.VIDEO) null else u,
                    caption = null,
                    username = link.username,
                    shortcode = link.shortcode,
                    permalink = link.url
                )
            )
        }
    }
}

internal object TikTokParser {

    fun parse(html: String, link: ParsedLink, quality: String): List<MediaItem> {
        val items = mutableListOf<MediaItem>()
        val jsonObjects = JsonWalker.allJsonObjects(html)
        val root = jsonObjects.firstOrNull { it.has("__DEFAULT_SCOPE__") } ?: jsonObjects.firstOrNull()

        if (root != null) {
            val detail = JsonWalker.findFirstObject(root) { o ->
                (o.has("itemInfo") && o.get("itemInfo")?.isJsonObject == true && o.getAsJsonObject("itemInfo").has("itemStruct")) ||
                    o.has("itemList") || o.has("itemInfoList")
            }
            val itemList = detail?.let { d ->
                when {
                    d.has("itemInfo") && d.getAsJsonObject("itemInfo").has("itemStruct") ->
                        listOf(d.getAsJsonObject("itemInfo").getAsJsonObject("itemStruct"))
                    d.has("itemList") && d.get("itemList").isJsonArray ->
                        JsonWalker.listOf(d.getAsJsonArray("itemList")).mapNotNull { it.takeIf { e -> e.isJsonObject }?.asJsonObject }
                    d.has("itemInfoList") && d.get("itemInfoList").isJsonArray ->
                        JsonWalker.listOf(d.getAsJsonArray("itemInfoList")).mapNotNull { it.takeIf { e -> e.isJsonObject }?.asJsonObject }
                    else -> emptyList()
                }
            } ?: emptyList()
            itemList.forEach { item -> extractItem(item, link, quality, items) }
        }

        if (items.isEmpty()) {
            // Tüm JSON bloklarını tara (yedek): itemStruct benzeri video/imagePost nesneleri
            val seen = HashSet<String>()
            jsonObjects.forEach { obj ->
                JsonWalker.findAllObjects(obj, limit = 400) { o ->
                    o.has("video") || o.has("playAddr") || o.has("imagePost")
                }.forEach { o ->
                    val before = items.size
                    extractItem(o, link, quality, items)
                    if (items.size > before) seen.add(o.toString().hashCode().toString())
                }
            }
        }
        return ParserHelpers.dedupeItems(items)
    }

    private fun extractItem(item: JsonObject, link: ParsedLink, quality: String, out: MutableList<MediaItem>) {
        val author = item.get("author")?.takeIf { it.isJsonObject }?.asJsonObject
        val username = JsonWalker.firstString(author, listOf("uniqueId", "nickname")) ?: link.username
        val caption = JsonWalker.firstString(item, listOf("desc", "title"))
        val id = JsonWalker.firstString(item, listOf("id"))
        val permalink = if (id != null && username != null) "https://www.tiktok.com/@$username/video/$id" else link.url

        val video = item.get("video")?.takeIf { it.isJsonObject }?.asJsonObject
        if (video != null) {
            val playAddr = JsonWalker.firstString(video, listOf("playAddr"))
            val downloadAddr = JsonWalker.firstString(video, listOf("downloadAddr"))
            val cover = JsonWalker.firstString(video, listOf("cover", "originCover", "dynamicCover"))
            val bitrateInfo = JsonWalker.arrayOf(video, "bitrateInfo")
            val variants = mutableListOf<MediaVariant>()
            var bestUrl: String? = null
            var bestScore = -1L
            bitrateInfo?.forEach { b ->
                if (b.isJsonObject) {
                    val bo = b.asJsonObject
                    val playAddrObj = bo.get("PlayAddr")?.takeIf { it.isJsonObject }?.asJsonObject
                    val urls = mutableListOf<String>()
                    JsonWalker.arrayOf(playAddrObj, "UrlList")?.forEach { u -> if (u.isJsonPrimitive) urls.add(u.asString) }
                    JsonWalker.firstString(playAddrObj, listOf("Uri"))?.let { urls.add(it) }
                    val bitrate = JsonWalker.firstLong(bo, listOf("Bitrate"))
                    urls.forEach { u ->
                        variants.add(MediaVariant(url = u, type = MediaType.VIDEO, quality = if (bitrate != null) "${bitrate / 1024} kbps" else ""))
                        if ((bitrate ?: 0) >= bestScore) { bestScore = bitrate ?: 0; bestUrl = u }
                    }
                }
            }
            val chosenVideo = bestUrl ?: downloadAddr ?: playAddr
            if (!chosenVideo.isNullOrBlank()) {
                out.add(
                    MediaItem(
                        id = "${SocialPlatform.TIKTOK.id}_${id ?: chosenVideo.hashCode()}",
                        platform = SocialPlatform.TIKTOK,
                        type = MediaType.VIDEO,
                        url = ParserHelpers.applyQuality(chosenVideo, quality),
                        thumbnailUrl = cover,
                        caption = caption,
                        username = username,
                        shortcode = id,
                        permalink = permalink,
                        durationMs = JsonWalker.firstLong(video, listOf("duration"))?.times(1000),
                        width = JsonWalker.firstInt(video, listOf("width")),
                        height = JsonWalker.firstInt(video, listOf("height")),
                        variants = variants
                    )
                )
            }
        }
        val imagePost = item.get("imagePost")?.takeIf { it.isJsonObject }?.asJsonObject
        val images = JsonWalker.arrayOf(imagePost, "images")
        images?.forEachIndexed { idx, img ->
            if (img.isJsonObject) {
                val io = img.asJsonObject
                val imageUrls = JsonWalker.arrayOf(io, "imageURL")
                val urlObj = io.get("imageURL")?.takeIf { it.isJsonObject }?.asJsonObject
                val urlList = JsonWalker.arrayOf(urlObj, "urlList")
                val url = urlList?.let { arr ->
                    JsonWalker.listOf(arr).mapNotNull { it.takeIf { e -> e.isJsonPrimitive }?.asString }.lastOrNull()
                } ?: imageUrls?.let { arr ->
                    JsonWalker.listOf(arr).mapNotNull { it.takeIf { e -> e.isJsonPrimitive }?.asString }.lastOrNull()
                } ?: urlObj?.let { JsonWalker.firstString(it, listOf("url", "uri")) }
                    ?: JsonWalker.firstString(io, listOf("imageURL", "url"))
                if (url != null) {
                    out.add(
                        MediaItem(
                            id = "${SocialPlatform.TIKTOK.id}_img_${id ?: url.hashCode()}_$idx",
                            platform = SocialPlatform.TIKTOK,
                            type = MediaType.PHOTO,
                            url = url,
                            thumbnailUrl = url,
                            caption = caption,
                            username = username,
                            shortcode = id,
                            permalink = permalink,
                            isCarouselChild = idx > 0
                        )
                    )
                }
            }
        }
    }
}

internal object FacebookParser {

    fun parse(html: String, link: ParsedLink, quality: String): List<MediaItem> {
        val items = mutableListOf<MediaItem>()
        val url = link.url
        val title = Regex("<title[^>]*>([^<]+)</title>").find(html)?.groupValues?.getOrNull(1)?.trim()
        val desc = metaContent(html, "og:description") ?: title
        val username = link.username ?: Regex("m\\.facebook\\.com/([A-Za-z0-9._-]+)").find(html)?.groupValues?.getOrNull(1)

        val videoRegexes = listOf(
            Regex("\"hd_src\"\\s*:\\s*\"([^\"]+)\""),
            Regex("\"sd_src\"\\s*:\\s*\"([^\"]+)\""),
            Regex("\"browser_native_hd_url\"\\s*:\\s*\"([^\"]+)\""),
            Regex("\"browser_native_sd_url\"\\s*:\\s*\"([^\"]+)\""),
            Regex("\"playable_url_quality_hd\"\\s*:\\s*\"([^\"]+)\""),
            Regex("\"playable_url\"\\s*:\\s*\"([^\"]+)\"")
        )
        val videoUrls = mutableListOf<String>()
        videoRegexes.forEach { rx ->
            rx.findAll(html).forEach { m ->
                val u = ScraperRepository.unescapeJsonString(m.groupValues[1])
                if (u.startsWith("http") && u !in videoUrls) videoUrls.add(u)
            }
        }
        val videoBest = videoUrls.firstOrNull()
        if (videoBest != null) {
            items.add(
                MediaItem(
                    id = "${SocialPlatform.FACEBOOK.id}_${videoBest.hashCode()}",
                    platform = SocialPlatform.FACEBOOK,
                    type = MediaType.VIDEO,
                    url = ParserHelpers.applyQuality(videoBest, quality),
                    thumbnailUrl = metaContent(html, "og:image"),
                    caption = desc,
                    username = username,
                    shortcode = link.shortcode,
                    permalink = url,
                    variants = videoUrls.mapIndexed { i, u ->
                        MediaVariant(url = u, type = MediaType.VIDEO, quality = if (i == 0) "HD" else "SD")
                    }
                )
            )
        }

        val ogImage = metaContent(html, "og:image")?.let { ScraperRepository.unescapeJsonString(it) }
        val imageRegex = Regex("\"https:[^\"]*(?:fbcdn)[^\"]*\\.(?:jpg|jpeg|png|webp)[^\"]*\"")
        fun isFacebookJunk(u: String): Boolean {
            val l = u.lowercase()
            return l.contains("emoji") || l.contains("rsrc.php") || l.contains("s40x40") ||
                l.contains("s160x160") || l.contains("p64x64") || l.contains("p32x32") ||
                l.contains("cdpprofile") || l.contains("profile_pic") || l.contains("t39.30808-1/") ||
                l.contains("safe_image") || l.contains("external-preview") ||
                l.contains("s200x200") || l.contains("s320x320") || l.contains("s480x480")
        }
        // JSON içindeki gerçek gönderi fotoğrafları (photo_image.url / image.uri / attachments)
        val jsonPhotoRegexes = listOf(
            Regex("\"photo_image\"\\s*:\\s*\\{[^{}]*?\"url\"\\s*:\\s*\"(https:[^\"]+)\"") ,
            Regex("\"image\"\\s*:\\s*\\{[^{}]*?\"uri\"\\s*:\\s*\"(https:[^\"]+)\"")
        )
        val jsonPhotos = jsonPhotoRegexes.flatMap { rx ->
            rx.findAll(html).map { ScraperRepository.unescapeJsonString(it.groupValues[1]) }.toList()
        }.filter { it.startsWith("http") && !isFacebookJunk(it) }
        val cdnImages = (jsonPhotos + imageRegex.findAll(html)
            .map { ScraperRepository.unescapeJsonString(it.value.trim('"')) }
            .toList())
            .distinct()
            .filter { !isFacebookJunk(it) }
            .take(8).toList()

        if (items.isEmpty()) {
            val chosen = ogImage ?: cdnImages.firstOrNull()
            if (chosen != null) {
                items.add(
                    MediaItem(
                        id = "${SocialPlatform.FACEBOOK.id}_${chosen.hashCode()}",
                        platform = SocialPlatform.FACEBOOK,
                        type = MediaType.PHOTO,
                        url = ParserHelpers.applyQuality(chosen, quality),
                        thumbnailUrl = chosen,
                        caption = desc,
                        username = username,
                        shortcode = link.shortcode,
                        permalink = url,
                        variants = cdnImages.map { MediaVariant(url = it, type = MediaType.PHOTO) }
                    )
                )
            }
        } else if (ogImage != null && cdnImages.size > 1) {
            cdnImages.drop(1).forEachIndexed { idx, u ->
                if (u != ogImage) {
                    items.add(
                        MediaItem(
                            id = "${SocialPlatform.FACEBOOK.id}_img_$idx",
                            platform = SocialPlatform.FACEBOOK,
                            type = MediaType.PHOTO,
                            url = u,
                            thumbnailUrl = u,
                            caption = desc,
                            username = username,
                            shortcode = link.shortcode,
                            permalink = url,
                            isCarouselChild = true
                        )
                    )
                }
            }
        }
        return ParserHelpers.dedupeItems(items)
    }

    private fun metaContent(html: String, property: String): String? {
        val rx = Regex("""<meta[^>]+(?:property|name)=["']${Regex.escape(property)}["'][^>]+content=["']([^"']+)["']""")
        return rx.find(html)?.groupValues?.getOrNull(1)?.let { unescapeHtml(it) }
            ?: Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']${Regex.escape(property)}["']""")
                .find(html)?.groupValues?.getOrNull(1)?.let { unescapeHtml(it) }
    }
}

internal object TwitterParser {

    fun parse(html: String, link: ParsedLink, quality: String): List<MediaItem> {
        val items = mutableListOf<MediaItem>()
        val ogVideo = metaContent(html, "og:video") ?: metaContent(html, "og:video:url") ?: metaContent(html, "twitter:player:stream")
        val ogImage = metaContent(html, "og:image") ?: metaContent(html, "twitter:image")
        val desc = metaContent(html, "og:description") ?: metaContent(html, "twitter:description")
        val username = link.username ?: Regex("x\\.com/([A-Za-z0-9_]+)/status").find(link.url)?.groupValues?.getOrNull(1)

        val jsonObjects = JsonWalker.allJsonObjects(html)
        val variantList = mutableListOf<MediaVariant>()
        val tweetIds = mutableListOf<String>()
        val seenPhotos = HashSet<String>()

        fun addPhoto(rawUrl: String, w: Int?, h: Int?, type: MediaType = MediaType.PHOTO) {
            if (!rawUrl.contains("pbs.twimg.com/media")) return
            val full = if (rawUrl.contains("?")) {
                rawUrl.substringBefore("?").replace(Regex("name=\\w+"), "name=large") + "?name=large"
            } else "$rawUrl?name=large"
            if (!seenPhotos.add(full)) return
            items.add(
                MediaItem(
                    id = "${SocialPlatform.TWITTER.id}_photo_${full.hashCode()}",
                    platform = SocialPlatform.TWITTER,
                    type = type,
                    url = full,
                    thumbnailUrl = rawUrl,
                    caption = desc,
                    username = username,
                    shortcode = tweetIds.lastOrNull() ?: link.shortcode,
                    permalink = link.url,
                    width = w,
                    height = h
                )
            )
        }

        fun resolutionOf(url: String): Pair<Int, Int>? {
            val m = Regex("/(\\d+)x(\\d+)/").find(url) ?: return null
            return m.groupValues[1].toIntOrNull()?.let { w -> m.groupValues[2].toIntOrNull()?.let { h -> w to h } }
        }

        jsonObjects.forEach { obj ->
            // Video varyantları (bitrate + çözünürlük)
            JsonWalker.findAllObjects(obj, limit = 400) { o -> o.has("video_info") && o.get("video_info")?.isJsonObject == true }.forEach { nested ->
                JsonWalker.firstString(nested, listOf("id", "rest_id"))?.let { if (it !in tweetIds) tweetIds.add(it) }
                JsonWalker.arrayOf(nested.getAsJsonObject("video_info"), "variants")?.forEach { v ->
                    if (v.isJsonObject) {
                        val vo = v.asJsonObject
                        val u = JsonWalker.firstString(vo, listOf("url")) ?: return@forEach
                        val ct = JsonWalker.firstString(vo, listOf("content_type")) ?: ""
                        if (ct.contains("mp4") && !ct.contains("mpegurl")) {
                            val br = JsonWalker.firstLong(vo, listOf("bitrate"))
                            val res = resolutionOf(u)
                            variantList.add(
                                MediaVariant(
                                    url = u,
                                    width = res?.first,
                                    height = res?.second,
                                    type = MediaType.VIDEO,
                                    quality = if (br != null) "${br / 1000} kbps" else ct.substringAfter("video/"),
                                    label = if (res != null) "${res.first}p" else ""
                                )
                            )
                        }
                    }
                }
            }
            // Fotoğraflar: güncel X yükünde extended_entities.media[].type == "photo"
            JsonWalker.findAllObjects(obj, limit = 600) { o ->
                o.has("media_url_https") && o.get("type")?.takeIf { it.isJsonPrimitive }?.asString == "photo"
            }.forEach { p ->
                val u = JsonWalker.firstString(p, listOf("media_url_https")) ?: return@forEach
                val info = p.get("original_info")?.takeIf { it.isJsonObject }?.asJsonObject
                addPhoto(u, JsonWalker.firstInt(info, listOf("width")), JsonWalker.firstInt(info, listOf("height")))
            }
            // Eski/twitter.com biçimi: media_photo / picture + original_info
            JsonWalker.findAllObjects(obj) { o -> o.has("media_photo") || o.has("picture") }.forEach { nested ->
                JsonWalker.findAllObjects(nested, limit = 400) { o ->
                    o.has("original_info") || (o.has("media_url_https"))
                }.forEach { p ->
                    val u = JsonWalker.firstString(p, listOf("media_url_https", "url")) ?: return@forEach
                    val info = p.get("original_info")?.takeIf { it.isJsonObject }?.asJsonObject
                    addPhoto(u, JsonWalker.firstInt(info, listOf("width")), JsonWalker.firstInt(info, listOf("height")))
                }
            }
        }

        var bestVideo: String? = null
        var bestScore = -1L
        variantList.forEach { v ->
            val score = ((v.width ?: 0).toLong() * 1000 + (v.height ?: 0)) * 100000 + (Regex("\\d+").find(v.quality)?.value?.toLongOrNull() ?: 0L)
            if (score > bestScore) { bestScore = score; bestVideo = v.url }
        }
        if (bestVideo == null && ogVideo != null && ogVideo.contains(".mp4")) bestVideo = ogVideo
        if (bestVideo != null) {
            items.add(
                0,
                MediaItem(
                    id = "${SocialPlatform.TWITTER.id}_${bestVideo.hashCode()}",
                    platform = SocialPlatform.TWITTER,
                    type = MediaType.VIDEO,
                    url = ParserHelpers.applyQuality(bestVideo, quality),
                    thumbnailUrl = ogImage,
                    caption = desc,
                    username = username,
                    shortcode = tweetIds.lastOrNull() ?: link.shortcode,
                    permalink = link.url,
                    variants = variantList.distinctBy { it.url }
                )
            )
        } else if (items.isEmpty() && ogImage != null) {
            val fullSize = ogImage.replace("name=small", "name=large").replace("name=medium", "name=large")
            items.add(
                MediaItem(
                    id = "${SocialPlatform.TWITTER.id}_${fullSize.hashCode()}",
                    platform = SocialPlatform.TWITTER,
                    type = MediaType.PHOTO,
                    url = fullSize,
                    thumbnailUrl = ogImage,
                    caption = desc,
                    username = username,
                    shortcode = link.shortcode,
                    permalink = link.url
                )
            )
        }
        return ParserHelpers.dedupeItems(items)
    }

    private fun metaContent(html: String, property: String): String? {
        val rx = Regex("""<meta[^>]+(?:property|name)=["']${Regex.escape(property)}["'][^>]+content=["']([^"']+)["']""")
        return rx.find(html)?.groupValues?.getOrNull(1)?.let { unescapeHtml(it) }
    }
}

internal object YouTubeParser {

    fun parse(html: String, link: ParsedLink, videoId: String, quality: String): List<MediaItem> {
        val items = mutableListOf<MediaItem>()
        val title = metaContent(html, "og:title") ?: Regex("<title[^>]*>([^<]+)</title>").find(html)?.groupValues?.getOrNull(1)?.removeSuffix(" - YouTube")
        val thumb = metaContent(html, "og:image") ?: "https://i.ytimg.com/vi/$videoId/maxresdefault.jpg"
        val playability = Regex("\"playabilityStatus\"\\s*:\\s*\\{[^}]*\"status\"\\s*:\\s*\"([A-Z_]+)\"").find(html)?.groupValues?.getOrNull(1)

        val jsonObjects = JsonWalker.allJsonObjects(html)
        val adaptiveVideo = mutableListOf<MediaVariant>()
        val muxedVideo = mutableListOf<MediaVariant>()
        val audioVariants = mutableListOf<MediaVariant>()

        fun bitrateScore(v: MediaVariant): Long {
            Regex("\\d+").find(v.quality)?.value?.toLongOrNull()?.let { return it }
            return v.quality.length.toLong()
        }

        fun addFormat(f: JsonObject, fromProgressiveList: Boolean) {
            val mime = JsonWalker.firstString(f, listOf("mimeType")) ?: ""
            val url = JsonWalker.firstString(f, listOf("url")) ?: return
            val w = JsonWalker.firstInt(f, listOf("width"))
            val h = JsonWalker.firstInt(f, listOf("height"))
            val bitrate = JsonWalker.firstLong(f, listOf("bitrate"))
            val label = JsonWalker.firstString(f, listOf("qualityLabel")) ?: mime.substringAfter('/').substringBefore(';')
            when {
                mime.startsWith("video/") && !mime.contains("webm") -> {
                    val variant = MediaVariant(url = url, width = w, height = h, type = MediaType.VIDEO, quality = label, label = label)
                    // "formats" listesi sesi de içeren (muxed) akışlardır; "adaptiveFormats" video-only'dir
                    if (fromProgressiveList) muxedVideo.add(variant) else adaptiveVideo.add(variant)
                }
                mime.startsWith("audio/") && !mime.contains("webm") -> {
                    val q = if (bitrate != null) "${bitrate / 1000} kbps" else label
                    audioVariants.add(MediaVariant(url = url, type = MediaType.AUDIO, quality = q, label = label))
                }
            }
        }

        jsonObjects.forEach { obj ->
            JsonWalker.findAllObjects(obj, limit = 400) { o -> o.has("adaptiveFormats") || o.has("formats") }.forEach { nested ->
                JsonWalker.arrayOf(nested, "adaptiveFormats")?.forEach { if (it.isJsonObject) addFormat(it.asJsonObject, false) }
                JsonWalker.arrayOf(nested, "formats")?.forEach { if (it.isJsonObject) addFormat(it.asJsonObject, true) }
            }
        }

        val adaptiveDistinct = adaptiveVideo.distinctBy { it.url }
        val muxedDistinct = muxedVideo.distinctBy { it.url }
        val videoPool = adaptiveDistinct.ifEmpty { muxedDistinct }
        val bestAudio = audioVariants.distinctBy { it.url }.maxByOrNull { bitrateScore(it) }

        if (videoPool.isNotEmpty()) {
            val best = videoPool.maxByOrNull { v -> ((v.height ?: 0).toLong() * 1000 + (v.width ?: 0)) }
            if (best != null) {
                // Adaptive (video-only) akış seçildiyse ses ayrı indirilip MediaMuxer ile birleştirilir
                val needsMux = adaptiveDistinct.isNotEmpty() && bestAudio != null
                items.add(
                    MediaItem(
                        id = "${SocialPlatform.YOUTUBE.id}_$videoId",
                        platform = SocialPlatform.YOUTUBE,
                        type = MediaType.VIDEO,
                        url = ParserHelpers.applyQuality(best.url, quality),
                        thumbnailUrl = thumb,
                        caption = title,
                        shortcode = videoId,
                        permalink = "https://www.youtube.com/watch?v=$videoId",
                        width = best.width,
                        height = best.height,
                        variants = videoPool,
                        audioUrl = if (needsMux) bestAudio?.url else null
                    )
                )
            }
        }
        if (audioVariants.isNotEmpty()) {
            val audio = audioVariants.maxByOrNull { bitrateScore(it) }
            if (audio != null) {
                items.add(
                    MediaItem(
                        id = "${SocialPlatform.YOUTUBE.id}_audio_$videoId",
                        platform = SocialPlatform.YOUTUBE,
                        type = MediaType.AUDIO,
                        url = audio.url,
                        thumbnailUrl = thumb,
                        caption = (title ?: "") + " (ses)",
                        shortcode = videoId,
                        permalink = "https://www.youtube.com/watch?v=$videoId",
                        variants = audioVariants.distinctBy { it.url }
                    )
                )
            }
        }
        if (items.isEmpty() && playability == "OK") {
            items.add(
                MediaItem(
                    id = "${SocialPlatform.YOUTUBE.id}_thumb_$videoId",
                    platform = SocialPlatform.YOUTUBE,
                    type = MediaType.PHOTO,
                    url = "https://i.ytimg.com/vi/$videoId/maxresdefault.jpg",
                    thumbnailUrl = thumb,
                    caption = title,
                    shortcode = videoId,
                    permalink = "https://www.youtube.com/watch?v=$videoId"
                )
            )
        }
        return items
    }

    private fun metaContent(html: String, property: String): String? {
        val rx = Regex("""<meta[^>]+(?:property|name)=["']${Regex.escape(property)}["'][^>]+content=["']([^"']+)["']""")
        return rx.find(html)?.groupValues?.getOrNull(1)?.let { unescapeHtml(it) }
    }
}

internal object PinterestParser {

    fun parse(html: String, link: ParsedLink, quality: String): List<MediaItem> {
        val items = mutableListOf<MediaItem>()
        val ogImage = metaContent(html, "og:image")
        val ogVideo = metaContent(html, "og:video") ?: metaContent(html, "og:video:url")
        val desc = metaContent(html, "og:description") ?: metaContent(html, "twitter:description")

        val jsonUrl = Regex("\"(?:url|video_url)\"\\s*:\\s*\"(https:[^\"]+\\.(?:mp4|m3u8)[^\"]*)\"").findAll(html)
            .map { ScraperRepository.unescapeJsonString(it.groupValues[1]) }.distinct().toList()
        // HLS (m3u8) de desteklenir (indirme motoru segmentleri birleştirir); mp4 varsa o tercih edilir
        val mp4 = jsonUrl.firstOrNull { it.contains(".mp4") }
        val videoUrl = listOfNotNull(mp4, ogVideo, jsonUrl.firstOrNull()).firstOrNull()
        if (videoUrl != null) {
            items.add(
                MediaItem(
                    id = "${SocialPlatform.PINTEREST.id}_${videoUrl.hashCode()}",
                    platform = SocialPlatform.PINTEREST,
                    type = MediaType.VIDEO,
                    url = ParserHelpers.applyQuality(videoUrl, quality),
                    thumbnailUrl = ogImage,
                    caption = desc,
                    username = link.username,
                    shortcode = link.shortcode,
                    permalink = link.url
                )
            )
        }
        if (ogImage != null && items.isEmpty()) {
            // Çoklu görsel / idea pin: pinimg görsellerini topla (236x/474x/736x → originals)
            fun normalizePinimg(u: String): String = u
                .replace("/236x/", "/originals/")
                .replace("/474x/", "/originals/")
                .replace("/736x/", "/originals/")
                .replace("/564x/", "/originals/")
                .replace("/1200x/", "/originals/")
            val pinimg = Regex("https://i\\.pinimg\\.com/[^\"'\\\\\\s<>]+")
                .findAll(html)
                .map { unescapeHtml(it.value) }
                .filter { !it.contains("/avatars/") && !it.contains("/75x75") && !it.contains("/30x30") }
                .map { normalizePinimg(it) }
                .distinct()
                .take(12)
                .toList()
            val multi = pinimg.filter { it != normalizePinimg(ogImage) }
            val origin = normalizePinimg(ogImage)
            items.add(
                MediaItem(
                    id = "${SocialPlatform.PINTEREST.id}_${origin.hashCode()}",
                    platform = SocialPlatform.PINTEREST,
                    type = MediaType.PHOTO,
                    url = origin,
                    thumbnailUrl = ogImage,
                    caption = desc,
                    username = link.username,
                    shortcode = link.shortcode,
                    permalink = link.url,
                    variants = listOf(
                        MediaVariant(url = origin, type = MediaType.PHOTO, quality = "orijinal"),
                        MediaVariant(url = ogImage, type = MediaType.PHOTO, quality = "küçük")
                    )
                )
            )
            multi.forEachIndexed { idx, u ->
                items.add(
                    MediaItem(
                        id = "${SocialPlatform.PINTEREST.id}_multi_$idx",
                        platform = SocialPlatform.PINTEREST,
                        type = MediaType.PHOTO,
                        url = u,
                        thumbnailUrl = u,
                        caption = desc,
                        username = link.username,
                        shortcode = link.shortcode,
                        permalink = link.url,
                        isCarouselChild = true
                    )
                )
            }
        }
        return ParserHelpers.dedupeItems(items)
    }

    private fun metaContent(html: String, property: String): String? {
        val rx = Regex("""<meta[^>]+(?:property|name)=["']${Regex.escape(property)}["'][^>]+content=["']([^"']+)["']""")
        return rx.find(html)?.groupValues?.getOrNull(1)?.let { unescapeHtml(it) }
    }
}

internal object RedditParser {

    fun parse(text: String, link: ParsedLink, quality: String): List<MediaItem> {
        val items = mutableListOf<MediaItem>()
        val posts = mutableListOf<JsonObject>()
        JsonWalker.parse(text)?.let { root ->
            if (root.isJsonObject) {
                val listing = root.asJsonObject.get("data")?.takeIf { it.isJsonObject }?.asJsonObject
                JsonWalker.arrayOf(listing, "children")?.forEach { c ->
                    if (c.isJsonObject) {
                        c.asJsonObject.get("data")?.takeIf { it.isJsonObject }?.asJsonObject?.let { posts.add(it) }
                    }
                }
            } else if (root.isJsonArray) {
                root.asJsonArray.forEach { entry ->
                    if (entry.isJsonObject) {
                        val listing = entry.asJsonObject.get("data")?.takeIf { it.isJsonObject }?.asJsonObject
                        JsonWalker.arrayOf(listing, "children")?.forEach { c ->
                            if (c.isJsonObject) {
                                c.asJsonObject.get("data")?.takeIf { it.isJsonObject }?.asJsonObject?.let { posts.add(it) }
                            }
                        }
                    }
                }
            }
        }
        posts.forEach { post ->
            val title = JsonWalker.firstString(post, listOf("title"))
            val author = JsonWalker.firstString(post, listOf("author"))
            val permalink = JsonWalker.firstString(post, listOf("permalink"))
            val postUrl = if (permalink != null) "https://www.reddit.com$permalink" else link.url
            val isVideo = JsonWalker.firstBool(post, listOf("is_video")) == true
            if (isVideo) {
                val redditVideo = post.get("secure_media")?.takeIf { it.isJsonObject }?.asJsonObject
                    ?.get("reddit_video")?.takeIf { it.isJsonObject }?.asJsonObject
                    ?: post.get("media")?.takeIf { it.isJsonObject }?.asJsonObject
                        ?.get("reddit_video")?.takeIf { it.isJsonObject }?.asJsonObject
                // Reddit HLS (hls_url) ses+video içerir; fallback_url ise video-only DASH akışıdır.
                // Bu yüzden HLS öncelikli seçilir (indirme motoru m3u8 segmentlerini tek dosyaya birleştirir).
                val videoUrl = JsonWalker.firstString(redditVideo, listOf("hls_url"))
                    ?: JsonWalker.firstString(redditVideo, listOf("fallback_url"))
                if (videoUrl != null) {
                    items.add(
                        MediaItem(
                            id = "${SocialPlatform.REDDIT.id}_${videoUrl.hashCode()}",
                            platform = SocialPlatform.REDDIT,
                            type = MediaType.VIDEO,
                            url = ParserHelpers.applyQuality(videoUrl, quality),
                            thumbnailUrl = JsonWalker.firstString(post, listOf("thumbnail"))?.takeIf { it.startsWith("http") },
                            caption = title,
                            username = author,
                            permalink = postUrl,
                            width = JsonWalker.firstInt(redditVideo, listOf("width")),
                            height = JsonWalker.firstInt(redditVideo, listOf("height"))
                        )
                    )
                }
            }
            val previewObj = post.get("preview")?.takeIf { it.isJsonObject }?.asJsonObject
            val images = JsonWalker.arrayOf(previewObj, "images")
            images?.forEachIndexed { idx, img ->
                if (img.isJsonObject) {
                    val source = img.asJsonObject.get("source")?.takeIf { it.isJsonObject }?.asJsonObject
                    val url = JsonWalker.firstString(source, listOf("url"))?.let { unescapeHtml(it) }
                    if (url != null && !url.contains("external-preview")) {
                        items.add(
                            MediaItem(
                                id = "${SocialPlatform.REDDIT.id}_img_${url.hashCode()}_$idx",
                                platform = SocialPlatform.REDDIT,
                                type = MediaType.PHOTO,
                                url = url,
                                thumbnailUrl = JsonWalker.firstString(post, listOf("thumbnail"))?.takeIf { it.startsWith("http") },
                                caption = title,
                                username = author,
                                permalink = postUrl
                            )
                        )
                    }
                }
            }
            val url = JsonWalker.firstString(post, listOf("url_overridden_by_dest", "url"))
            if (url != null && items.none { it.permalink == postUrl }) {
                val type = ParserHelpers.guessType(url)
                if (type != null && type != MediaType.VIDEO) {
                    items.add(
                        MediaItem(
                            id = "${SocialPlatform.REDDIT.id}_link_${url.hashCode()}",
                            platform = SocialPlatform.REDDIT,
                            type = type,
                            url = url,
                            thumbnailUrl = url,
                            caption = title,
                            username = author,
                            permalink = postUrl
                        )
                    )
                }
            }
        }
        return ParserHelpers.dedupeItems(items)
    }
}

internal object SnapchatParser {

    fun parse(html: String, link: ParsedLink, quality: String): List<MediaItem> {
        val items = mutableListOf<MediaItem>()
        val title = metaContent(html, "og:title")
        val desc = metaContent(html, "og:description")
        val username = link.username

        // og:video / og:image fallback
        val video = metaContent(html, "og:video") ?: metaContent(html, "og:video:url") ?: metaContent(html, "twitter:player:stream")
        val image = metaContent(html, "og:image") ?: metaContent(html, "twitter:image")
        if (video != null && video.startsWith("http")) {
            items.add(
                MediaItem(
                    id = "${SocialPlatform.SNAPCHAT.id}_video_${video.hashCode()}",
                    platform = SocialPlatform.SNAPCHAT,
                    type = MediaType.VIDEO,
                    url = ParserHelpers.applyQuality(video, quality),
                    thumbnailUrl = image,
                    caption = desc ?: title,
                    username = username,
                    permalink = link.url
                )
            )
        }
        if (image != null && image.startsWith("http") && items.isEmpty()) {
            items.add(
                MediaItem(
                    id = "${SocialPlatform.SNAPCHAT.id}_image_${image.hashCode()}",
                    platform = SocialPlatform.SNAPCHAT,
                    type = MediaType.PHOTO,
                    url = image,
                    thumbnailUrl = image,
                    caption = desc ?: title,
                    username = username,
                    permalink = link.url
                )
            )
        }
        return ParserHelpers.dedupeItems(items)
    }

    private fun metaContent(html: String, property: String): String? {
        val rx = Regex("""<meta[^>]+(?:property|name)=["']${Regex.escape(property)}["'][^>]+content=["']([^"']+)["']""")
        return rx.find(html)?.groupValues?.getOrNull(1)?.let { unescapeHtml(it) }
            ?: Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']${Regex.escape(property)}["']""")
                .find(html)?.groupValues?.getOrNull(1)?.let { unescapeHtml(it) }
    }
}

/** LinkedIn gönderisi ayrıştırıcısı: og:meta + JSON-LD + embedded __data. */
internal object LinkedInParser {

    fun parse(html: String, link: ParsedLink, quality: String): List<MediaItem> {
        val items = mutableListOf<MediaItem>()
        val title = metaContent(html, "og:title")
        val desc = metaContent(html, "og:description")
        val image = metaContent(html, "og:image") ?: metaContent(html, "twitter:image")
        val video = metaContent(html, "og:video") ?: metaContent(html, "og:video:url")

        // JSON-LD embedded data (LinkedIn use often)
        val jsonObjects = JsonWalker.allJsonObjects(html)
        jsonObjects.forEach { obj ->
            // Video contentUrl
            val contentUrl = JsonWalker.firstString(obj, listOf("contentUrl", "embedUrl"))
            if (contentUrl != null && contentUrl.startsWith("http") && contentUrl.contains(".mp4")) {
                items.add(
                    MediaItem(
                        id = "${SocialPlatform.LINKEDIN.id}_video_${contentUrl.hashCode()}",
                        platform = SocialPlatform.LINKEDIN,
                        type = MediaType.VIDEO,
                        url = ParserHelpers.applyQuality(contentUrl, quality),
                        thumbnailUrl = image,
                        caption = desc,
                        username = link.username,
                        permalink = link.url
                    )
                )
            }
            // Image contentUrl
            val imgUrl = JsonWalker.firstString(obj, listOf("image", "thumbnailUrl"))
                ?: JsonWalker.firstString(obj, listOf("contentUrl"))
            if (imgUrl != null && imgUrl.startsWith("http") && items.none { it.url == imgUrl }) {
                items.add(
                    MediaItem(
                        id = "${SocialPlatform.LINKEDIN.id}_image_${imgUrl.hashCode()}",
                        platform = SocialPlatform.LINKEDIN,
                        type = MediaType.PHOTO,
                        url = imgUrl,
                        thumbnailUrl = imgUrl,
                        caption = desc,
                        username = link.username,
                        permalink = link.url
                    )
                )
            }
        }

        if (video != null && video.startsWith("http") && items.none { it.type == MediaType.VIDEO }) {
            items.add(
                MediaItem(
                    id = "${SocialPlatform.LINKEDIN.id}_og_video_${video.hashCode()}",
                    platform = SocialPlatform.LINKEDIN,
                    type = MediaType.VIDEO,
                    url = ParserHelpers.applyQuality(video, quality),
                    thumbnailUrl = image,
                    caption = desc ?: title,
                    username = link.username,
                    permalink = link.url
                )
            )
        }
        if (image != null && image.startsWith("http") && items.none { it.url == image }) {
            items.add(
                MediaItem(
                    id = "${SocialPlatform.LINKEDIN.id}_og_image_${image.hashCode()}",
                    platform = SocialPlatform.LINKEDIN,
                    type = MediaType.PHOTO,
                    url = image,
                    thumbnailUrl = image,
                    caption = desc ?: title,
                    username = link.username,
                    permalink = link.url
                )
            )
        }
        return ParserHelpers.dedupeItems(items)
    }

    private fun metaContent(html: String, property: String): String? {
        val rx = Regex("""<meta[^>]+(?:property|name)=["']${Regex.escape(property)}["'][^>]+content=["']([^"']+)["']""")
        return rx.find(html)?.groupValues?.getOrNull(1)?.let { unescapeHtml(it) }
            ?: Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']${Regex.escape(property)}["']""")
                .find(html)?.groupValues?.getOrNull(1)?.let { unescapeHtml(it) }
    }
}

/** og:video / og:image / twitter:player:stream gibi meta etiketleri okuyan genel ayrıştırıcı. */
internal object GenericMetaParser {

    fun parse(html: String, link: ParsedLink, quality: String, platform: SocialPlatform): List<MediaItem> {
        val items = mutableListOf<MediaItem>()
        val doc = runCatching { Jsoup.parse(html) }.getOrNull() ?: return emptyList()
        val metas = doc.select("meta[property], meta[name]")
        fun content(vararg names: String): String? {
            names.forEach { n ->
                metas.firstOrNull { it.attr("property").equals(n, true) || it.attr("name").equals(n, true) }
                    ?.attr("content")?.takeIf { it.isNotBlank() }?.let { return unescapeHtml(it) }
            }
            return null
        }
        val title = content("og:title", "twitter:title")
        val desc = content("og:description", "twitter:description")
        val video = content("og:video", "og:video:url", "og:video:secure_url", "twitter:player:stream")
        val image = content("og:image", "og:image:url", "twitter:image")
        val imageWidth = content("og:image:width")?.toIntOrNull()
        val imageHeight = content("og:image:height")?.toIntOrNull()

        var count = 0
        if (video != null && video.startsWith("http")) {
            items.add(
                MediaItem(
                    id = "${platform.id}_meta_video_$count",
                    platform = platform,
                    type = MediaType.VIDEO,
                    url = ParserHelpers.applyQuality(video, quality),
                    thumbnailUrl = image,
                    caption = desc ?: title,
                    username = link.username,
                    permalink = link.url
                )
            )
            count++
        }
        if (image != null && image.startsWith("http")) {
            val type = if (image.contains(".gif")) MediaType.GIF else MediaType.PHOTO
            items.add(
                MediaItem(
                    id = "${platform.id}_meta_image_$count",
                    platform = platform,
                    type = type,
                    url = ParserHelpers.applyQuality(image, quality),
                    thumbnailUrl = image,
                    caption = desc ?: title,
                    username = link.username,
                    permalink = link.url,
                    width = imageWidth,
                    height = imageHeight
                )
            )
            count++
        }
        if (items.isEmpty()) {
            // DOM <img> yedeği: küçük/ikon/avatar görselleri ve data: URL'leri elenir;
            // srcset varsa en yüksek çözünürlüklü aday seçilir (D4).
            fun bestSrcset(srcset: String): String? {
                if (srcset.isBlank()) return null
                var best: String? = null
                var bestW = -1
                srcset.split(',').forEach { part ->
                    val seg = part.trim().split(Regex("\\s+"))
                    val url = seg.getOrNull(0)?.takeIf { it.startsWith("http") } ?: return@forEach
                    val w = seg.getOrNull(1)?.replace(Regex("[^0-9]"), "")?.toIntOrNull() ?: 0
                    if (w > bestW) { bestW = w; best = url }
                }
                return best
            }
            val junkImg = Regex("logo|icon|emoji|avatar|sprite|placeholder|spinner|loading|badge|qr-|/static/", RegexOption.IGNORE_CASE)
            val imgs = doc.select("img").mapNotNull { el ->
                val wAttr = el.attr("width").replace(Regex("[^0-9]"), "").toIntOrNull()
                val hAttr = el.attr("height").replace(Regex("[^0-9]"), "").toIntOrNull()
                if ((wAttr != null && wAttr in 1 until 120) || (hAttr != null && hAttr in 1 until 120)) return@mapNotNull null
                val candidate = bestSrcset(el.attr("srcset"))
                    ?: bestSrcset(el.attr("data-srcset"))
                    ?: el.attr("src").takeIf { it.startsWith("http") }
                    ?: el.attr("data-src").takeIf { it.startsWith("http") }
                    ?: return@mapNotNull null
                if (!candidate.startsWith("http") || junkImg.containsMatchIn(candidate)) return@mapNotNull null
                candidate
            }.distinct().take(6)
            imgs.forEachIndexed { idx, img ->
                items.add(
                    MediaItem(
                        id = "${platform.id}_dom_img_$idx",
                        platform = platform,
                        type = MediaType.PHOTO,
                        url = img,
                        thumbnailUrl = img,
                        caption = title,
                        permalink = link.url
                    )
                )
            }
        }
        return ParserHelpers.dedupeItems(items)
    }
}

/** HTML varlıklarını çözer (genişletilmiş entity seti). */
internal fun unescapeHtml(s: String): String {
    if (s.isBlank()) return s
    var out = s
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#039;", "'")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ")
        .replace("&copy;", "©")
        .replace("&reg;", "®")
        .replace("&trade;", "™")
        .replace("&mdash;", "—")
        .replace("&ndash;", "–")
        .replace("&rsquo;", "'")
        .replace("&lsquo;", "'")
        .replace("&rdquo;", "\"")
        .replace("&ldquo;", "\"")
        .replace("&hellip;", "…")
        .replace("&euro;", "€")
        .replace("&pound;", "£")
        .replace("&yen;", "¥")
        .replace("&cent;", "¢")
    // Numeric entities: &#1234; and &#x1F600;
    out = Regex("&#(\\d+);").replace(out) { m ->
        val code = m.groupValues[1].toIntOrNull()
        if (code != null && code in 32..0x10FFFF) {
            if (code <= 0xFFFF) code.toChar().toString() else String(Character.toChars(code))
        } else m.value
    }
    out = Regex("&#x([0-9A-Fa-f]+);").replace(out) { m ->
        val code = m.groupValues[1].toIntOrNull(16)
        if (code != null && code in 32..0x10FFFF) {
            if (code <= 0xFFFF) code.toChar().toString() else String(Character.toChars(code))
        } else m.value
    }
    return out
}




/** [ScraperRepository] eşlikçi metotlarına kısayollar (ayrıştırıcılar kısa ad kullanır). */
internal fun applyQuality(url: String, quality: String): String = ParserHelpers.applyQuality(url, quality)
internal fun guessType(url: String): MediaType? = ParserHelpers.guessType(url)
internal fun dedupeItems(items: List<MediaItem>): List<MediaItem> = ParserHelpers.dedupeItems(items)
