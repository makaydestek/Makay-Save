package com.makay.save.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtractionDiagnosticsTest {

    @Test
    fun loginWallIsDetected() {
        val html = """<html><body><form id="loginForm" action="/accounts/login/"></form></body></html>"""
        assertEquals(ExtractionProblem.LOGIN_REQUIRED, ExtractionDiagnostics.classify(html, 200, "instagram"))
    }

    @Test
    fun privateAccountIsDetected() {
        val html = """{"data":{"user":{"is_private":true,"username":"x"}}}"""
        assertEquals(ExtractionProblem.PRIVATE_ACCOUNT, ExtractionDiagnostics.classify(html, 200, "instagram"))
    }

    @Test
    fun nullHtmlIsNetworkError() {
        assertEquals(ExtractionProblem.NETWORK, ExtractionDiagnostics.classify(null, null, "instagram"))
    }

    @Test
    fun http404IsNotFound() {
        assertEquals(ExtractionProblem.NOT_FOUND, ExtractionDiagnostics.classify("<html></html>", 404, "twitter"))
    }

    @Test
    fun http429IsRateLimited() {
        assertEquals(ExtractionProblem.RATE_LIMITED, ExtractionDiagnostics.classify("<html></html>", 429, "tiktok"))
    }

    @Test
    fun http403WithoutBotCheckIsPrivate() {
        assertEquals(ExtractionProblem.PRIVATE_ACCOUNT, ExtractionDiagnostics.classify("<html><body>forbidden</body></html>", 403, "instagram"))
    }

    @Test
    fun botCheckIsDetectedOnStrongSignals() {
        val html = "<html><head><title>Just a moment...</title></head><body><div class=\"cf-chl-bypass\"></div></body></html>"
        assertTrue(ExtractionDiagnostics.looksLikeBotCheck(html))
        assertEquals(ExtractionProblem.BOT_CHECK, ExtractionDiagnostics.classify(html, 403, "tiktok"))
    }

    @Test
    fun normalPageWithWordCaptchaIsNotBotCheck() {
        val html = "<html><body>" + "x".repeat(60_000) + "<script>var captcha = true;</script></body></html>"
        assertFalse(ExtractionDiagnostics.looksLikeBotCheck(html))
    }

    @Test
    fun youtubeRegionBlockedIsDetected() {
        val html = "<html>\"playabilityStatus\":{\"status\":\"UNPLAYABLE\",\"reason\":\"Video not available in your country\"}</html>"
        assertEquals(ExtractionProblem.REGION_BLOCKED, ExtractionDiagnostics.classify(html, 200, "youtube"))
    }

    @Test
    fun successfulExtractionHasNoProblem() {
        assertEquals(null, ExtractionDiagnostics.problemFor("<html></html>", 200, "instagram", hasItems = true))
    }

    @Test
    fun problemMessagesAndHintsAreNotEmpty() {
        ExtractionProblem.entries.forEach { p ->
            assertTrue(p.userMessage.isNotBlank())
            assertTrue(p.hint.isNotBlank())
        }
    }
}
