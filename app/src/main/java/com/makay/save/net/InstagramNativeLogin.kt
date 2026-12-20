package com.makay.save.net

import com.google.gson.JsonParser
import com.makay.save.data.model.SocialPlatform
import com.makay.save.util.SoftErrorLogger
import okhttp3.FormBody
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
 *   kaydedilir; çağıran taraf `sessionStore.persist("instagram")` çağırır.
 * - İki adımlı doğrulama (2FA) ve güvenlik doğrulaması (challenge/checkpoint) sonuçları
 *   ayrı dönüş tipleriyle bildirilir.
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
            val user = str("user") ?: fallbackUsername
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

    private fun csrfToken(sessionStore: SessionStore): String {
        val serialized = sessionStore.cookieJar().cookiesFor(SocialPlatform.INSTAGRAM.id)
        for (line in serialized) {
            val parts = line.split('\u0001')
            if (parts.size >= 4 && parts[2] == "csrftoken") return parts[3]
        }
        return ""
    }

    private fun loginHeaders(csrf: String, ua: String): Request.Builder =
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

    /**
     * Kullanıcı adı ve şifre ile giriş dener. Ağ çağrısı yapar — IO thread'inde çağrılmalıdır.
     * Çerezler otomatik olarak [SessionStore] kavanozuna yazılır (authedClient CookieJar).
     */
    fun login(username: String, password: String, sessionStore: SessionStore, ua: String? = null): Outcome {
        val client = Http.authedClient
        val agent = ua ?: Http.MOBILE_UA
        return runCatching {
            // 1) Giriş sayfasını çek: csrftoken + oturum çerezleri oluşsun
            val pageReq = Request.Builder().url(LOGIN_PAGE)
                .header("User-Agent", agent)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .build()
            client.newCall(pageReq).execute().use { it.body?.string() }
            val csrf = csrfToken(sessionStore)
            if (csrf.isBlank()) {
                SoftErrorLogger.warn("IGNativeLogin", "csrftoken alınamadı")
                return Outcome.Failure("Bağlantı kurulamadı (çerez alınamadı). İnternetinizi kontrol edin")
            }
            // 2) Giriş isteği
            val encPassword = "#PWD_BROWSER:0:" + (System.currentTimeMillis() / 1000L) + ":" + password
            val form = FormBody.Builder()
                .add("username", username.trim())
                .add("enc_password", encPassword)
                .add("queryParams", "{}")
                .add("optIntoOneTap", "false")
                .build()
            val req = loginHeaders(csrf, agent).url(LOGIN_AJAX).post(form).build()
            val body = client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                SoftErrorLogger.debug("IGNativeLogin", "login HTTP ${resp.code}")
                text
            }
            parseResponse(body, fallbackUsername = username.trim())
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
            val encPassword = "#PWD_BROWSER:0:" + (System.currentTimeMillis() / 1000L) + ":" + password
            val form = FormBody.Builder()
                .add("username", username.trim())
                .add("enc_password", encPassword)
                .add("verificationCode", code.trim())
                .add("two_factor_identifier", identifier)
                .add("queryParams", "{}")
                .add("optIntoOneTap", "false")
                .build()
            val req = loginHeaders(csrf, agent).url(LOGIN_AJAX).post(form).build()
            val body = client.newCall(req).execute().use { it.body?.string().orEmpty() }
            parseResponse(body, fallbackUsername = username.trim())
        }.getOrElse { e ->
            SoftErrorLogger.warn("IGNativeLogin", "2FA hatası", e)
            Outcome.Failure(e.message ?: "Ağ hatası")
        }
    }
}
