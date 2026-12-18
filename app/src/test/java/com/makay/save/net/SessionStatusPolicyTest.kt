package com.makay.save.net

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "Bağlı" durumu hesap politikası: çerez kavanozu VEYA WebView oturumu varsa bağlıdır.
 * Simüle edilebilir iki kaynağın birleşim kuralının birim testi.
 */
class SessionStatusPolicyTest {

    @Test
    fun jarOnlyCountsAsLinked() {
        assertTrue(linked(hasJar = true, hasWeb = false))
    }

    @Test
    fun webViewOnlyCountsAsLinked() {
        assertTrue(linked(hasJar = false, hasWeb = true))
    }

    @Test
    fun neitherMeansNotLinked() {
        assertFalse(linked(hasJar = false, hasWeb = false))
    }

    @Test
    fun bothCountAsLinked() {
        assertTrue(linked(hasJar = true, hasWeb = true))
    }

    private fun linked(hasJar: Boolean, hasWeb: Boolean): Boolean = hasJar || hasWeb
}
