package com.makay.save.util

/** Cihazdaki Android System WebView sürümünü okur (tanılama ve eski sürüm uyarısı için). */
object WebViewInfo {
    fun currentVersionName(): String? = runCatching {
        android.webkit.WebView.getCurrentWebViewPackage()?.versionName
    }.getOrNull()
}
