package com.makay.save.ui

/**
 * Instagram giriş WebView'ı boş/siyah kaldığında uygulanacak kurtarma politikası (saf mantık).
 *
 * Bazı cihazlarda (eski Android System WebView, yoğun bot koruması) Instagram giriş sayfası
 * yüklenir ama React kökü hiç çizilmez → kullanıcı siyah ekran görür. Bu durumda farklı
 * User-Agent'larla otomatik yeniden denenir; tümü başarısız olursa açık hata + WebView sürümü
 * + "tarayıcıda aç" seçeneği gösterilir.
 */
object LoginRecoveryPolicy {

    /** Sayfanın gerçekten çizilip çizilmediğini ölçen JS sorgusu. */
    const val PAGE_CHECK_JS: String =
        "(function(){try{" +
            "var b=document.body;" +
            "var t=b?(b.innerText||''):'';" +
            "var i=!!document.querySelector('input,form,textarea');" +
            "var r=!!document.querySelector('#react-root,#mount_0_0_,main,[role=\"main\"]');" +
            "return JSON.stringify({t:t.trim().length,i:i,r:r});" +
            "}catch(e){return JSON.stringify({t:-1,i:false,r:false});}})()"

    /**
     * Denenecek User-Agent sırası: önce normal mobil, sonra masaüstü Chrome, sonra
     * "reduced" Android UA, en son iOS Safari. Farklı UA'lar sunucunun farklı istemci
     * paketi (SSR/JS) döndürmesini sağlayabilir.
     */
    fun userAgents(mobile: String, desktop: String): List<String> = listOf(
        mobile,
        desktop,
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36",
        "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1"
    )

    /**
     * Sayfa boş mu? JS çalıştırılamadıysa (t < 0) karar verme — yanlışlıkla yeniden yükleme.
     * Siyah ekranda React kökü (`#react-root`/`main`) DOM'da var olabilir; bu yüzden kökün
     * varlığı "çizildi" kanıtı sayılmaz. Karar: görünür metin yok VE giriş alanı yoksa boştur.
     */
    fun isBlankPage(textLength: Int, hasInput: Boolean, hasRoot: Boolean = false): Boolean {
        if (textLength < 0) return false
        return textLength < 12 && !hasInput
    }

    /** Sıradaki UA indeksi; tükendiyse null. */
    fun nextUaIndex(current: Int, size: Int): Int? = if (current + 1 < size) current + 1 else null

    /** Siyah/boş sayfa tespitinden sonra tüm UA'lar tükendiyse gösterilecek mesaj. */
    fun blankFailureMessage(webViewVersion: String?, english: Boolean = false): String {
        val ver = webViewVersion?.takeIf { it.isNotBlank() } ?: "bilinmiyor"
        return if (english) {
            "Instagram login page could not be displayed on this device (Android System WebView $ver). " +
                "Update WebView from Play Store and try again."
        } else {
            "Instagram giriş sayfası bu cihazda görüntülenemedi (Android System WebView $ver). " +
                "WebView'i Play Store'dan güncelleyip tekrar deneyin."
        }
    }

    /** WebView sürümü çok eski mi? (ana sürüm < 100) — Instagram modern JS'ini çizemeyebilir. */
    fun isOutdatedWebView(versionName: String?): Boolean {
        val major = versionName?.trim()?.substringBefore('.')?.toIntOrNull() ?: return false
        return major < 100
    }

    fun outdatedWebViewMessage(): String =
        "Android System WebView sürümünüz çok eski. Play Store'dan \"Android System WebView\" ve " +
            "\"Chrome\" uygulamalarını güncelleyin; giriş sayfası açılacaktır."
}
