package com.makay.save.net

import com.google.gson.JsonParser
import com.makay.save.data.model.SocialPlatform
import com.makay.save.util.SoftErrorLogger
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/**
 * WebView'dan bağımsız, yerel Instagram girişi (kullanıcı adı + şifre).
 *
 * Bazı cihazlarda (ör. HyperOS / Android 16 + WebView 159) Instagram'ın React giriş sayfası
 * WebView'da çizilmez (siyah ekran) — DOM yüklense bile arayüz görünmez. Diğer indirici
 * uygulamaları gibi uygulama kendi içinden `accounts/login/ajax/` uç noktasına giriş yapar.
 *
 * - Yanıtlar saf [parseResponse] ile yorumlanır (birim test edilebilir).
 * - Oturum çerezleri [Http.authedClient]'ın CookieJar'ı (SessionStore) üzerinden otomatik
 *   kaydedilir; ayrıca giriş sayfası yanıtının `Set-Cookie` başlıklarından doğrudan okunur
 *   (kavanoz boş kalsa bile csrftoken bulunur).
 * - İki adımlı doğrulama (2FA) ve güvenlik doğrulaması (challenge) ayrı sonuç tipleriyle bildirilir.
 */
object InstagramNativeLogin {

    sealed class Outcome {
        data class Success(val username: String) : Outcome()
        data class TwoFactor(val identifier: String, val username: String) : Outcome()
        data class Challenge(val url: String) : Outcome()
        data class Failure(val message: String) : Outcome()
    }

    private const val LOGIN_PAGE = "https://www.instagram.com/accounts/login/"
    private const val LOGIN_AJAX = "https://www.instagram.com/accounts/login/ajax/"
    private const val APP_ID = "936619743392459"

    /**
     * AJAX giriş yanıtını (JSON) sonuca çevirir — saf fonksiyon.
     * Örnek başarılı yanıt: `{"authenticated": true, "user": "nasa", "userId": "..."}`.
     */
    fun parseResponse(json: String, fallbackUsername: String = ""): Outcome {
        val root = runCatching { JsonParser.parseString(json) }.getOrNull()
            ?: return Outcome.Failure("Sunucu yanıtı okunamadı")
        if (!root.isJsonObject) return Outcome.Failure("Sunucu yanıtı geçersiz")
        val o = root.asJsonObject

        fun str(key: String): String? =
            o.get(key)?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() && it != "null" }

        if (o.get("authenticated")?.takeIf { it.isJsonPrimitive }?.asBoolean == true) {
            // Instagram bazen "user": true (boolean) döndürür; bu kullanıcı adı değildir
            val rawUser = o.get("user")?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive
                ?.takeIf { it.isString }?.asString
            val user = rawUser?.takeIf { it.isNotBlank() } ?: fallbackUsername
            return Outcome.Success(user)
        }
        if (o.get("two_factor_required")?.takeIf { it.isJsonPrimitive }?.asBoolean == true) {
            val info = o.get("two_factor_info")?.takeIf { it.isJsonObject }?.asJsonObject
            val ident = info?.get("two_factor_identifier")?.takeIf { it.isJsonPrimitive }?.asString ?: ""
            val user = info?.get("username")?.takeIf { it.isJsonPrimitive }?.asString ?: fallbackUsername
            return Outcome.TwoFactor(ident, user)
        }
        val message = str("message") ?: ""
        val challengeUrl = o.get("challenge")?.takeIf { it.isJsonObject }?.asJsonObject
            ?.get("url")?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }
        val checkpoint = str("checkpoint_url") ?: challengeUrl
            ?: Regex("\"checkpoint_url\"\\s*:\\s*\"([^\"]+)\"").find(json)?.groupValues?.get(1)
        if (checkpoint != null || message.contains("challenge", ignoreCase = true) ||
            message.contains("checkpoint", ignoreCase = true)
        ) {
            val url = when {
                checkpoint == null -> "https://www.instagram.com/challenge/"
                checkpoint.startsWith("http") -> checkpoint
                else -> "https://www.instagram.com$checkpoint"
            }
            return Outcome.Challenge(url)
        }
        if (message.contains("incorrect", ignoreCase = true) || message.contains("password", ignoreCase = true)) {
            return Outcome.Failure("Kullanıcı adı veya şifre hatalı")
        }
        if (message.contains("wait a few minutes", ignoreCase = true)) {
            return Outcome.Failure("Çok fazla deneme yapıldı. Birkaç dakika bekleyip tekrar deneyin")
        }
        if (o.get("status")?.takeIf { it.isJsonPrimitive }?.asString == "fail") {
            return Outcome.Failure(message.ifBlank { "Giriş başarısız" })
        }
        return Outcome.Failure(message.ifBlank { "Giriş başarısız" })
    }

    /** HTML içindeki gömülü csrf_token değerini çıkarır (çerez kavanozuna güvenmeden). */
    fun extractCsrfFromHtml(html: String?): String? =
        Regex("\"csrf_token\"\\s*:\\s*\"([^\"]+)\"").find(html.orEmpty())
            ?.groupValues?.get(1)?.takeIf { it.isNotBlank() }

    /** Set-Cookie başlıklarından ad=değer çiftlerini toplar (aynı ad için son değer kazanır). */
    fun parseSetCookiePairs(headers: List<String>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        headers.forEach { raw ->
            val nv = raw.substringBefore(';').trim()
            val idx = nv.indexOf('=')
            if (idx <= 0) return@forEach
            val name = nv.substring(0, idx).trim()
            val value = nv.substring(idx + 1).trim()
            if (name.isNotEmpty() && value.isNotEmpty()) out[name] = value
        }
        return out
    }

    private fun csrfToken(sessionStore: SessionStore): String {
        val serialized = sessionStore.cookieJar().cookiesFor(SocialPlatform.INSTAGRAM.id)
        for (line in serialized) {
            val parts = line.split('\u0001')
            if (parts.size >= 4 && parts[2] == "csrftoken") return parts[3]
        }
        return ""
    }

    /** Set-Cookie ham başlıklarını OkHttp Cookie olarak kavanoza ekler (host .instagram.com). */
    private fun importSetCookies(sessionStore: SessionStore, headers: List<String>) {
        val jar = sessionStore.cookieJar()
        val base = runCatching {
            "https://www.instagram.com/".toHttpUrl()
        }.getOrNull() ?: return
        val parsed = headers.mapNotNull { raw ->
            runCatching { okhttp3.Cookie.parse(base, raw) }.getOrNull()
        }
        if (parsed.isNotEmpty()) jar.importCookies(SocialPlatform.INSTAGRAM.id, parsed)
    }

    private fun loginHeaders(csrf: String, ua: String, cookieHeader: String): Request.Builder =
        Request.Builder()
            .header("User-Agent", ua)
            .header("X-CSRFToken", csrf)
            .header("X-Instagram-AJAX", "1")
            .header("X-IG-App-ID", APP_ID)
            .header("X-ASBD-ID", "198387")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Origin", "https://www.instagram.com")
            .header("Referer", LOGIN_PAGE)
            .header("Accept", "*/*")
            .header("Accept-Language", "tr-TR,tr;q=0.9,en;q=0.8")
            .apply { if (cookieHeader.isNotBlank()) header("Cookie", cookieHeader) }

    /**
     * Giriş sayfasını çeker, csrftoken + çerezleri toplar. Kavanoz boş kalmış olsa bile
     * yanıt başlıklarından (Set-Cookie) ve HTML'den okur.
     * @return (HTTP kodu, csrf token, POST için Cookie başlığı)
     */
    private fun fetchPageCookies(
        client: okhttp3.OkHttpClient,
        agent: String,
        sessionStore: SessionStore
    ): Triple<Int, String, String> {
        val pageReq = Request.Builder().url(LOGIN_PAGE)
            .header("User-Agent", agent)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .build()
        var code = -1
        var csrf = ""
        var cookieHeader = ""
        client.newCall(pageReq).execute().use { resp ->
            code = resp.code
            val setCookies = resp.headers("Set-Cookie")
            val pairs = parseSetCookiePairs(setCookies)
            SoftErrorLogger.debug("IGNativeLogin", "login page HTTP $code set-cookie=" + pairs.keys)
            importSetCookies(sessionStore, setCookies)
            val html = resp.body?.string().orEmpty()
            csrf = pairs["csrftoken"].orEmpty().ifBlank { extractCsrfFromHtml(html).orEmpty() }
            val merged = LinkedHashMap<String, String>()
            merged.putAll(pairs)
            // Kavanozda kalan çerezler (mid, ig_did ...) da POST'a eklensin
            sessionStore.cookieJar().cookiesFor(SocialPlatform.INSTAGRAM.id).forEach { line ->
                val parts = line.split('\u0001')
                if (parts.size >= 4) merged.putIfAbsent(parts[2], parts[3])
            }
            if (csrf.isNotBlank()) merged.putIfAbsent("csrftoken", csrf)
            cookieHeader = merged.entries.joinToString("; ") { it.key + "=" + it.value }
        }
        if (csrf.isBlank()) csrf = csrfToken(sessionStore)
        if (csrf.isNotBlank() && !cookieHeader.contains("csrftoken=")) {
            cookieHeader = (cookieHeader + "; csrftoken=" + csrf).trimStart(' ', ';')
        }
        return Triple(code, csrf, cookieHeader)
    }

    /**
     * Kullanıcı adı ve şifre ile giriş dener. Ağ çağrısı yapar — IO thread'inde çağrılmalıdır.
     * Çerezler [SessionStore] kavanozuna yazılır.
     */
    fun login(username: String, password: String, sessionStore: SessionStore, ua: String? = null): Outcome {
        val client = Http.authedClient
        val agent = ua ?: Http.MOBILE_UA
        return runCatching {
            val (pageCode, csrf, cookieHeader) = fetchPageCookies(client, agent, sessionStore)
            if (csrf.isBlank()) {
                SoftErrorLogger.warn("IGNativeLogin", "csrftoken alınamadı (page HTTP $pageCode)")
                return Outcome.Failure(
                    "Instagram giriş sayfasına ulaşılamadı (HTTP $pageCode). İnternet bağlantınızı kontrol edip tekrar deneyin"
                )
            }
            val encPassword = "#PWD_BROWSER:0:" + (System.currentTimeMillis() / 1000L) + ":" + password
            val form = FormBody.Builder()
                .add("username", username.trim())
                .add("enc_password", encPassword)
                .add("queryParams", "{}")
                .add("optIntoOneTap", "false")
                .build()
            val req = loginHeaders(csrf, agent, cookieHeader).url(LOGIN_AJAX).post(form).build()
            var loginSetCookies: List<String> = emptyList()
            val (code, body) = client.newCall(req).execute().use { resp ->
                loginSetCookies = resp.headers("Set-Cookie")
                resp.code to resp.body?.string().orEmpty()
            }
            // Giriş yanıtındaki oturum çerezleri (sessionid, ds_user_id, csrftoken ...)
            val loginCookiePairs = parseSetCookiePairs(loginSetCookies)
            SoftErrorLogger.debug(
                "IGNativeLogin",
                "login HTTP $code len=" + body.length + " set-cookie=" + loginCookiePairs.keys
            )
            importSetCookies(sessionStore, loginSetCookies)
            if (loginCookiePairs.isNotEmpty()) {
                runCatching { sessionStore.persist(SocialPlatform.INSTAGRAM.id) }
            }
            if (body.isBlank() || !body.trimStart().startsWith("{")) {
                val snippet = body.replace(Regex("\\s+"), " ").take(120)
                return Outcome.Failure("Giriş sunucusu beklenmeyen yanıt döndürdü (HTTP $code) $snippet".trim())
            }
            val outcome = parseResponse(body, fallbackUsername = username.trim())
            if (outcome is Outcome.Success) {
                Http.instagramUserAgent = agent
                runCatching { sessionStore.putMeta(SocialPlatform.INSTAGRAM.id, "ua", agent) }
            }
            outcome
        }.getOrElse { e ->
            SoftErrorLogger.warn("IGNativeLogin", "Giriş hatası", e)
            Outcome.Failure(e.message ?: "Ağ hatası")
        }
    }

    /** İki adımlı doğrulama kodunu gönderir. */
    fun verifyTwoFactor(
        username: String,
        password: String,
        code: String,
        identifier: String,
        sessionStore: SessionStore,
        ua: String? = null
    ): Outcome {
        val client = Http.authedClient
        val agent = ua ?: Http.MOBILE_UA
        return runCatching {
            val csrf = csrfToken(sessionStore)
            val cookieHeader = sessionStore.cookieJar().cookiesFor(SocialPlatform.INSTAGRAM.id)
                .joinToString("; ") { line ->
                    val p = line.split('\u0001')
                    if (p.size >= 4) p[2] + "=" + p[3] else ""
                }
            val encPassword = "#PWD_BROWSER:0:" + (System.currentTimeMillis() / 1000L) + ":" + password
            val form = FormBody.Builder()
                .add("username", username.trim())
                .add("enc_password", encPassword)
                .add("verificationCode", code.trim())
                .add("two_factor_identifier", identifier)
                .add("queryParams", "{}")
                .add("optIntoOneTap", "false")
                .build()
            val req = loginHeaders(csrf, agent, cookieHeader).url(LOGIN_AJAX).post(form).build()
            var setCookies: List<String> = emptyList()
            val (httpCode, body) = client.newCall(req).execute().use { resp ->
                setCookies = resp.headers("Set-Cookie")
                resp.code to resp.body?.string().orEmpty()
            }
            SoftErrorLogger.debug("IGNativeLogin", "2fa HTTP $httpCode len=" + body.length)
            val pairs = parseSetCookiePairs(setCookies)
            importSetCookies(sessionStore, setCookies)
            if (pairs.isNotEmpty()) runCatching { sessionStore.persist(SocialPlatform.INSTAGRAM.id) }
            parseResponse(body, fallbackUsername = username.trim())
        }.getOrElse { e ->
            SoftErrorLogger.warn("IGNativeLogin", "2FA hatası", e)
            Outcome.Failure(e.message ?: "Ağ hatası")
        }
    }
}
