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
        // JS çalıştırılamadıysa (t < 0) karar verilmez
        assertFalse(LoginRecoveryPolicy.isBlankPage(textLength = -1, hasInput = false, hasRoot = false))
        // Form alanı veya görünür metin varsa sayfa çizilmiştir
        assertFalse(LoginRecoveryPolicy.isBlankPage(textLength = 0, hasInput = true, hasRoot = false))
        assertFalse(LoginRecoveryPolicy.isBlankPage(textLength = 500, hasInput = false, hasRoot = false))
        assertFalse(LoginRecoveryPolicy.isBlankPage(textLength = 20, hasInput = false, hasRoot = false))
    }

    @Test
    fun uaAttemptsAdvanceThenExhaust() {
        val uas = LoginRecoveryPolicy.userAgents("mobile", "desktop")
        assertEquals(4, uas.size)
        assertEquals("mobile", uas[0])
        assertEquals("desktop", uas[1])
        assertEquals(1, LoginRecoveryPolicy.nextUaIndex(0, uas.size))
        assertEquals(3, LoginRecoveryPolicy.nextUaIndex(2, uas.size))
        assertNull(LoginRecoveryPolicy.nextUaIndex(3, uas.size))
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
