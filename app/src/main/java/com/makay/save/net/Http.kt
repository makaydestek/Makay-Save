package com.makay.save.net

import android.content.Context
import com.makay.save.security.SecureStorage
import com.makay.save.util.SoftErrorLogger
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Hesap oturumlarının çerezlerini platform bazında tutan CookieJar.
 * Çerezler [SessionStore] tarafından şifreli olarak diske yazılır.
 */
class MemoryCookieJar : CookieJar {

    private val store = ConcurrentHashMap<String, MutableList<Cookie>>()
    private val hostPlatform = ConcurrentHashMap<String, String>()

    fun registerHost(platformId: String, host: String) {
        val h = host.lowercase().removePrefix("www.").removePrefix(".")
        hostPlatform[h] = platformId
    }

    fun registerPlatformHosts(platformId: String, hosts: List<String>) {
        hosts.forEach { registerHost(platformId, it) }
    }

    /** Host'a göre platform id'si (alt alan adları dahil en uzun eşleşme). */
    fun platformForHost(host: String): String? {
        val h = host.lowercase()
        return hostPlatform.entries
            .filter { h == it.key || h.endsWith("." + it.key) }
            .maxByOrNull { it.key.length }
            ?.value
    }

    private fun platformFor(url: HttpUrl): String? = platformForHost(url.host)

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val platformId = platformFor(url) ?: return
        val list = store.getOrPut(platformId) { mutableListOf() }
        synchronized(list) {
            cookies.forEach { c ->
                list.removeAll { it.name == c.name && it.domain == c.domain && it.path == c.path }
                if (c.expiresAt > System.currentTimeMillis()) list.add(c)
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val platformId = platformFor(url) ?: return emptyList()
        val list = store[platformId] ?: return emptyList()
        val now = System.currentTimeMillis()
        synchronized(list) {
            list.removeAll { it.expiresAt <= now }
            return list.filter { it.matches(url) }
        }
    }

    /** Platformun tüm geçerli çerezleri (kalıcı saklama için string listesi). */
    fun cookiesFor(platformId: String): List<String> {
        val list = store[platformId] ?: return emptyList()
        val now = System.currentTimeMillis()
        synchronized(list) {
            list.removeAll { it.expiresAt <= now }
            return list.mapNotNull { cookieToString(it) }
        }
    }

    fun clearPlatform(platformId: String) {
        store.remove(platformId)
    }

    fun clearAll() {
        store.clear()
    }

    fun hasCookies(platformId: String): Boolean = cookiesFor(platformId).isNotEmpty()

    /**
     * Gerçek oturum çerezi içeriyor mu? Anonim `csrftoken`/`mid` gibi çerezler oturum
     * sayılmaz; aksi hâlde uygulama hesabı bağlı sanıp giriş ekranını atlar.
     */
    fun hasAuthCookies(platformId: String): Boolean {
        val list = store[platformId] ?: return false
        val now = System.currentTimeMillis()
        synchronized(list) {
            list.removeAll { it.expiresAt <= now }
            return list.any { SessionAuthPolicy.isAuthCookie(platformId, it.name, it.value) }
        }
    }

    /** WebView çerezleriyle eşitlemek için: cookieManager'da olan bir domain'in çerezlerini import et. */
    fun importCookies(platformId: String, cookies: List<Cookie>) {
        val list = store.getOrPut(platformId) { mutableListOf() }
        synchronized(list) {
            cookies.forEach { c ->
                list.removeAll { it.name == c.name && it.domain == c.domain && it.path == c.path }
                list.add(c)
            }
        }
    }

    private fun cookieToString(c: Cookie): String = listOf(
        c.domain, c.path, c.name, c.value, c.expiresAt.toString(), c.secure.toString(), c.httpOnly.toString()
    ).joinToString("\u0001") { it.replace("\u0001", "") }

    fun parseCookie(s: String): Cookie? {
        val parts = s.split('\u0001')
        if (parts.size < 4) return null
        val builder = Cookie.Builder()
            .domain(parts[0].removePrefix("."))
            .path(parts[1])
            .name(parts[2])
            .value(parts[3])
        parts.getOrNull(4)?.toLongOrNull()?.let { builder.expiresAt(it) }
        if (parts.getOrNull(5) == "true") builder.secure()
        if (parts.getOrNull(6) == "true") builder.httpOnly()
        return runCatching { builder.build() }.getOrNull()
    }
}

object Http {
    /** Uygulama genelinde paylaşılan OkHttp istemcisi (oturum çerezleri dahil). */
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    /** Oturum çerezli istemci (Scraper tarafından kullanılır; [SessionStore] tarafından atanır). */
    @Volatile
    var authedClient: OkHttpClient = client

    /** Instagram girişinde kullanılan UA: oturum bu parmak izine bağlı olabilir. */
    @Volatile
    var instagramUserAgent: String? = null

    const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
    const val ANDROID_APP_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/124.0.0.0 Mobile Safari/537.36"
}

/** Oturum çerezlerinin şifreli kalıcı deposu (Android Keystore). */
class SessionStore(context: Context) {

    private val appContext = context.applicationContext
    private val secure = SecureStorage(appContext)

    private val cookies = MemoryCookieJar()

    companion object {
        private const val KEY_PREFIX = "sess_cookies_"
        private const val KEY_LAST_CONNECT = "sess_last_connect_"
        private const val KEY_USERNAME = "sess_username_"
        private const val KEY_META = "sess_meta"

        @Volatile
        private var instance: SessionStore? = null

        fun get(context: Context): SessionStore =
            instance ?: synchronized(this) {
                instance ?: SessionStore(context).also { instance = it }
            }
    }

    /** Uygulama başlangıcında diskten tüm çerezleri yükler. */
    fun init() {
        val meta = secure.getString(KEY_META).split(',').filter { it.isNotEmpty() }
        meta.forEach { platformId ->
            val raw = secure.getString(KEY_PREFIX + platformId)
            if (raw.isNotEmpty()) {
                val parsed = raw.split('\n').mapNotNull { cookies.parseCookie(it) }
                if (parsed.isNotEmpty()) cookies.importCookies(platformId, parsed)
            }
        }
    }

    /** Yeni çerezleri diske yazar. */
    fun persist(platformId: String) {
        // Keystore açılamadıysa oturum çerezlerini düz metin olarak diske YAZMA.
        // (SecureStorage düz SharedPreferences'e düşer; hassas oturumlar oraya yazılmamalı.)
        if (!secure.isEncryptionAvailable) {
            com.makay.save.util.SoftErrorLogger.warn("SessionStore", "Şifreli depo yok; oturum çerezleri diske yazılmadı")
            return
        }
        val serialized = cookies.cookiesFor(platformId).joinToString("\n")
        if (serialized.isEmpty()) {
            secure.remove(KEY_PREFIX + platformId)
        } else {
            secure.saveString(KEY_PREFIX + platformId, serialized, commit = true)
        }
        val meta = secure.getString(KEY_META).split(',').filter { it.isNotEmpty() }.toMutableSet()
        if (serialized.isEmpty()) meta.remove(platformId) else meta.add(platformId)
        secure.saveString(KEY_META, meta.joinToString(","), commit = true)
        // lastConnect yalnızca gerçekten çerez varsa güncellenir; boş kavanoz "bağlı" sayılmaz.
        if (serialized.isNotEmpty()) {
            secure.saveLong(KEY_LAST_CONNECT + platformId, System.currentTimeMillis(), commit = true)
        }
    }

    fun cookieJar(): MemoryCookieJar = cookies

    fun registerPlatformHosts(platformId: String, hosts: List<String>) = cookies.registerPlatformHosts(platformId, hosts)

    fun clearPlatform(platformId: String) {
        cookies.clearPlatform(platformId)
        persist(platformId)
    }

    fun clearAll() {
        cookies.clearAll()
        val meta = secure.getString(KEY_META).split(',').filter { it.isNotEmpty() }
        meta.forEach { secure.remove(KEY_PREFIX + it) }
        secure.remove(KEY_META)
    }

    /** Gerçek oturum (kimlik doğrulama çerezi) var mı? Anonim çerezler sayılmaz. */
    fun hasSession(platformId: String): Boolean = cookies.hasAuthCookies(platformId)

    /** Cihazda şifreli depo kullanılabiliyor mu? (Keystore açılamazsa oturumlar diske yazılmaz) */
    val isEncryptionAvailable: Boolean get() = secure.isEncryptionAvailable

    fun lastConnectedAt(platformId: String): Long = secure.getLong(KEY_LAST_CONNECT + platformId, 0L)

    fun setUsername(platformId: String, username: String) {
        secure.saveString(KEY_USERNAME + platformId, username, commit = true)
    }

    fun username(platformId: String): String = secure.getString(KEY_USERNAME + platformId)

    /** Platforma özel küçük meta değeri (ör. girişte kullanılan UA). */
    fun putMeta(platformId: String, key: String, value: String) {
        secure.saveString("sess_meta_${platformId}_$key", value, commit = true)
    }

    fun meta(platformId: String, key: String): String =
        secure.getString("sess_meta_${platformId}_$key")

    /** Bir Set-Cookie / Cookie başlığını jar'a ekler. */
    fun addCookieHeader(platformId: String, url: String, cookieHeader: String) {
        val parsedUrl = runCatching { url.toHttpUrlOrNull() }.getOrNull() ?: return
        val list = Cookie.parseAll(parsedUrl, okhttp3.Headers.Builder().add("Cookie", cookieHeader).build())
        if (list.isNotEmpty()) {
            cookies.importCookies(platformId, list)
            persist(platformId)
        }
    }
}


