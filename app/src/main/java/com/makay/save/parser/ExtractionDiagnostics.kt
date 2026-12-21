package com.makay.save.parser

/**
 * Ayrıştırma sonuçlarını kullanıcıya anlamlı mesajlarla sınıflandırır.
 * "Medya bulunamadı" gibi genel mesajların yerine bot doğrulaması / giriş duvarı /
 * bölgesel engel / özel hesap / platform değişikliği ayrımını yapar ve ne yapılacağını önerir.
 */
enum class ExtractionProblem(val userMessage: String, val hint: String, val actionLabel: String?) {
    BOT_CHECK(
        userMessage = "Platform bot doğrulaması istedi",
        hint = "Bu sayfa otomatik isteği doğrulama ekranıyla durdurdu. Gizli tarayıcıda açıp doğrulamayı geçtikten sonra medya toplanabilir.",
        actionLabel = "Gizli tarayıcıda aç"
    ),
    LOGIN_REQUIRED(
        userMessage = "Bu içerik için giriş gerekiyor",
        hint = "Hesabınızı bağlayın ya da gizli tarayıcıda kendi hesabınızla giriş yapıp sayfayı açın.",
        actionLabel = "Hesap bağla"
    ),
    PRIVATE_ACCOUNT(
        userMessage = "Hesap gizli",
        hint = "Bu hesabın içerikleri yalnızca takipçilerine açıktır. Bağlı hesabınızla erişmeyi deneyin.",
        actionLabel = "Gizli tarayıcıda aç"
    ),
    REGION_BLOCKED(
        userMessage = "İçerik bölgenizde kullanılamıyor",
        hint = "Platform bu içeriği bulunduğunuz bölgeye kapatmış olabilir. Bağlantıyı başka bir ağda deneyin.",
        actionLabel = null
    ),
    NOT_FOUND(
        userMessage = "Gönderi bulunamadı veya kaldırılmış",
        hint = "Bağlantı silinmiş ya da hiç var olmamış olabilir. Bağlantıyı kontrol edin.",
        actionLabel = null
    ),
    RATE_LIMITED(
        userMessage = "Platform istek sınırına ulaşıldı",
        hint = "Çok fazla istek gönderildi. Birkaç dakika bekleyip tekrar deneyin.",
        actionLabel = null
    ),
    NETWORK(
        userMessage = "Ağ hatası",
        hint = "İnternet bağlantınızı kontrol edin ve tekrar deneyin.",
        actionLabel = null
    ),
    UNSUPPORTED_CONTENT(
        userMessage = "Bu içerik türü indirilemez",
        hint = "Canlı yayın, 360° görüntü ya da HTML5 oynatıcı akışı (HLS/DASH parçalı) gibi türler tek dosya olarak kaydedilemez.",
        actionLabel = null
    ),
    PARSE_FAILED(
        userMessage = "Medya bulunamadı",
        hint = "Platform sayfa yapısı değişmiş olabilir. Gizli tarayıcıda açıp sayfayı yükledikten sonra tekrar deneyin.",
        actionLabel = "Gizli tarayıcıda aç"
    )
}

object ExtractionDiagnostics {

    /**
     * Sayfanın ham içeriğine ve HTTP durumuna bakarak çıkarım sorununu sınıflandırır.
     * @param html Sayfa kaynağı (null ise ağ hatası).
     * @param httpCode Son HTTP durum kodu (bilinmiyorsa null).
     * @param platformId Platform kimliği (daha isabetli sezgiler için).
     */
    fun classify(html: String?, httpCode: Int?, platformId: String): ExtractionProblem {
        if (httpCode != null) {
            when (httpCode) {
                401, 407 -> return ExtractionProblem.LOGIN_REQUIRED
                403 -> return if (looksLikeBotCheck(html)) ExtractionProblem.BOT_CHECK else ExtractionProblem.PRIVATE_ACCOUNT
                404, 410 -> return ExtractionProblem.NOT_FOUND
                429 -> return ExtractionProblem.RATE_LIMITED
                in 500..599 -> return ExtractionProblem.NETWORK
            }
        }
        if (html == null) return ExtractionProblem.NETWORK
        if (html.isBlank()) return ExtractionProblem.PARSE_FAILED
        val lower = html.lowercase()
        if (looksLikeBotCheck(html)) return ExtractionProblem.BOT_CHECK
        if (platformId == "instagram") {
            // Instagram girişsiz istekte yalnızca statik kabuk (rsrc.php / splash-screen / JS) döndürür;
            // gerçek gönderi verisi (shortcode_media, image_versions2, PostPage) yoksa oturum gerekir.
            val hasPostData = lower.contains("shortcode_media") || lower.contains("image_versions2") ||
                lower.contains("video_versions") || lower.contains("\"postpage\"") || lower.contains("xigpolaris")
            if (!hasPostData && (lower.contains("rsrc.php") || lower.contains("splash-screen") ||
                    lower.contains("static.cdninstagram.com"))) {
                return ExtractionProblem.LOGIN_REQUIRED
            }
            if (lower.contains("\"is_private\":true") || lower.contains("this account is private") ||
                lower.contains("bu hesap gizli")) return ExtractionProblem.PRIVATE_ACCOUNT
            if (lower.contains("loginform") || lower.contains("accounts/login") ||
                lower.contains("login_and_signup") || lower.contains("\"loginandsignup")) return ExtractionProblem.LOGIN_REQUIRED
            if (lower.contains("sorry, this page isn't available") || lower.contains("link you followed may be broken")) {
                return ExtractionProblem.NOT_FOUND
            }
        }
        if (platformId == "tiktok") {
            if (lower.contains("verify to continue") || lower.contains("captcha") || lower.contains("_verify_")) {
                return ExtractionProblem.BOT_CHECK
            }
            if (lower.contains("this account is private") || lower.contains("account is private")) {
                return ExtractionProblem.PRIVATE_ACCOUNT
            }
            if (lower.contains("couldn't find this account") || lower.contains("video currently unavailable") ||
                lower.contains("video unavailable") || lower.contains("this video is unavailable")) {
                return ExtractionProblem.NOT_FOUND
            }
            if (lower.contains("something went wrong") || lower.contains("couldn't load")) {
                return ExtractionProblem.NETWORK
            }
        }
        if (platformId == "youtube") {
            if (lower.contains("playabilitystatus") && (lower.contains("login_required") || lower.contains("sign in to confirm"))) {
                return ExtractionProblem.LOGIN_REQUIRED
            }
            if (lower.contains("video unavailable") || lower.contains("removed by the uploader") ||
                lower.contains("this video isn't available anymore")) return ExtractionProblem.NOT_FOUND
            if (lower.contains("not available in your country") || lower.contains("not made this video available in your country")) {
                return ExtractionProblem.REGION_BLOCKED
            }
            if (lower.contains("livebroadcastdetails") && lower.contains("\"islive\":true")) {
                return ExtractionProblem.UNSUPPORTED_CONTENT
            }
            if (lower.contains("hlsmanifest") && !lower.contains("\"url\":")) {
                return ExtractionProblem.UNSUPPORTED_CONTENT
            }
        }
        if (platformId == "twitter" || platformId == "x") {
            if (lower.contains("log in to x") || lower.contains("sign in to x") || lower.contains("login")) {
                return ExtractionProblem.LOGIN_REQUIRED
            }
            if (lower.contains("this post is unavailable") || lower.contains("hmm...this page doesn't exist")) {
                return ExtractionProblem.NOT_FOUND
            }
        }
        if (platformId == "facebook") {
            if (lower.contains("you must log in") || lower.contains("log in to continue") ||
                lower.contains("loginform") || lower.contains("\"login_required\"") ||
                lower.contains("content isn't available") || lower.contains("this content isn't available right now")) {
                return ExtractionProblem.LOGIN_REQUIRED
            }
        }
        if (platformId == "pinterest") {
            if (lower.contains("login") && (lower.contains("signup") || lower.contains("continue with"))) {
                return ExtractionProblem.LOGIN_REQUIRED
            }
        }
        if (platformId == "threads" || platformId == "linkedin" || platformId == "snapchat") {
            // Yalnızca güçlü giriş duvarı sinyalleri ("login" kelimesi scriptlerde sık geçer)
            if (lower.contains("authwall") || lower.contains("loginform") ||
                lower.contains("join now to see") || lower.contains("sign in to see") ||
                lower.contains("log in to see") || lower.contains("accounts/login") ||
                lower.contains("sign in to continue") || lower.contains("agree & join")) {
                return ExtractionProblem.LOGIN_REQUIRED
            }
        }
        if (lower.contains("access denied") || lower.contains("you don't have permission") ||
            lower.contains("you do not have permission")) {
            return if (lower.contains("region") || lower.contains("country") || lower.contains("location")) {
                ExtractionProblem.REGION_BLOCKED
            } else ExtractionProblem.LOGIN_REQUIRED
        }
        return ExtractionProblem.PARSE_FAILED
    }

    /**
     * Sayfa kaynağında bot doğrulaması / captcha / sıra doğrulama izlerine bakar.
     * Not: Instagram/TikTok gibi siteler "captcha" kelimesini normal JS'lerinde de bulundurur;
     * bu yüzden yalnızca sayfa gövdesinin tamamı doğrulama ekranı olduğunda eşleşir.
     */
    fun looksLikeBotCheck(html: String?): Boolean {
        if (html.isNullOrBlank()) return false
        val lower = html.lowercase()
        val strong = listOf(
            "verify to continue",
            "security check",
            "checking your browser",
            "just a moment...",
            "cf-chl-",
            "challenge-platform",
            "are you a robot",
            "confirm you're not a robot",
            "robot check",
            "please verify you are a human",
            "human verification",
            "enter the characters you see below"
        )
        if (strong.any { lower.contains(it) }) return true
        // Sayfa kısaysa ve doğrulama göstergeleri varsa
        return html.length < 30_000 && lower.contains("captcha")
    }

    /** Sonuç başarısızsa seçilen sorunu döner; başarılıysa null. */
    fun problemFor(html: String?, httpCode: Int?, platformId: String, hasItems: Boolean): ExtractionProblem? {
        if (hasItems) return null
        return classify(html, httpCode, platformId)
    }
}
