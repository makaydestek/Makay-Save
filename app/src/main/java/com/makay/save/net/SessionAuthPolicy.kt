package com.makay.save.net

/**
 * Hangi çerezlerin gerçek bir kullanıcı oturumunu kanıtladığına karar veren saf politika.
 *
 * Instagram, Facebook, TikTok gibi platformlar anonim ziyaretçilere de `csrftoken`, `mid`,
 * `datr`, `ig_did` gibi çerezler verir. Bunlar "oturum" sanılırsa uygulama hesabı bağlı
 * sanar, giriş ekranını atlar ve giriş duvarına düşer: sonuç boş sonuç, indirme yapılamaz.
 * Bu yüzden yalnızca gerçek kimlik doğrulama çerezlerinin **boş olmayan** değeri aranır.
 */
object SessionAuthPolicy {

    /** Platform başına gerçek oturum çerezleri (herhangi biri dolu ise oturum vardır). */
    private val AUTH_COOKIES: Map<String, List<String>> = mapOf(
        "instagram" to listOf("sessionid"),
        "threads" to listOf("sessionid"),
        "facebook" to listOf("c_user", "xs"),
        "twitter" to listOf("auth_token"),
        "tiktok" to listOf("sessionid", "sid_tt"),
        "youtube" to listOf("SID", "HSID", "SSID", "APISID", "SAPISID"),
        "pinterest" to listOf("_pinterest_sess"),
        "reddit" to listOf("reddit_session"),
        "linkedin" to listOf("li_at"),
        "snapchat" to listOf("sc-a", "web-session")
    )

    /** Anonim ziyaretçiye de verilen çerezler — oturum kanıtı olarak asla sayılmaz. */
    private val NON_AUTH_COOKIES: Set<String> = setOf(
        "csrftoken", "mid", "ig_did", "ig_nrcb", "datr", "sb", "fr", "fbp",
        "dpr", "wd", "locale", "tz", "m_pixel_ratio", "ps_l", "ps_n",
        "x-csrf-token", "tt_csrf_token", "_tt_enable_cookie", "ttwid", "msToken"
    )

    /** Tek bir çerez (ad, değer) bu platform için oturum kanıtı mı? */
    fun isAuthCookie(platformId: String, name: String, value: String): Boolean {
        if (value.isBlank()) return false
        val names = AUTH_COOKIES[platformId] ?: return name !in NON_AUTH_COOKIES
        return name in names
    }

    /** Bir `Cookie:` başlığında (noktalı virgülle ayrılmış ad=değer) oturum çerezi var mı? */
    fun hasAuthSession(platformId: String, cookieHeader: String?): Boolean {
        val header = cookieHeader?.trim().orEmpty()
        if (header.isEmpty()) return false
        header.split(';').forEach { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) return@forEach
            val name = part.substring(0, idx).trim()
            val value = part.substring(idx + 1).trim()
            if (isAuthCookie(platformId, name, value)) return true
        }
        return false
    }
}
