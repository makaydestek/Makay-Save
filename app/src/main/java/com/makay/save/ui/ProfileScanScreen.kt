package com.makay.save.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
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
import com.makay.save.net.Http
import com.makay.save.parser.MediaExtractorJs
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Locale

/**
 * Profil tarama ekranı: profil sayfasını yükler, sayfa içinde otomatik aşağı kaydırma yaparak
 * sonsuz kaydırmayı tetikler ve DOM'daki gönderi/Reels bağlantılarını toplar.
 * "Tamamla" denildiğinde biriken tüm bağlantılar sonuç ekranına aktarılır.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ProfileScanScreen(
    url: String,
    platformId: String,
    onBack: () -> Unit,
    onDone: (profileUrl: String, username: String?, postUrls: List<String>) -> Unit
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var loading by remember { mutableStateOf(true) }
    var progress by remember { mutableStateOf(0) }
    var pageTitle by remember { mutableStateOf("") }
    var scrollStep by remember { mutableStateOf(0) }
    var foundCount by remember { mutableStateOf(0) }
    val collected = remember { LinkedHashSet<String>() }
    var username by remember { mutableStateOf<String?>(null) }
    val finished = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    var stagnantSteps by remember { mutableStateOf(0) }
    val maxScrollSteps = com.makay.save.util.ProfileScanPolicy.MAX_SCROLL_STEPS

    fun collectOnce(webView: WebView, onFinished: () -> Unit) {
        webView.evaluateJavascript(MediaExtractorJs.SCRIPT) { raw ->
            val decoded = decodeJsResult(raw)
            if (decoded != null) {
                val posts = decoded.optJSONArray("posts")
                if (posts != null) {
                    for (i in 0 until posts.length()) {
                        val o = posts.optJSONObject(i) ?: continue
                        val u = o.optString("url")
                        if (u.isNotBlank()) collected.add(u)
                    }
                }
                val u = decoded.optString("username", "")
                if (u.isNotBlank() && username.isNullOrBlank()) username = u
                foundCount = collected.size
            }
            onFinished()
        }
    }

    fun scrollAndCollect(webView: WebView, step: Int) {
        if (!com.makay.save.util.ProfileScanPolicy.shouldContinue(step, stagnantSteps, foundCount)) return
        webView.postDelayed({
            if (webView !== webViewRef) return@postDelayed
            webView.evaluateJavascript(
                "(function(){window.scrollTo(0, Math.max(document.body.scrollHeight, document.documentElement.scrollHeight));" +
                    "return JSON.stringify({h:Math.max(document.body.scrollHeight, document.documentElement.scrollHeight), y:window.pageYOffset});})()"
            ) { }
            webView.postDelayed({
                val before = collected.size
                collectOnce(webView) {
                    if (webView !== webViewRef) return@collectOnce
                    val after = collected.size
                    stagnantSteps = com.makay.save.util.ProfileScanPolicy.nextStagnant(stagnantSteps, before, after)
                    scrollStep = step + 1
                    if (com.makay.save.util.ProfileScanPolicy.shouldContinue(step + 1, stagnantSteps, foundCount)) {
                        scrollAndCollect(webView, step + 1)
                    }
                }
            }, 900)
        }, 700)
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
                        tr("Profil Taranıyor"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    val stopReason = com.makay.save.util.ProfileScanPolicy.stopReason(scrollStep, stagnantSteps, foundCount)
                    Text(
                        if (stopReason != null) loc("$stopReason — $foundCount gönderi bulundu", "Done — $foundCount posts found")
                        else loc("Aşağı kaydırılıyor — $foundCount gönderi bulundu ($scrollStep/$maxScrollSteps)", "Scrolling — $foundCount posts found ($scrollStep/$maxScrollSteps)"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { webViewRef?.reload(); scrollStep = 0; stagnantSteps = 0 }) {
                    Icon(AppIcons.Refresh, contentDescription = loc("Yenile", "Refresh"))
                }
            }
            if (loading) {
                LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp))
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
                                }

                                override fun onPageFinished(view: WebView, url: String?) {
                                    loading = false
                                    pageTitle = view.title.orEmpty()
                                    runCatching { CookieManager.getInstance().flush() }
                                    // İlk tarama ve otomatik kaydırma
                                    if (!finished.get() && scrollStep == 0) {
                                        view.postDelayed({
                                            if (view === webViewRef) {
                                                collectOnce(view) {
                                                    scrollStep = 1
                                                    scrollAndCollect(view, 1)
                                                }
                                            }
                                        }, 1500)
                                    }
                                }
                            }
                            webChromeClient = object : android.webkit.WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    progress = newProgress.coerceIn(0, 100)
                                }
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
                if (loading) CircularProgressIndicator(Modifier.align(Alignment.Center).size(36.dp))
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(
                    tr("Kaydırma tamamlandığında “Tamamla”ya dokunun. Bulunan gönderiler sonuç ekranına aktarılır."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        finished.set(true)
                        onDone(url, username, collected.toList())
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    enabled = collected.isNotEmpty()
                ) {
                    Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(loc("Tamamla ($foundCount gönderi)", "Finish ($foundCount posts)"), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private fun decodeJsResult(raw: String?): JSONObject? {
    if (raw.isNullOrBlank() || raw == "null") return null
    return runCatching {
        val s = raw.trim()
        if (s.startsWith("\"") && s.endsWith("\"")) {
            val unescaped = JSONTokener(s).nextValue() as? String ?: s
            JSONObject(unescaped)
        } else JSONObject(s)
    }.getOrNull()
}
