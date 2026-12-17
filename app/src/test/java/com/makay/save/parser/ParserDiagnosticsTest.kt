package com.makay.save.parser

import com.makay.save.data.model.SocialPlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tüm platform ayrıştırıcılarının "örnek sayfa" sağlık kontrolü (regresyon kalkanı). */
class ParserDiagnosticsTest {

    @Test
    fun everyPlatformHasAWorkingSample() {
        val platforms = listOf(
            SocialPlatform.INSTAGRAM, SocialPlatform.TIKTOK, SocialPlatform.FACEBOOK,
            SocialPlatform.TWITTER, SocialPlatform.YOUTUBE, SocialPlatform.PINTEREST,
            SocialPlatform.REDDIT, SocialPlatform.GENERIC
        )
        platforms.forEach { platform ->
            val (url, html) = ParserDiagnostics.sampleFor(platform)
            val report = ParserDiagnostics.run(url, html)
            assertTrue("${platform.name} örneği boş döndü: $report", report.itemCount > 0)
        }
    }

    @Test
    fun loginWallSampleIsDiagnosed() {
        val report = ParserDiagnostics.run(
            "https://www.instagram.com/p/ABC/",
            """<html><body><form id="loginForm" action="/accounts/login/"></form></body></html>"""
        )
        assertEquals(0, report.itemCount)
        assertEquals(ExtractionProblem.LOGIN_REQUIRED.name, report.problemCode)
    }

    @Test
    fun parserQualityFlagIsPassedThrough() {
        val (url, html) = ParserDiagnostics.sampleFor(SocialPlatform.TIKTOK)
        val best = ParserDiagnostics.run(url, html, "best")
        assertTrue(best.items.isNotEmpty())
        assertTrue(best.toString().contains("TIKTOK"))
    }
}
