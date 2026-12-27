package com.makay.save.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.launch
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
    onLoggedIn: (platformId: String, username: String?, verified: Boolean) -> Unit,
    onGuestBrowse: (url: String) -> Unit
) {
    val platform = SocialPlatform.fromId(platformId)
    var loading by remember { mutableStateOf(true) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableStateOf(0) }
    var verifying by remember { mutableStateOf(false) }
    var verifyError by remember { mutableStateOf<String?>(null) }
    var sessionDetected by remember { mutableStateOf(false) }
    // JS köprüsünden gelen doğrulama sonucu (fetch async olduğu için çağrı geri çağrılır)
    val verifyCallback = remember { java.util.concurrent.atomic.AtomicReference<((Boolean, String?) -> Unit)?>(null) }
    val verifyToken = remember { java.util.concurrent.atomic.AtomicInteger(0) }

    // Boş/siyah sayfa kurtarma: gerçek WebView sürümüne uygun UA denemesi + yazılımsal çizim + hata paneli
    val context = LocalContext.current
    val uiScope = androidx.compose.runtime.rememberCoroutineScope()
    val webViewVersion = remember { com.makay.save.util.WebViewInfo.currentVersionName() }
    val webViewOutdated = remember { LoginRecoveryPolicy.isOutdatedWebView(webViewVersion) }
    // WebView'ın kendi gerçek varsayılan UA'sı (motorla birebir tutarlı; sahte UA boş sayfa döndürebilir)
    val defaultUa = remember { runCatching { android.webkit.WebSettings.getDefaultUserAgent(context) }.getOrNull() }
    val uaList = remember { LoginRecoveryPolicy.userAgents(defaultUa, Http.MOBILE_UA, Http.DESKTOP_UA) }
    val diagEvents = remember { java.util.concurrent.CopyOnWriteArrayList<String>() }
    fun diag(msg: String) {
        val line = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date()) + " " + msg
        if (diagEvents.size >= 40) diagEvents.removeAt(0)
        diagEvents.add(line)
        SoftErrorLogger.debug("WebLogin", msg)
    }

    // Ekran kaydı ve ekran görüntüsü koruması: giriş ekranında FLAG_SECURE etkinleştirilir
    val activity = context as? android.app.Activity
    DisposableEffect(activity) {
        if (activity != null) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (activity != null) {
                activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
    var uaIndex by remember { mutableStateOf(0) }
    var softwareTried by remember { mutableStateOf(false) }
    var webError by remember { mutableStateOf<String?>(null) }
    var showDiag by remember { mutableStateOf(false) }
    var showNativeLogin by remember { mutableStateOf(false) }
    var nativeUser by remember { mutableStateOf("") }
    var nativePass by remember { mutableStateOf("") }
    var nativeCode by remember { mutableStateOf("") }
    var native2faId by remember { mutableStateOf<String?>(null) }
    var nativeBusy by remember { mutableStateOf(false) }
    var nativeError by remember { mutableStateOf<String?>(null) }
    var pageCheckToken by remember { mutableStateOf(0) }
    val pageLoadToken = remember { java.util.concurrent.atomic.AtomicInteger(0) }
    val pageStartedAt = remember { java.util.concurrent.atomic.AtomicLong(0L) }
    var pageStatus by remember { mutableStateOf("") }
    var showWebViewLogin by remember { mutableStateOf(platform.id != "instagram") }

    // İlk denemede gerçek WebView sürümüne uygun UA kullan (sunucu uyumlu JS paketi döndürsün)
    val initialUa = uaList.firstOrNull() ?: Http.MOBILE_UA

    /** Sayfayı sıfır verilerle, verilen UA ve çizim moduyla yeniden yükler. */
    fun reloadLogin(webView: WebView, ua: String, software: Boolean) {
        runCatching { CookieManager.getInstance().removeAllCookies(null) }
        runCatching { CookieManager.getInstance().flush() }
        runCatching { webView.clearCache(true) }
        runCatching {
            if (software) {
                webView.setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null)
            } else {
                webView.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
            }
        }
        diag("reload ua=" + ua.take(90) + " sw=" + software)
        webView.settings.userAgentString = ua
        pageCheckToken++
        pageLoadToken.incrementAndGet()
        pageStartedAt.set(System.currentTimeMillis())
        pageStatus = ""
        loading = true
        webView.loadUrl(platform.loginUrl)
    }

    /**
     * Sayfa yüklendikten sonra gerçekten içerik çizildi mi kontrol eder.
     *
     * ÖNEMLİ: Instagram giriş sayfası ağır bir React uygulamasıdır; yavaş bağlantıda birkaç
     * saniyede çizilebilir. Bu yüzden kontrol anında karar verilmez: sayfa yüklemesi
     * [LoginRecoveryPolicy.MAX_WAIT_FOR_CONTENT_MS] süresince izlenir, `readyState` tamamlanana
     * ve içerik görünene kadar beklenir. Hâlâ boşsa sıradaki UA / yazılımsal çizim denenir.
     * (Önceki sürüm 3.5 sn sonra yeniden yüklüyordu → yavaş bağlantıda sayfa hiç tamamlanmıyordu.)
     */
    fun schedulePageCheck(webView: WebView) {
        val loadToken = pageLoadToken.get()
        val token = ++pageCheckToken
        fun recoverOrWait() {
            if (webView !== webViewRef || token != pageCheckToken || loadToken != pageLoadToken.get()) return
            webView.evaluateJavascript(LoginRecoveryPolicy.PAGE_CHECK_JS) { raw ->
                if (webView !== webViewRef || token != pageCheckToken || loadToken != pageLoadToken.get()) return@evaluateJavascript
                val d = decodeJsResult(raw)
                val textLen = d?.optInt("t", -1) ?: -1
                val hasInput = d?.optBoolean("i", false) ?: false
                val hasRoot = d?.optBoolean("r", false) ?: false
                val readyState = d?.optString("rs", "") ?: ""
                val blank = d == null || LoginRecoveryPolicy.isBlankPage(textLen, hasInput, hasRoot)
                val elapsed = System.currentTimeMillis() - pageStartedAt.get()
                diag("check textLen=" + textLen + " input=" + hasInput + " root=" + hasRoot + " rs=" + readyState + " blank=" + blank + " elapsed=" + elapsed + "ms ua=" + uaIndex + " sw=" + softwareTried)
                if (!blank) {
                    webError = null
                    pageStatus = ""
                    // DOM'da içerik var: splash katmanını kaldır, teşhis için sayfa içeriğini kaydet
                    webView.evaluateJavascript(LoginRecoveryPolicy.REVEAL_JS) { }
                    webView.evaluateJavascript(LoginRecoveryPolicy.DOM_INFO_JS) { infoRaw ->
                        val info = decodeJsResult(infoRaw)
                        if (info != null) {
                            diag("dom bg=" + info.optString("bg") + " splash=" + info.optBoolean("splash") +
                                " ph=" + info.optString("ph").take(24) + " txt=" + info.optString("txt").take(140))
                        }
                    }
                    return@evaluateJavascript
                }
                // Sayfa henüz yükleniyor olabilir: süre dolana kadar bekle
                if (elapsed < LoginRecoveryPolicy.MAX_WAIT_FOR_CONTENT_MS) {
                    loading = true
                    pageStatus = com.makay.save.util.Lang.t(
                        "Giriş sayfası yükleniyor…", "Loading login page…", context
                    )
                    webView.postDelayed({
                        if (webView === webViewRef && token == pageCheckToken && loadToken == pageLoadToken.get()) {
                            recoverOrWait()
                        }
                    }, LoginRecoveryPolicy.RECHECK_DELAY_MS)
                    return@evaluateJavascript
                }
                // Süre doldu ve sayfa hâlâ boş: kurtarma denemeleri
                val next = LoginRecoveryPolicy.nextUaIndex(uaIndex, uaList.size)
                if (next != null) {
                    uaIndex = next
                    SoftErrorLogger.warn("WebLogin", "Giriş sayfası boş (UA=$uaIndex); sıradaki UA deneniyor: $next")
                    reloadLogin(webView, uaList[next], softwareTried)
                } else if (!softwareTried) {
                    softwareTried = true
                    SoftErrorLogger.warn("WebLogin", "Giriş sayfası UA denemelerinde boş; yazılımsal çizimle denenecek")
                    reloadLogin(webView, uaList.firstOrNull() ?: Http.MOBILE_UA, software = true)
                } else {
                    SoftErrorLogger.warn("WebLogin", "Giriş sayfası tüm denemelerde boş (WebView $webViewVersion)")
                    webError = com.makay.save.util.Lang.t(
                        LoginRecoveryPolicy.blankFailureMessage(webViewVersion),
                        LoginRecoveryPolicy.blankFailureMessage(webViewVersion, english = true),
                        context
                    )
                }
            }
        }
        webView.postDelayed({
            if (webView === webViewRef && token == pageCheckToken && loadToken == pageLoadToken.get()) {
                recoverOrWait()
            }
        }, LoginRecoveryPolicy.FIRST_CHECK_DELAY_MS)
    }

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

    /**
     * WebView içinden gerçek oturum kontrolü: HttpOnly `sessionid` çerezi JS'ten okunamaz,
     * bu yüzden sayfa içinden kimlik doğrulamalı bir API isteği yapılır (tarayıcı çerezleri
     * otomatik eklenir). Başarısızsa DOM'da giriş sonrası gezinme öğeleri aranır.
     * Köprü android.webkit @JavascriptInterface çağrısı ile sonucu geri döndürür.
     */
    fun verifyLogin(webView: WebView, onResult: (Boolean, String?) -> Unit) {
        if (platform.id != "instagram") {
            onResult(false, null)
            return
        }
        val token = verifyToken.incrementAndGet()
        verifyCallback.set { ok, user ->
            if (verifyToken.get() == token) onResult(ok, user)
        }
        val js = "(function(){try{" +
            "if(!window.MakayLogin){return;}" +
            "fetch('https://www.instagram.com/api/v1/accounts/current_user/?__a=1&__d=dis'," +
            "{credentials:'include',headers:{'X-IG-App-ID':'936619743392459'}})" +
            ".then(function(r){return r.text().then(function(t){return {s:r.status,t:t};});})" +
            ".then(function(x){var u='';try{var j=JSON.parse(x.t);u=(j.user&&j.user.username)||j.username||'';}catch(e){}" +
            "window.MakayLogin.done(x.s===200&&!!u,u);})" +
            ".catch(function(){var ok=false;" +
            "try{ok=!!(!document.querySelector('input[type=password]')&&document.querySelector('a[href*=\"/direct/inbox\"],a[href*=\"/explore/\"],svg[aria-label=Home]'));}catch(e){}" +
            "window.MakayLogin.done(ok,'');});" +
            "}catch(e){try{window.MakayLogin.done(false,'');}catch(_){}}})()"
        webView.evaluateJavascript(js) { }
        // Yanıt gelmezse 4 sn sonra başarısız say
        webView.postDelayed({
            val cb = verifyCallback.getAndSet(null)
            if (cb != null && verifyToken.get() == token) cb(false, null)
        }, 4000)
    }

    if (platform.id == "instagram" && !showWebViewLogin) {
        InstagramLoginForm(
            platform = platform,
            context = context,
            onBack = onBack,
            onShowWebView = { showWebViewLogin = true },
            onGuestBrowse = { onGuestBrowse(platform.webOrigin.ifEmpty { "https://www.instagram.com" }) },
            onLoggedIn = { username, verified -> onLoggedIn(platformId, username, verified) }
        )
        return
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
                        tr("Kendi hesabınızla giriş yapın"),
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
                            settings.javaScriptCanOpenWindowsAutomatically = true
                            settings.setSupportMultipleWindows(false)
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            // Google Şifreler / sistem autofill önerileri giriş formuna gelsin
                            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_YES
                            // Gerçek WebView sürümüne uygun UA: sunucu uyumlu JS paketi döndürsün
                            settings.userAgentString = initialUa
                            settings.mediaPlaybackRequiresUserGesture = true
                            // Siyah zemin yerine beyaz: sayfa çizilmezse bile arayüz ayırt edilebilsin
                            setBackgroundColor(android.graphics.Color.WHITE)
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            disableForceDark()
                            attachDownloadHandler(this, ctx)
                            // Giriş sonrası oturumu JS ile doğrulamak için köprü (yalnızca bu ekranda)
                            addJavascriptInterface(object {
                                @JavascriptInterface
                                fun done(ok: Boolean, user: String?) {
                                    val cb = verifyCallback.getAndSet(null)
                                    post { cb?.invoke(ok, user?.takeIf { it.isNotBlank() }) }
                                }
                            }, "MakayLogin")
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    val scheme = request.url.scheme?.lowercase()
                                    return !(scheme == "http" || scheme == "https")
                                }

                                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                    loading = true
                                    pageLoadToken.incrementAndGet()
                                    pageStartedAt.set(System.currentTimeMillis())
                                    diag("start " + (url ?: "").take(90))
                                    webError = null
                                }

                                override fun onPageFinished(view: WebView, url: String?) {
                                    loading = false
                                    diag("finish " + (url ?: "").take(90) + " title=" + (view.title ?: "").take(40))
                                    // Oturum çerezlerini kalıcı hale getir (çıkış yapılmadıysa)
                                    runCatching { CookieManager.getInstance().flush() }
                                    // Her sayfa yüklemesinde çerezleri kavanoza aktar ve oturum göstergesini güncelle
                                    runCatching {
                                        val app = com.makay.save.MakaySaveApplication.instance
                                        com.makay.save.net.WebCookieBridge.syncWebViewToStore(app.sessionStore, platform)
                                        sessionDetected = app.sessionStore.hasSession(platformId) ||
                                            com.makay.save.net.WebCookieBridge.hasWebSession(platform)
                                    }
                                    // Sayfa siyah/boş kaldıysa sıradaki UA ile yeniden dene
                                    schedulePageCheck(view)
                                }

                                override fun onReceivedError(
                                    view: WebView,
                                    request: WebResourceRequest,
                                    error: android.webkit.WebResourceError
                                ) {
                                    if (request.isForMainFrame) {
                                        loading = false
                                        diag("ERROR main " + error.errorCode + " " + error.description)
                                        SoftErrorLogger.warn(
                                            "WebLogin",
                                            "WebView ana çerçeve hatası: ${error.errorCode} ${error.description}"
                                        )
                                        webError = com.makay.save.util.Lang.t("Giriş sayfası yüklenemedi: ${error.description}", "Login page failed to load: ${error.description}", context)
                                    }
                                }

                                override fun onReceivedHttpError(
                                    view: WebView,
                                    request: WebResourceRequest,
                                    errorResponse: WebResourceResponse
                                ) {
                                    if (request.isForMainFrame && errorResponse.statusCode >= 400) {
                                        diag("HTTP " + errorResponse.statusCode + " " + request.url.toString().take(80))
                                        SoftErrorLogger.warn(
                                            "WebLogin",
                                            "WebView HTTP ${errorResponse.statusCode} ${request.url}"
                                        )
                                        webError = com.makay.save.util.Lang.t("Giriş sayfası sunucusu yanıt vermedi (HTTP ${errorResponse.statusCode})", "Login server did not respond (HTTP ${errorResponse.statusCode})", context)
                                    }
                                }

                                override fun onRenderProcessGone(view: WebView?, detail: android.webkit.RenderProcessGoneDetail?): Boolean {
                                    diag("RENDER_CRASH didCrash=" + detail?.didCrash())
                                    SoftErrorLogger.warn("WebLogin", "WebView işlemi çöktü (didCrash=${detail?.didCrash()})")
                                    webError = com.makay.save.util.Lang.t("Tarayıcı bileşeni çöktü. Tekrar deneyin.", "Browser component crashed. Try again.", context)
                                    return true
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

                                override fun onConsoleMessage(msg: android.webkit.ConsoleMessage?): Boolean {
                                    if (msg != null && msg.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR) {
                                        diag("JSERR " + (msg.message() ?: "").take(120))
                                        SoftErrorLogger.warn("WebLogin", "JS konsol hatası: ${msg.message()?.take(160)}")
                                    }
                                    return true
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
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(Modifier.size(36.dp))
                        if (pageStatus.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                pageStatus,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (webError != null) {
                    RoundedCard(
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                loc("Giriş sayfası açılamadı", "Login page could not be opened"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                webError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (webViewOutdated) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    loc("Android System WebView sürümünüz çok eski. Play Store'dan \"Android System WebView\" ve \"Chrome\" uygulamalarını güncelleyin; giriş sayfası açılacaktır.", "Your Android System WebView is very old. Update \"Android System WebView\" and \"Chrome\" from Play Store; the login page will open."),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Spacer(Modifier.height(6.dp))
                                SecondaryButton(
                                    text = loc("WebView'ı güncelle", "Update WebView"),
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                android.content.Intent(
                                                    android.content.Intent.ACTION_VIEW,
                                                    android.net.Uri.parse("market://details?id=com.google.android.webview")
                                                )
                                            )
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            PrimaryButton(
                                text = tr("Tekrar dene"),
                                onClick = {
                                    uaIndex = 0
                                    softwareTried = false
                                    webError = null
                                    val wv = webViewRef
                                    if (wv != null) {
                                        reloadLogin(wv, uaList.firstOrNull() ?: Http.MOBILE_UA, software = false)
                                    } else {
                                        loading = true
                                    }
                                }
                            )
                            Spacer(Modifier.height(8.dp))
                            SecondaryButton(
                                text = loc("Tarayıcıda aç", "Open in browser"),
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            android.content.Intent(
                                                android.content.Intent.ACTION_VIEW,
                                                android.net.Uri.parse(platform.loginUrl)
                                            )
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                if (webViewOutdated && webError == null) {
                    Text(
                        loc("Android System WebView sürümünüz çok eski. Giriş sayfası açılmazsa Play Store'dan güncelleyin.", "Your Android System WebView is very old. If the login page does not open, update it from Play Store."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.height(4.dp))
                }
                Text(
                    tr("Giriş sonrası “Hazırım”a dokunun. Şifreniz uygulamada saklanmaz; oturum çerezleri cihazda şifreli tutulur."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // Tanılama: cihazdaki WebView sürümü + canlı olay günlüğü (dokununca açılır)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "WebView: " + (webViewVersion ?: "bilinmiyor"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { showDiag = true }) {
                        Text(
                            loc("Teşhis", "Diagnostics"),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
                if (sessionDetected) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tr("Oturum algılandı ✓"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                verifyError?.let { err ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    enabled = !verifying,
                    onClick = {
                        val wv = webViewRef
                        if (wv == null) {
                            onLoggedIn(platformId, null, false)
                            return@Button
                        }
                        verifying = true
                        verifyError = null
                        runCatching { CookieManager.getInstance().flush() }
                        // Giriş tamamlandıysa çerezleri hemen kavanoza aktar (bağlı durumu doğru olsun)
                        runCatching {
                            val app = com.makay.save.MakaySaveApplication.instance
                            com.makay.save.net.WebCookieBridge.syncWebViewToStore(app.sessionStore, platform)
                        }
                        fun finish(verified: Boolean, verifiedUser: String?) {
                            // Doğrulama sonrası çerezleri bir kez daha senkronla (gecikmeli yazılmış olabilir)
                            runCatching {
                                val app = com.makay.save.MakaySaveApplication.instance
                                com.makay.save.net.WebCookieBridge.syncWebViewToStore(app.sessionStore, platform)
                            }
                            val app = com.makay.save.MakaySaveApplication.instance
                            val linked = app.sessionStore.hasSession(platformId) ||
                                com.makay.save.net.WebCookieBridge.hasWebSession(platform) ||
                                verified
                            if (linked) {
                                collectUsername(wv) { detected ->
                                    verifying = false
                                    onLoggedIn(platformId, verifiedUser ?: detected, verified)
                                }
                            } else {
                                verifying = false
                                verifyError = tr("Giriş algılanamadı. Lütfen kullanıcı adı ve şifrenizle girişin tamamlandığından emin olup tekrar deneyin.")
                            }
                        }
                        // Önce çerezlerden oturum var mı? Yoksa WebView içinden JS ile doğrula (HttpOnly çerez)
                        val app = com.makay.save.MakaySaveApplication.instance
                        val cookieLinked = app.sessionStore.hasSession(platformId) ||
                            com.makay.save.net.WebCookieBridge.hasWebSession(platform)
                        if (cookieLinked) {
                            finish(true, null)
                        } else {
                            verifyLogin(wv) { ok, user -> finish(ok, user) }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (verifying) loc("Oturum kontrol ediliyor…", "Checking session…") else tr("Hazırım, hesabım bağlandı"), fontWeight = FontWeight.SemiBold)
                }
                SecondaryButton(
                    text = tr("Giriş gerektirmeyen bağlantıyı gizli tarayıcıda aç"),
                    onClick = { onGuestBrowse(platform.webOrigin.ifEmpty { "https://www.instagram.com" }) },
                    modifier = Modifier.fillMaxWidth()
                )
                if (platform.id == "instagram") {
                    Spacer(Modifier.height(6.dp))
                    SecondaryButton(
                        text = loc("Kullanıcı adı ve şifre ile giriş", "Sign in with username and password"),
                        onClick = {
                            nativeError = null
                            nativeCode = ""
                            native2faId = null
                            showNativeLogin = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    if (showNativeLogin) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { if (!nativeBusy) showNativeLogin = false },
            title = { Text(loc("Instagram girişi", "Instagram sign in")) },
            text = {
                Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    Text(
                        loc("WebView sayfası açılmazsa buradan giriş yapabilirsiniz. Şifreniz cihazda saklanmaz.", "If the WebView page does not open, sign in here. Your password is not stored on this device."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val pageDomain = runCatching { android.net.Uri.parse(platform.webOrigin).host }.getOrNull()
                        ?.removePrefix("www.")
                    if (native2faId == null) {
                        AutofillField(
                            value = nativeUser,
                            onValueChange = { nativeUser = it },
                            hint = loc("Kullanıcı adı", "Username"),
                            autofillHints = arrayOf(
                                android.view.View.AUTOFILL_HINT_USERNAME,
                                android.view.View.AUTOFILL_HINT_EMAIL_ADDRESS
                            ),
                            webDomain = pageDomain
                        )
                        AutofillField(
                            value = nativePass,
                            onValueChange = { nativePass = it },
                            hint = tr("Şifre"),
                            password = true,
                            autofillHints = arrayOf(android.view.View.AUTOFILL_HINT_PASSWORD),
                            webDomain = pageDomain
                        )
                    } else {
                        AutofillField(
                            value = nativeCode,
                            onValueChange = { nativeCode = it },
                            hint = loc("Doğrulama kodu", "Verification code"),
                            number = true,
                            autofillHints = emptyArray(),
                            webDomain = pageDomain
                        )
                    }
                    nativeError?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !nativeBusy && (if (native2faId == null) nativeUser.isNotBlank() && nativePass.isNotBlank() else nativeCode.isNotBlank()),
                    onClick = {
                        if (nativeBusy) return@TextButton
                        nativeBusy = true
                        nativeError = null
                        uiScope.launch {
                            val store = com.makay.save.MakaySaveApplication.instance.sessionStore
                            val ua = runCatching { android.webkit.WebSettings.getDefaultUserAgent(context) }.getOrNull()
                            val twoFa = native2faId
                            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                if (twoFa == null) {
                                    com.makay.save.net.InstagramNativeLogin.login(nativeUser, nativePass, store, ua)
                                } else {
                                    com.makay.save.net.InstagramNativeLogin.verifyTwoFactor(nativeUser, nativePass, nativeCode, twoFa, store, ua)
                                }
                            }
                            when (result) {
                                is com.makay.save.net.InstagramNativeLogin.Outcome.Success -> {
                                    runCatching { store.persist(platformId) }
                                    diag("nativelogin success user=" + result.username + " hasSession=" + store.hasSession(platformId))
                                    nativeBusy = false
                                    showNativeLogin = false
                                    onLoggedIn(platformId, result.username, true)
                                }
                                is com.makay.save.net.InstagramNativeLogin.Outcome.TwoFactor -> {
                                    diag("nativelogin 2fa gerekli")
                                    native2faId = result.identifier
                                    nativeBusy = false
                                    nativeError = com.makay.save.util.Lang.t("İki adımlı doğrulama kodu gerekli", "Two-factor verification code required", context)
                                }
                                is com.makay.save.net.InstagramNativeLogin.Outcome.Challenge -> {
                                    nativeBusy = false
                                    diag("nativelogin challenge " + result.url.take(70))
                                    nativeError = com.makay.save.util.Lang.t("Güvenlik doğrulaması gerekiyor. Tarayıcıda açın: ", "Security verification required. Open in browser: ", context) + result.url
                                }
                                is com.makay.save.net.InstagramNativeLogin.Outcome.Failure -> {
                                    nativeBusy = false
                                    diag("nativelogin fail " + result.message.take(80))
                                    nativeError = result.message
                                }
                            }
                        }
                    }
                ) {
                    Text(if (nativeBusy) loc("Giriş yapılıyor…", "Signing in…") else loc("Giriş yap", "Sign in"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showNativeLogin = false }, enabled = !nativeBusy) {
                    Text(tr("İptal"))
                }
            }
        )
    }

    if (showDiag) {
        val diagText = buildString {
            appendLine("WebView: " + (webViewVersion ?: "bilinmiyor"))
            appendLine("UA0: " + (uaList.firstOrNull() ?: "-"))
            appendLine("uaIndex: " + uaIndex + " software: " + softwareTried)
            appendLine("loading: " + loading + " error: " + (webError ?: "-"))
            appendLine("status: " + pageStatus)
            appendLine("--- olaylar ---")
            diagEvents.forEach { appendLine(it) }
        }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showDiag = false },
            title = { Text(loc("Giriş tanılaması", "Login diagnostics")) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(androidx.compose.foundation.rememberScrollState())
                ) {
                    Text(diagText, style = MaterialTheme.typography.labelSmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    runCatching {
                        context.startActivity(
                            com.makay.save.util.SupportBundle.shareIntent(
                                context,
                                com.makay.save.util.SupportBundle.build(context, diagText)
                            )
                        )
                    }
                }) { Text(loc("Paylaş", "Share")) }
            },
            dismissButton = {
                TextButton(onClick = { showDiag = false }) { Text(tr("Kapat")) }
            }
        )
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
                        loc("Gizli Tarayıcı — ${LinkUtils.parseLink(lastPageUrl).platform.displayName}", "Private Browser — ${LinkUtils.parseLink(lastPageUrl).platform.displayName}"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        pageTitle.ifBlank { tr("Sayfa yükleniyor…") },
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
                            disableForceDark()
                            attachDownloadHandler(this, ctx)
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

/**
 * WebView'da zorunlu koyu tema (force dark / algorithmic darkening) dönüşümünü kapatır.
 * Uygulama koyu temadayken Android 13+ WebView, sitenin renklerini kendiliğinden karartır;
 * Instagram'ın kendi koyu CSS'iyle birleşince "siyah üzerine siyah" → tamamen siyah ekran oluşur.
 * Giriş / gizli tarayıcı / profil WebView'larında çağrılır.
 */
@Suppress("DEPRECATION")
internal fun WebView.disableForceDark() {
    runCatching {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            settings.isAlgorithmicDarkeningAllowed = false
        } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            settings.forceDark = WebSettings.FORCE_DARK_OFF
        }
    }
}

/**
 * WebView içinde bir bağlantıya tıklanıp indirme başlatılırsa (Content-Disposition / octet-stream)
 * sessiz kalmaması için bağlantıyı sistem tarayıcısına devreder.
 */
internal fun attachDownloadHandler(webView: WebView, context: android.content.Context) {
    webView.setDownloadListener { url, _, _, _, _ ->
        if (url.isNullOrBlank()) return@setDownloadListener
        if (!url.startsWith("http", ignoreCase = true)) return@setDownloadListener
        runCatching {
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
        AppNotice.show(com.makay.save.util.Lang.t(
            "İndirme bağlantısı tarayıcıda açıldı", "Download link opened in browser", context
        ))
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



/**
 * Google Şifreler / sistem autofill önerileriyle çalışan giriş alanı.
 * Compose 1.7'nin ContentType API'si internal olduğu için Android EditText'in
 * setAutofillHints mekanizması kullanılır (autofill servisi alana dokununca öneri gösterir).
 */
@Composable
private fun AutofillField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    autofillHints: Array<String>,
    password: Boolean = false,
    number: Boolean = false,
    autofillTick: Int = 0,
    webDomain: String? = null
) {
    val context = LocalContext.current
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    var lastTick by remember { mutableStateOf(autofillTick) }
    AndroidView(
        factory = { ctx ->
            WebDomainEditText(ctx).apply {
                this.webDomain = webDomain
                this.hint = hint
                inputType = when {
                    password -> android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                    number -> android.text.InputType.TYPE_CLASS_NUMBER
                    else -> android.text.InputType.TYPE_CLASS_TEXT
                }
                setAutofillHints(*autofillHints)
                importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_YES
                isSingleLine = true
                setText(value)
                setTextColor(if (dark) android.graphics.Color.WHITE else android.graphics.Color.BLACK)
                setHintTextColor(android.graphics.Color.GRAY)
                addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                        val next = s?.toString().orEmpty()
                        if (next != value) onValueChange(next)
                    }
                    override fun afterTextChanged(s: android.text.Editable?) {}
                })
            }
        },
        update = { edit ->
            if (edit.text.toString() != value) {
                edit.setText(value)
                edit.setSelection(value.length)
            }
            edit.hint = hint
            (edit as? WebDomainEditText)?.webDomain = webDomain
            if (autofillTick != lastTick) {
                lastTick = autofillTick
                runCatching {
                    edit.requestFocus()
                    val am = edit.context.getSystemService(android.view.autofill.AutofillManager::class.java)
                    am?.requestAutofill(edit)
                }
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    )
}

/**
 * Instagram için sade, kullanıcı odaklı yerel giriş ekranı.
 * WebView'ın Instagram giriş sayfasını çizemediği cihazlarda (siyah ekran) doğrudan çalışır;
 * alanlar Google Şifreler / sistem autofill'e uygundur, tek dokunuşla öneri çağrılabilir.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun InstagramLoginForm(
    platform: SocialPlatform,
    context: android.content.Context,
    onBack: () -> Unit,
    onShowWebView: () -> Unit,
    onGuestBrowse: () -> Unit,
    onLoggedIn: (username: String?, verified: Boolean) -> Unit
) {
    val prefs = remember { context.getSharedPreferences("ui_state", android.content.Context.MODE_PRIVATE) }
    var username by remember { mutableStateOf(prefs.getString("last_login_username", "").orEmpty()) }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var twoFaId by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var userTick by remember { mutableStateOf(0) }
    var showDiagDialog by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    fun submit() {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            val store = com.makay.save.MakaySaveApplication.instance.sessionStore
            val ua = runCatching { android.webkit.WebSettings.getDefaultUserAgent(context) }.getOrNull()
            val id = twoFaId
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                if (id == null) {
                    com.makay.save.net.InstagramNativeLogin.login(username, password, store, ua)
                } else {
                    com.makay.save.net.InstagramNativeLogin.verifyTwoFactor(username, password, code, id, store, ua)
                }
            }
            when (result) {
                is com.makay.save.net.InstagramNativeLogin.Outcome.Success -> {
                    runCatching { prefs.edit().putString("last_login_username", result.username).apply() }
                    busy = false
                    onLoggedIn(result.username, true)
                }
                is com.makay.save.net.InstagramNativeLogin.Outcome.TwoFactor -> {
                    twoFaId = result.identifier
                    busy = false
                    error = com.makay.save.util.Lang.t("İki adımlı doğrulama kodu gerekli", "Two-factor verification code required", context)
                }
                is com.makay.save.net.InstagramNativeLogin.Outcome.Challenge -> {
                    busy = false
                    error = com.makay.save.util.Lang.t("Güvenlik doğrulaması gerekiyor. Tarayıcıda açın: ", "Security verification required. Open in browser: ", context) + result.url
                }
                is com.makay.save.net.InstagramNativeLogin.Outcome.Failure -> {
                    busy = false
                    error = result.message
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(AppIcons.ArrowBack, contentDescription = loc("Geri", "Back"))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    platform.emoji + " " + platform.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    loc("Kendi hesabınızla giriş yapın", "Sign in with your own account"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = { showDiagDialog = true }) {
                Text(loc("Teşhis", "Diagnostics"), style = MaterialTheme.typography.labelMedium)
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
        ) {
            Text(
                loc("Instagram hesabınızla giriş yapın", "Sign in with your Instagram account"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            if (twoFaId == null) {
                AutofillField(
                    value = username,
                    onValueChange = { username = it },
                    hint = loc("Kullanıcı adı", "Username"),
                    autofillHints = arrayOf(
                        android.view.View.AUTOFILL_HINT_USERNAME,
                        android.view.View.AUTOFILL_HINT_EMAIL_ADDRESS
                    ),
                    autofillTick = userTick,
                    webDomain = "instagram.com"
                )
                AutofillField(
                    value = password,
                    onValueChange = { password = it },
                    hint = tr("Şifre"),
                    password = true,
                    autofillHints = arrayOf(android.view.View.AUTOFILL_HINT_PASSWORD),
                    webDomain = "instagram.com"
                )
                SecondaryButton(
                    text = loc("Google Şifreler'den doldur", "Fill from Google Password Manager"),
                    icon = AppIcons.Lock,
                    onClick = { userTick++ },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                AutofillField(
                    value = code,
                    onValueChange = { code = it },
                    hint = loc("Doğrulama kodu", "Verification code"),
                    number = true,
                    autofillHints = arrayOf("smsOTPCode", "one-time-code"),
                    webDomain = "instagram.com"
                )
            }
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(2.dp))
            PrimaryButton(
                text = if (busy) loc("Giriş yapılıyor…", "Signing in…") else loc("Giriş yap", "Sign in"),
                loading = busy,
                enabled = if (twoFaId == null) username.isNotBlank() && password.isNotBlank() else code.isNotBlank(),
                onClick = { submit() }
            )
            Text(
                loc("Şifreniz cihazda saklanmaz; oturum çerezleri Android Keystore ile şifreli tutulur.", "Your password is not stored; session cookies are kept encrypted with Android Keystore."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            SecondaryButton(
                text = loc("WebView ile giriş dene", "Try login with WebView"),
                icon = AppIcons.Public,
                onClick = onShowWebView,
                modifier = Modifier.fillMaxWidth()
            )
            SecondaryButton(
                text = loc("Giriş gerektirmeyen bağlantıyı gizli tarayıcıda aç", "Open a public link in the private browser"),
                onClick = onGuestBrowse,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (showDiagDialog) {
        DiagnosticsDialog(onDismiss = { showDiagDialog = false })
    }
}


/**
 * Autofill framework'e alanın ait olduğu web alan adını (ör. instagram.com) bildiren EditText.
 * Google Şifreler bu sayede uygulama içindeki alanı ilgili sitenin kayıtlı hesabıyla
 * eşleştirir ve doğru platformun kullanıcı adı/şifresini önerir (Gmail/WhatsApp karışmaz).
 */
private class WebDomainEditText(context: android.content.Context) : android.widget.EditText(context) {
    var webDomain: String? = null

    override fun onProvideAutofillStructure(structure: android.view.ViewStructure, flags: Int) {
        super.onProvideAutofillStructure(structure, flags)
        applyWebDomain(structure)
    }

    override fun onProvideAutofillVirtualStructure(structure: android.view.ViewStructure, flags: Int) {
        super.onProvideAutofillVirtualStructure(structure, flags)
        applyWebDomain(structure)
    }

    private fun applyWebDomain(structure: android.view.ViewStructure) {
        val domain = webDomain?.trim()?.takeIf { it.isNotEmpty() } ?: return
        runCatching { structure.setWebDomain(domain) }
    }
}
