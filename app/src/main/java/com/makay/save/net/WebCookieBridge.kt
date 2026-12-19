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
        runCatching { CookieManager.getInstance().flush() }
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

    /**
     * Çerez okunacak kökenler: ana alan adının tüm varyantları (www/çıplak/m) ve `i.`
     * alt alanı. Instagram `sessionid` çerezini `.instagram.com` alan adına yazar; yalnızca
     * `www.instagram.com` sorgulamak bazı WebView sürümlerinde oturum çerezini kaçırabilir.
     */
    private fun origins(platform: SocialPlatform): List<String> {
        val base = platform.webOrigin.ifEmpty { return emptyList() }
        val hosts = webSessionHosts(platform)
        val list = mutableListOf<String>()
        hosts.forEach { h ->
            list.add("https://$h/")
            list.add("https://$h")
        }
        list.add(base)
        list.add(base.replace("://www.", "://"))
        if (base.contains("instagram.com")) {
            list.add("https://www.instagram.com/accounts/login/")
            list.add("https://i.instagram.com/")
        }
        return list.filter { it.startsWith("http") }.distinct()
    }

    /**
     * WebView'da platform oturumu (gerçek kimlik doğrulama çerezi) var mı?
     * DİKKAT: `csrftoken`/`mid`/`ig_did` gibi çerezler anonim ziyaretçiye de verilir;
     * bunlar oturum sayılırsa uygulama hesabı bağlı sanıp giriş ekranını atlar.
     * Kontrol [SessionAuthPolicy] üzerinden yapılır (yalnızca gerçek oturum çerezleri).
     */
    fun hasWebSession(platform: SocialPlatform): Boolean {
        val hosts = webSessionHosts(platform)
        if (hosts.isEmpty()) return false
        return runCatching {
            val cm = CookieManager.getInstance()
            hosts.any { host ->
                SessionAuthPolicy.hasAuthSession(platform.id, cm.getCookie("https://$host"))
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
