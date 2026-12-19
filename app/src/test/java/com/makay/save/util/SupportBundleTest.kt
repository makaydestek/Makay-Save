package com.makay.save.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hata raporu: URL'ler kısaltılmalı, çerez değerleri maskelenmeli. */
class SupportBundleTest {

    @Test
    fun redactShortensUrlsAndMasksCookies() {
        val line = "WARN [Scraper] HTTP 403 https://scontent.cdninstagram.com/v/t51.jpg?stp=abc&x=1"
        val out = SupportBundle.redact(line)
        assertTrue(out.contains("https://scontent.cdninstagram.com/…"))
        assertFalse(out.contains("stp=abc"))
    }

    @Test
    fun redactMasksSessionValues() {
        val line = "cookie: sessionid=12345%3Aabcdef; csrftoken=XYZ; mid=abc"
        val out = SupportBundle.redact(line)
        assertTrue(out.contains("sessionid=***"))
        assertTrue(out.contains("csrftoken=***"))
        assertFalse(out.contains("12345%3Aabcdef"))
    }

    @Test
    fun redactLeavesPlainTextAlone() {
        assertTrue(SupportBundle.redact("İndirme başarısız: HTTP 500") == "İndirme başarısız: HTTP 500")
    }
}
