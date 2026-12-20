package com.makay.save.ui

/**
 * Instagram giriş WebView'ı boş/siyah kaldığında uygulanacak kurtarma politikası (saf mantık).
 *
 * Gözlenen sorun: Instagram giriş sayfası saf React SPA'dır; yüklenirken siyah bir splash
 * gösterir. Cihazın WebView motoru eskiyse (ör. Chrome 90) ama User-Agent "Chrome/124" derse
 * Instagram modern JS paketi gönderir; motor bunu ayrıştıramaz ve sayfa sonsuza dek siyah
 * splash'te kalır. Çözüm: UA'yı cihazın GERÇEK WebView sürümüne uydurmak (sunucu uyumlu
 * eski paket döndürür) ve yine boşsa farklı UA + yazılımsal çizim ile yeniden denemek.
 */
object LoginRecoveryPolicy {

    /** Sayfanın gerçekten çizilip çizilmediğini ölçen JS sorgusu (readyState dahil). */
    const val PAGE_CHECK_JS: String =
        "(function(){try{" +
            "var b=document.body;" +
            "var t=b?(b.innerText||''):'';" +
            "var i=!!document.querySelector('input,form,textarea');" +
            "var r=!!document.querySelector('#react-root,#mount_0_0_,main,[role=\"main\"]');" +
            "var rs=document.readyState||'';" +
            "return JSON.stringify({t:t.trim().length,i:i,r:r,rs:rs});" +
            "}catch(e){return JSON.stringify({t:-1,i:false,r:false,rs:''});}})()"

    /** İlk çizim kontrolüne kadar beklenecek süre (ms) — React uygulaması yüklensin. */
    const val FIRST_CHECK_DELAY_MS: Long = 6_000L

    /** Sayfa hâlâ yükleniyorsa (readyState != complete) tekrar kontrol aralığı (ms). */
    const val RECHECK_DELAY_MS: Long = 2_000L

    /** Bir sayfa yüklemesi için en fazla bekleme (ms). Bu süre sonunda hâlâ boşsa kurtarma başlar. */
    const val MAX_WAIT_FOR_CONTENT_MS: Long = 20_000L

    /** WebView sürüm adından ana sürüm (ör. "124.0.6367.82" → 124). */
    fun majorVersion(versionName: String?): Int? =
        versionName?.trim()?.substringBefore('.')?.toIntOrNull()?.takeIf { it > 0 }

    /**
     * Cihazın GERÇEK WebView sürümüne uygun mobil UA üretir.
     * Örnek: major=90 → "... Chrome/90.0.0.0 Mobile Safari/537.36".
     */
    fun uaForVersion(versionName: String?): String? {
        val major = majorVersion(versionName) ?: return null
        return "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/$major.0.0.0 Mobile Safari/537.36"
    }

    /**
     * Denenecek User-Agent sırası:
     *  1. Cihazın gerçek WebView sürümüne uygun UA (en uyumlu — sunucu eski paket verebilir)
     *  2. Standart mobil UA
     *  3. Masaüstü Chrome UA (SSR/alternatif paket)
     *  4. Reduced Android UA
     */
    fun userAgents(webViewVersion: String?, mobile: String, desktop: String): List<String> =
        listOfNotNull(
            uaForVersion(webViewVersion),
            mobile,
            desktop,
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        ).distinct()

    /**
     * Sayfa boş mu? JS sonucu alınamadıysa (`decoded == null`, JS hiç çalışmıyor) bu da
     * boş/çalışmayan sayfa sayılır — aksi hâlde kurtarma hiç tetiklenmez.
     * Siyah ekranda React kökü DOM'da var olabilir; bu yüzden kökün varlığı "çizildi" kanıtı
     * sayılmaz. Karar: görünür metin yok VE giriş alanı yoksa boştur.
     */
    fun isBlankPage(textLength: Int, hasInput: Boolean, hasRoot: Boolean = false): Boolean {
        if (textLength < 0) return true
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
        val major = majorVersion(versionName) ?: return false
        return major < 100
    }
}
