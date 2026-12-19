package com.makay.save.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.makay.save.data.model.LinkKind
import com.makay.save.data.model.SocialPlatform
import com.makay.save.net.Http
import com.makay.save.net.SessionStore
import com.makay.save.parser.MediaExtractorJs
import com.makay.save.util.LinkUtils
import com.makay.save.util.SoftErrorLogger
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Hesap girişi (WebView) ekranı.
 * Kullanıcı platformun gerçek giriş sayfasında kendi hesabına giriş yapar.
 * Girişten sonra oturum çerezleri [SessionStore]'a aktarılır.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebLoginScreen(
    platformId: String,
    onBack: () -> Unit,
    onLoggedIn: (platformId: String, username: String?) -> Unit,
    onGuestBrowse: (url: String) -> Unit
) {
    val platform = SocialPlatform.fromId(platformId)
    var loading by remember { mutableStateOf(true) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableStateOf(0) }

    fun collectUsername(webView: WebView, callback: (String?) -> Unit) {
        val js = "(function(){try{" +
            "var cookie=document.cookie||'';" +
            "var m=cookie.match(/ds_user_id=([^;]+)/);" +
            "var og=(document.querySelector('meta[property=\"og:title\"]')||{}).content||'';" +
            "return JSON.stringify({u:m?m[1]:'', t:og});" +
            "}catch(e){return JSON.stringify({u:'',t:''});}})()"
        webView.evaluateJavascript(js) { raw ->
            val decoded = decodeJsResult(raw)
            val title = decoded?.optString("t", "").orEmpty()
            // og:title genellikle "Instagram" veya "kullanici (@kullanici) • Instagram photos and videos" biçiminde
            val uname = Regex("""\(@([A-Za-z0-9._]+)\)""").find(title)?.groupValues?.getOrNull(1)
                ?: decoded?.optString("u", "")?.takeIf { it.isNotBlank() }
            callback(uname)
        }
    }

    BackHandler(enabled = webViewRef?.canGoBack() == true) {
        webViewRef?.goBack()
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(AppIcons.ArrowBack, contentDescription = loc("Geri", "Back"))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        "${platform.emoji} ${platform.displayName}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "Kendi hesabınızla giriş yapın",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { webViewRef?.reload() }) {
                    Icon(AppIcons.Refresh, contentDescription = loc("Yenile", "Refresh"))
                }
            }
            if (loading) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth().height(2.dp)
                )
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            settings.setSupportZoom(true)
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.userAgentString = Http.MOBILE_UA
                            settings.mediaPlaybackRequiresUserGesture = true
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    val scheme = request.url.scheme?.lowercase()
                                    return !(scheme == "http" || scheme == "https")
                                }

                                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                    loading = true
                                }

                                override fun onPageFinished(view: WebView, url: String?) {
                                    loading = false
                                    // Oturum çerezlerini kalıcı hale getir (çıkış yapılmadıysa)
                                    runCatching { CookieManager.getInstance().flush() }
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView,
                                    request: WebResourceRequest
                                ): WebResourceResponse? = null
                            }
                            webChromeClient = object : android.webkit.WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    progress = newProgress.coerceIn(0, 100)
                                }
                            }
                            loadUrl(platform.loginUrl)
                            webViewRef = this
                        }
                    },
                    update = { webViewRef = it },
                    modifier = Modifier.fillMaxSize()
                )
                if (loading) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center).size(36.dp))
                }
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(
                    "Giriş sonrası “Hazırım”a dokunun. Şifreniz uygulamada saklanmaz; oturum çerezleri cihazda şifreli tutulur.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        val wv = webViewRef
                        if (wv != null) {
                            runCatching { CookieManager.getInstance().flush() }
                            // Giriş tamamlandıysa çerezleri hemen kavanoza aktar (bağlı durumu doğru olsun)
                            runCatching {
                                val app = com.makay.save.MakaySaveApplication.instance
                                com.makay.save.net.WebCookieBridge.syncWebViewToStore(app.sessionStore, platform)
                            }
                            collectUsername(wv) { user -> onLoggedIn(platformId, user) }
                        } else {
                            onLoggedIn(platformId, null)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Hazırım, hesabım bağlandı", fontWeight = FontWeight.SemiBold)
                }
                SecondaryButton(
                    text = "Giriş gerektirmeyen bağlantıyı gizli tarayıcıda aç",
                    onClick = { onGuestBrowse(platform.webOrigin.ifEmpty { "https://www.instagram.com" }) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/**
 * Gizli tarayıcı: kullanıcı giriş yapabilir ya da herkese açık sayfada gezinebilir.
 * Sayfa yüklendiğinde JS çıkarıcı medya URL'lerini, gönderi bağlantılarını ve sonsuz kaydırma
 * sonuçlarını toplar.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebBrowseScreen(
    url: String,
    onBack: () -> Unit,
    onMediaFound: (pageUrl: String, urls: List<String>, caption: String?, username: String?) -> Unit,
    onPostsFound: (profileUrl: String, username: String?, postUrls: List<String>, hasMore: Boolean) -> Unit,
    onEmpty: (pageUrl: String) -> Unit
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var loading by remember { mutableStateOf(true) }
    var pageTitle by remember { mutableStateOf("") }
    var lastPageUrl by remember { mutableStateOf(url) }
    var jsRuns by remember { mutableStateOf(0) }
    // Bağlı platform çerezlerini WebView'a geri yükle (soğuk başlatmada giriş kaybolmasın)
    androidx.compose.runtime.LaunchedEffect(url) {
        runCatching {
            val app = com.makay.save.MakaySaveApplication.instance
            val platform = com.makay.save.util.LinkUtils.parseLink(url).platform
            if (!platform.isGeneric) {
                com.makay.save.net.WebCookieBridge.syncStoreToWebView(app.sessionStore, platform)
            }
        }
    }

    val jsExtractor = remember { MediaExtractorJs.SCRIPT }
    val nextCarouselJs = remember { MediaExtractorJs.NEXT_CAROUSEL_SCRIPT }
    val MAX_COLLECT_RETRIES = 4

    fun mediaUrlsOf(decoded: JSONObject): MutableList<String> {
        val urls = mutableListOf<String>()
        decoded.optJSONArray("media")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val u = o.optString("url")
                if (u.isNotBlank() && u !in urls) urls.add(u)
            }
        }
        return urls
    }

    /**
     * Instagram carousel gonderisinde "Sonraki" tusuna tiklayarak diger slaytlari gezer,
     * her slayttan toplanan yeni medya URL'lerini [accumulated] listesine ekler.
     * Farkli bir gonderiye gecildiyse (yol degisti) durur.
     */
    fun carouselStep(
        webView: WebView,
        basePath: String,
        accumulated: MutableList<String>,
        step: Int,
        caption: String?,
        username: String?,
        onDone: (List<String>) -> Unit
    ) {
        if (step >= 12) { onDone(accumulated); return }
        webView.evaluateJavascript(nextCarouselJs) { res ->
            if (webView !== webViewRef) return@evaluateJavascript
            val clicked = res != null && res.contains('1')
            if (!clicked) { onDone(accumulated); return@evaluateJavascript }
            webView.postDelayed({
                if (webView !== webViewRef) { onDone(accumulated); return@postDelayed }
                webView.evaluateJavascript(jsExtractor) { raw2 ->
                    if (webView !== webViewRef) return@evaluateJavascript
                    val d2 = decodeJsResult(raw2)
                    if (d2 == null) { onDone(accumulated); return@evaluateJavascript }
                    val newPath = runCatching { java.net.URI(d2.optString("pageUrl", "")).path }.getOrNull().orEmpty()
                    if (newPath.isNotBlank() && basePath.isNotBlank() && newPath != basePath) {
                        onDone(accumulated); return@evaluateJavascript
                    }
                    val fresh = mediaUrlsOf(d2).filter { it !in accumulated }
                    if (fresh.isEmpty()) {
                        onDone(accumulated)
                    } else {
                        accumulated.addAll(fresh)
                        carouselStep(webView, basePath, accumulated, step + 1, caption, username, onDone)
                    }
                }
            }, 900)
        }
    }

    fun collect(webView: WebView, attempt: Int = 0) {
        jsRuns++
        webView.evaluateJavascript(jsExtractor) { raw ->
            if (webView !== webViewRef) return@evaluateJavascript
            val decoded = decodeJsResult(raw)
            if (decoded == null) {
                SoftErrorLogger.warn("WebBrowse", "JS sonucu çözülemedi: ${raw?.take(120)}")
                return@evaluateJavascript
            }
            val pageUrl = decoded.optString("pageUrl", lastPageUrl).ifBlank { lastPageUrl }
            val link = LinkUtils.parseLink(pageUrl)
            val username = decoded.optString("username", "").ifBlank { null }
            val caption = decoded.optString("caption", "").ifBlank { decoded.optString("title", "").ifBlank { null } }
            val mediaUrls = mediaUrlsOf(decoded)
            val postUrls = mutableListOf<String>()
            decoded.optJSONArray("posts")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val u = o.optString("url")
                    if (u.isNotBlank()) postUrls.add(u)
                }
            }
            val kind = when (link.kind) {
                LinkKind.PROFILE -> "profile"
                LinkKind.POST -> "post"
                LinkKind.REEL -> "reel"
                LinkKind.VIDEO -> "video"
                LinkKind.SHORT -> "short"
                LinkKind.STORY -> "story"
                LinkKind.PIN -> "pin"
                LinkKind.HIGHLIGHT -> "highlight"
                else -> "page"
            }
            val hasMore = decoded.optBoolean("hasMore", false)
            val loginRequired = decoded.optBoolean("loginRequired", false)

            if (kind == "profile" && postUrls.isNotEmpty()) {
                onPostsFound(pageUrl, username, postUrls, hasMore)
            } else if (mediaUrls.isNotEmpty()) {
                // Instagram gonderi carousel'i: sonraki slaytlari da topla
                if (link.platform == SocialPlatform.INSTAGRAM && link.kind == LinkKind.POST) {
                    val basePath = runCatching { java.net.URI(pageUrl).path }.getOrNull().orEmpty()
                    val accumulated = mediaUrls.toMutableList()
                    carouselStep(webView, basePath, accumulated, 0, caption, username) { merged ->
                        onMediaFound(pageUrl, merged, caption, username)
                    }
                } else {
                    onMediaFound(pageUrl, mediaUrls, caption, username)
                }
            } else if (postUrls.isNotEmpty()) {
                onPostsFound(pageUrl, username, postUrls, hasMore)
            } else if (loginRequired) {
                // Giriş duvarı: tekrar denemek anlamsız, kullanıcıyı girişe yönlendir
                onEmpty(pageUrl)
            } else if (attempt < MAX_COLLECT_RETRIES) {
                // Sayfa (ör. Instagram gönderisi) geç yüklenebilir: artan bekleme ile birkaç kez dene
                val delayMs = 1500L + attempt * 800L
                webView.postDelayed({
                    if (webView === webViewRef) collect(webView, attempt + 1)
                }, delayMs)
            } else {
                onEmpty(pageUrl)
            }
        }
    }

    BackHandler(enabled = webViewRef?.canGoBack() == true) {
        webViewRef?.goBack()
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(AppIcons.ArrowBack, contentDescription = loc("Geri", "Back"))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        "Gizli Tarayıcı — ${LinkUtils.parseLink(lastPageUrl).platform.displayName}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        pageTitle.ifBlank { "Sayfa yükleniyor…" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { webViewRef?.reload() }) {
                    Icon(AppIcons.Refresh, contentDescription = loc("Yenile", "Refresh"))
                }
            }
            if (loading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            settings.userAgentString = Http.MOBILE_UA
                            settings.mediaPlaybackRequiresUserGesture = true
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    val scheme = request.url.scheme?.lowercase()
                                    return !(scheme == "http" || scheme == "https")
                                }

                                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                    loading = true
                                    if (url != null) lastPageUrl = url
                                }

                                override fun onPageFinished(view: WebView, url: String?) {
                                    loading = false
                                    if (url != null) lastPageUrl = url
                                    pageTitle = view.title.orEmpty()
                                    runCatching { CookieManager.getInstance().flush() }
                                    // Oturum çerezlerini her sayfa yüklemesinde kavanoza kopyala (hızlı giriş akışı)
                                    runCatching {
                                        val platform = LinkUtils.parseLink(url ?: lastPageUrl).platform
                                        if (!platform.isGeneric) {
                                            val app = com.makay.save.MakaySaveApplication.instance
                                            com.makay.save.net.WebCookieBridge.syncForUrl(app.sessionStore, url ?: lastPageUrl, platform)
                                        }
                                    }
                                    // DOM ve ağ istekleri tamamlansın diye gecikmeli tarama
                                    view.postDelayed({ if (view === webViewRef) collect(view) }, 1400)
                                }
                            }
                            webChromeClient = object : android.webkit.WebChromeClient() {
                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    if (!title.isNullOrBlank()) pageTitle = title
                                }
                            }
                            loadUrl(url)
                            webViewRef = this
                        }
                    },
                    update = { webViewRef = it },
                    modifier = Modifier.fillMaxSize()
                )
                if (loading) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center).size(36.dp))
                }
            }
        }
    }
}

/** evaluateJavascript sonucunu JSONObject'e çevirir (string escape'leri dahil). */
private fun decodeJsResult(raw: String?): JSONObject? {
    if (raw.isNullOrBlank() || raw == "null") return null
    return runCatching {
        val s = raw.trim()
        if (s.startsWith("\"") && s.endsWith("\"")) {
            val unescaped = JSONTokener(s).nextValue() as? String ?: s
            JSONObject(unescaped)
        } else {
            JSONObject(s)
        }
    }.getOrNull()
}

