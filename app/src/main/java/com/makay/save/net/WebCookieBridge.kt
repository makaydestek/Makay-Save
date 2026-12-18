package com.makay.save.net

import android.net.Uri
import android.webkit.CookieManager
import com.makay.save.data.model.SocialPlatform
import com.makay.save.util.SoftErrorLogger
import okhttp3.Cookie
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * WebView (gizli tarayıcı) çerezleri ile OkHttp çerez kavanozu arasında köprü.
 *
 * Gizli tarayıcıda kullanıcı hesabına giriş yaptığında oturum çerezleri [CookieManager]'da
 * yaşar. Bu sınıf, giriş sonrası bu çerezleri [MemoryCookieJar]'a kopyalar; böylece
 * HTTP ayrıştırıcıları ve indirme motoru (authedClient) oturumlu çerezleri kullanabilir.
 * Ayrıca ters yönde: OkHttp kavanozundaki çerezler WebView'a aktarılır.
 */
object WebCookieBridge {

    /** WebView çerezlerini [SessionStore] (cookie jar) içine kopyalar ve diske yazar. */
    fun syncWebViewToStore(sessionStore: SessionStore, platform: SocialPlatform): Int {
        val jar = sessionStore.cookieJar()
        var imported = 0
        origins(platform).forEach { origin ->
            val raw = runCatching { CookieManager.getInstance().getCookie(origin) }.getOrNull()
            if (!raw.isNullOrBlank()) {
                imported += importCookieHeader(jar, platform, origin, raw)
            }
        }
        if (imported > 0) {
            runCatching { sessionStore.persist(platform.id) }
            SoftErrorLogger.debug("WebCookieBridge", "${platform.id}: $imported çerez kavanoza aktarıldı")
        }
        return imported
    }

    /**
     * OkHttp kavanozundaki (diskten yüklenmiş) çerezleri WebView'a aktarır.
     * Uygulama soğuk başladığında bağlı oturumun gizli tarayıcıda da geçerli olmasını sağlar.
     */
    fun syncStoreToWebView(sessionStore: SessionStore, platform: SocialPlatform): Int {
        val jar = sessionStore.cookieJar()
        val cookieStrings = jar.cookiesFor(platform.id)
        if (cookieStrings.isEmpty()) return 0
        val cm = runCatching { CookieManager.getInstance() }.getOrNull() ?: return 0
        var applied = 0
        cookieStrings.forEach { serialized ->
            val parsed = jar.parseCookie(serialized) ?: return@forEach
            val domain = parsed.domain.removePrefix(".")
            val scheme = if (parsed.secure) "https" else "http"
            val url = "$scheme://$domain${parsed.path.ifBlank { "/" }}"
            runCatching { cm.setCookie(url, "${parsed.name}=${parsed.value}") }
            applied++
        }
        if (applied > 0) runCatching { cm.flush() }
        return applied
    }

    /** Tek bir `Cookie:` başlığı içeriğini kavanoza ekler. */
    private fun importCookieHeader(jar: MemoryCookieJar, platform: SocialPlatform, origin: String, header: String): Int {
        val url = origin.toHttpUrlOrNull() ?: return 0
        val parsed = Cookie.parseAll(url, Headers.Builder().add("Cookie", header).build())
        if (parsed.isEmpty()) return 0
        jar.importCookies(platform.id, parsed)
        return parsed.size
    }

    private fun origins(platform: SocialPlatform): List<String> {
        val base = platform.webOrigin.ifEmpty { return emptyList() }
        return listOf(base, base.replace("://www.", "://")).filter { it.startsWith("http") }.distinct()
    }

    /**
     * WebView'da platform oturumu (sessionid / ds_user_id / csrftoken gibi) çerezi var mı?
     * Çerezler kavanoza kopyalanamasa bile "bağlı" göstergesi doğru kalsın diye kullanılır.
     */
    fun hasWebSession(platform: SocialPlatform): Boolean {
        val hosts = webSessionHosts(platform)
        if (hosts.isEmpty()) return false
        return runCatching {
            val cm = CookieManager.getInstance()
            hosts.any { host ->
                val cookie = cm.getCookie("https://$host").orEmpty()
                cookie.isNotEmpty() && (
                    cookie.contains("sessionid=") ||
                        cookie.contains("ds_user_id=") ||
                        cookie.contains("csrftoken=") ||
                        cookie.contains("mid=") ||
                        cookie.contains("x-csrf-token")
                    )
            }
        }.getOrDefault(false)
    }

    /** Platformun WebView oturum çerezlerini siler (çıkış / bağlantı kaldırma). */
    fun clearWebViewSession(platform: SocialPlatform) {
        val hosts = webSessionHosts(platform)
        if (hosts.isEmpty()) return
        runCatching {
            val cm = CookieManager.getInstance()
            hosts.forEach { host ->
                listOf("sessionid", "ds_user_id", "csrftoken", "mid", "ig_did", "datr", "c_user", "xs", "auth_token", "ct0")
                    .forEach { name ->
                        runCatching { cm.setCookie("https://$host", "$name=; Max-Age=0; path=/") }
                    }
            }
            cm.flush()
        }
    }

    private fun webSessionHosts(platform: SocialPlatform): List<String> {
        val base = platform.webOrigin.ifEmpty { return emptyList() }
        val host = runCatching { android.net.Uri.parse(base).host }.getOrNull() ?: return emptyList()
        val h = host.removePrefix("www.")
        return listOf(host, h, "www.$h", "m.$h").filter { it.isNotEmpty() }.distinct()
    }

    /** Verilen URL'nin platformuna göre WebView çerezlerini kavanoza kopyalar. */
    fun syncForUrl(sessionStore: SessionStore, url: String, platform: SocialPlatform): Int {
        val count = syncWebViewToStore(sessionStore, platform)
        val host = runCatching { Uri.parse(url).host }.getOrNull() ?: return count
        val cm = runCatching { CookieManager.getInstance() }.getOrNull() ?: return count
        val raw = runCatching { cm.getCookie("https://$host") }.getOrNull().orEmpty()
        if (raw.isNotBlank()) {
            val extra = importCookieHeader(sessionStore.cookieJar(), platform, "https://$host", raw)
            if (extra > 0) runCatching { sessionStore.persist(platform.id) }
            return count + extra
        }
        return count
    }
}
