package com.makay.save.parser

import com.makay.save.data.model.SocialPlatform
import com.makay.save.util.LinkUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ağ hata senaryoları: HTTP durum kodları, boş/bozuk gövdeler ve platform teşhisleri
 * doğru sınıflandırılmalı; kullanıcıya yanıltıcı "medya yok" denmemeli.
 */
class NetworkErrorHandlingTest {

    @Test
    fun httpStatusCodesMapToMeaningfulProblems() {
        assertEquals(ExtractionProblem.LOGIN_REQUIRED, ExtractionDiagnostics.classify("<html>", 401, "instagram"))
        assertEquals(ExtractionProblem.LOGIN_REQUIRED, ExtractionDiagnostics.classify("<html>", 407, "instagram"))
        assertEquals(ExtractionProblem.NOT_FOUND, ExtractionDiagnostics.classify("<html>", 410, "tiktok"))
        assertEquals(ExtractionProblem.NETWORK, ExtractionDiagnostics.classify("<html>", 500, "youtube"))
        assertEquals(ExtractionProblem.NETWORK, ExtractionDiagnostics.classify("<html>", 503, "web"))
    }

    @Test
    fun blankAndBrokenBodiesAreNotTreatedAsSuccess() {
        assertEquals(ExtractionProblem.PARSE_FAILED, ExtractionDiagnostics.classify("   ", 200, "generic"))
        val items = GenericMetaParser.parse("not html at all", LinkUtils.parseLink("https://example.com/x"), "best", SocialPlatform.GENERIC)
        assertTrue(items.isEmpty())
    }

    @Test
    fun instagramLoginShellIsLoginRequiredNotParseFailed() {
        val shell = "<html><head><meta property=og:image content=https://static.cdninstagram.com/rsrc.php/x.webp></head>" +
            "<body><script>var x=\"https://static.cdninstagram.com/rsrc.php/yr/r/abc.webp\";</script></body></html>"
        assertEquals(ExtractionProblem.LOGIN_REQUIRED, ExtractionDiagnostics.classify(shell, 200, "instagram"))
    }

    @Test
    fun tiktokCaptchaAndUnavailableAreClassified() {
        assertEquals(ExtractionProblem.BOT_CHECK, ExtractionDiagnostics.classify("<html>Verify to continue</html>", 200, "tiktok"))
        assertEquals(ExtractionProblem.NOT_FOUND, ExtractionDiagnostics.classify("<html>Video currently unavailable</html>", 200, "tiktok"))
    }

    @Test
    fun twitterLoginWallAndUnavailableAreClassified() {
        assertEquals(ExtractionProblem.LOGIN_REQUIRED, ExtractionDiagnostics.classify("<html>Log in to X</html>", 200, "twitter"))
        assertEquals(ExtractionProblem.NOT_FOUND, ExtractionDiagnostics.classify("<html>This Post is unavailable</html>", 200, "twitter"))
    }

    @Test
    fun youtubeLiveAndHlsOnlyAreUnsupported() {
        val live = "<html>\"liveBroadcastDetails\":{\"isLive\":true}</html>"
        assertEquals(ExtractionProblem.UNSUPPORTED_CONTENT, ExtractionDiagnostics.classify(live, 200, "youtube"))
        val hlsOnly = "<html>\"hlsManifestUrl\":\"x\"</html>"
        assertEquals(ExtractionProblem.UNSUPPORTED_CONTENT, ExtractionDiagnostics.classify(hlsOnly, 200, "youtube"))
    }

    @Test
    fun retryPolicyDoesNotRetryPermanentClientErrors() {
        assertFalse(com.makay.save.worker.DownloadRetryPolicy.isRetryableHttp(400))
        assertFalse(com.makay.save.worker.DownloadRetryPolicy.isRetryableHttp(404))
        assertFalse(com.makay.save.worker.DownloadRetryPolicy.isRetryableHttp(410))
        assertTrue(com.makay.save.worker.DownloadRetryPolicy.isRetryableHttp(408))
        assertTrue(com.makay.save.worker.DownloadRetryPolicy.isRetryableHttp(503))
    }

    @Test
    fun jsonEscapesAndUnicodeAreDecodedSafely() {
        val raw = "https:\\/\\/scontent.cdninstagram.com\\/v\\/t51.2885-15\\/abc.jpg?x=\\u0026y=\\u003d1"
        val out = ScraperRepository.unescapeJsonString(raw)
        assertEquals("https://scontent.cdninstagram.com/v/t51.2885-15/abc.jpg?x=&y==1", out)
    }
}
