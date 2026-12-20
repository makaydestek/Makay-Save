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
    fun userAgentMatchesActualWebViewMajorVersion() {
        val ua = LoginRecoveryPolicy.uaForVersion("90.0.4430.91")
        assertNotNull(ua)
        assertTrue(ua!!.contains("Chrome/90.0.0.0 Mobile Safari"))
        assertTrue(LoginRecoveryPolicy.uaForVersion("124.0.6367.82")!!.contains("Chrome/124.0.0.0"))
        assertNull(LoginRecoveryPolicy.uaForVersion(null))
        assertNull(LoginRecoveryPolicy.uaForVersion("bilinmiyor"))
    }

    @Test
    fun realVersionUaIsFirstThenFallbacks() {
        val uas = LoginRecoveryPolicy.userAgents("90.0.4430.91", "mobile", "desktop")
        assertEquals(4, uas.size)
        assertTrue(uas[0].contains("Chrome/90.0.0.0"))
        assertEquals("mobile", uas[1])
        assertEquals("desktop", uas[2])
        // Sürüm bilinmiyorsa gerçek-UA girdisi atlanır
        val noVersion = LoginRecoveryPolicy.userAgents(null, "mobile", "desktop")
        assertEquals(3, noVersion.size)
        assertEquals("mobile", noVersion[0])
    }

    @Test
    fun uaAttemptsAdvanceThenExhaust() {
        val uas = LoginRecoveryPolicy.userAgents("124.0.6367.82", "mobile", "desktop")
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
        assertFalse(LoginRecoveryPolicy.isOutdatedWebView("100.0.0.0"))
        assertFalse(LoginRecoveryPolicy.isOutdatedWebView(null))
        assertFalse(LoginRecoveryPolicy.isOutdatedWebView("bilinmiyor"))
    }
}
