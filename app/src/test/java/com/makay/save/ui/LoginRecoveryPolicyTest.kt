package com.makay.save.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Giriş WebView'ı boş/siyah kalma kurtarma politikası testleri. */
class LoginRecoveryPolicyTest {

    @Test
    fun blankPageDetectionRequiresNoVisibleTextOrInput() {
        assertTrue(LoginRecoveryPolicy.isBlankPage(textLength = 0, hasInput = false, hasRoot = false))
        assertTrue(LoginRecoveryPolicy.isBlankPage(textLength = 5, hasInput = false, hasRoot = false))
        // Siyah ekranda React kökü DOM'da bulunabilir; kök varlığı "çizildi" kanıtı değildir
        assertTrue(LoginRecoveryPolicy.isBlankPage(textLength = 0, hasInput = false, hasRoot = true))
        // JS hiç çalışmadıysa (t < 0) sayfa boş/çalışmıyor sayılır → kurtarma tetiklenir
        assertTrue(LoginRecoveryPolicy.isBlankPage(textLength = -1, hasInput = false, hasRoot = false))
        // Form alanı veya görünür metin varsa sayfa çizilmiştir
        assertFalse(LoginRecoveryPolicy.isBlankPage(textLength = 0, hasInput = true, hasRoot = false))
        assertFalse(LoginRecoveryPolicy.isBlankPage(textLength = 500, hasInput = false, hasRoot = false))
        assertFalse(LoginRecoveryPolicy.isBlankPage(textLength = 20, hasInput = false, hasRoot = false))
    }

    @Test
    fun realDefaultUserAgentIsFirstThenFallbacks() {
        val real = "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/AP2A) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Version/4.0 Chrome/159.0.8154.58 Mobile Safari/537.36"
        val uas = LoginRecoveryPolicy.userAgents(real, "mobile", "desktop")
        assertEquals(4, uas.size)
        assertEquals(real, uas[0])
        assertEquals("mobile", uas[1])
        assertEquals("desktop", uas[2])
        // Varsayılan UA yoksa geri düşüşler baştan başlar
        val noDefault = LoginRecoveryPolicy.userAgents(null, "mobile", "desktop")
        assertEquals(3, noDefault.size)
        assertEquals("mobile", noDefault[0])
        assertEquals(3, LoginRecoveryPolicy.userAgents("   ", "mobile", "desktop").size)
    }

    @Test
    fun uaAttemptsAdvanceThenExhaust() {
        val uas = LoginRecoveryPolicy.userAgents("real-ua", "mobile", "desktop")
        assertEquals(1, LoginRecoveryPolicy.nextUaIndex(0, uas.size))
        assertEquals(uas.size - 1, LoginRecoveryPolicy.nextUaIndex(uas.size - 2, uas.size))
        assertNull(LoginRecoveryPolicy.nextUaIndex(uas.size - 1, uas.size))
    }

    @Test
    fun failureMessageIncludesWebViewVersion() {
        val tr = LoginRecoveryPolicy.blankFailureMessage("124.0.6367.82")
        assertTrue(tr.contains("124.0.6367.82"))
        val en = LoginRecoveryPolicy.blankFailureMessage("124.0.6367.82", english = true)
        assertTrue(en.contains("124.0.6367.82"))
        assertTrue(tr != en)
        assertNotNull(LoginRecoveryPolicy.blankFailureMessage(null))
    }

    @Test
    fun outdatedWebViewDetection() {
        assertTrue(LoginRecoveryPolicy.isOutdatedWebView("74.0.3729.157"))
        assertTrue(LoginRecoveryPolicy.isOutdatedWebView("99.0.4844.88"))
        assertFalse(LoginRecoveryPolicy.isOutdatedWebView("124.0.6367.82"))
        assertFalse(LoginRecoveryPolicy.isOutdatedWebView("159.0.8154.58"))
        assertFalse(LoginRecoveryPolicy.isOutdatedWebView(null))
        assertFalse(LoginRecoveryPolicy.isOutdatedWebView("bilinmiyor"))
    }

    @Test
    fun waitTimingsAreGenerousEnoughForHeavyReactPages() {
        assertTrue(LoginRecoveryPolicy.FIRST_CHECK_DELAY_MS >= 5_000L)
        assertTrue(LoginRecoveryPolicy.MAX_WAIT_FOR_CONTENT_MS >= 15_000L)
        assertTrue(LoginRecoveryPolicy.RECHECK_DELAY_MS >= 1_000L)
    }
}
