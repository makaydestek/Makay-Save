package com.makay.save.parser

import com.makay.save.data.model.MediaType
import com.makay.save.data.model.SocialPlatform
import com.makay.save.util.LinkUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Kalan kalemler: O2 Pinterest çoklu görsel, D4 DOM boyut filtresi, D3 TikTok teşhisi, O10 Snapchat. */
class RemainingFixesTest {

    @Test
    fun pinterestMultiImageCollectsAllPinimgOriginals() {
        val html = """
        <html><head><meta property="og:image" content="https://i.pinimg.com/236x/aa/bb/aa/aa/aaa.jpg"></head>
        <body><script>{"images":{
          "236x":{"url":"https://i.pinimg.com/236x/aa/bb/aa/aa/aaa.jpg"},
          "474x":{"url":"https://i.pinimg.com/474x/11/22/11/22/bbb.jpg"},
          "orig":{"url":"https://i.pinimg.com/originals/33/44/33/44/ccc.jpg"}
        },"avatar":"https://i.pinimg.com/avatars/user_75x75.jpg"}</script></body></html>
        """.trimIndent()
        val items = PinterestParser.parse(html, LinkUtils.parseLink("https://www.pinterest.com/pin/123/"), "best")
        val photos = items.filter { it.type == MediaType.PHOTO }
        assertTrue(photos.size >= 2)
        assertTrue(photos.any { it.url.contains("/originals/33/44") })
        assertTrue(photos.any { it.url.contains("/originals/11/22") })
        assertTrue(photos.none { it.url.contains("/avatars/") })
        assertTrue(photos.none { it.url.contains("/236x/") })
    }

    @Test
    fun genericDomFallbackFiltersSmallImagesAndPrefersSrcset() {
        val html = """
        <html><head><title>Sayfa</title></head><body>
        <img src="https://example.com/logo.png" width="40" height="40">
        <img src="https://example.com/icon.png" width="200" height="200">
        <img src="https://example.com/thumb.jpg" width="80" height="80">
        <img src="https://example.com/small.jpg" width="400" height="300"
             srcset="https://example.com/small.jpg 400w, https://example.com/large.jpg 1600w">
        <img src="data:image/png;base64,AAAA" width="1200" height="1200">
        <img src="https://example.com/avatar_1.jpg">
        </body></html>
        """.trimIndent()
        val items = GenericMetaParser.parse(html, LinkUtils.parseLink("https://example.com/gonderi"), "best", SocialPlatform.GENERIC)
        assertEquals(1, items.size)
        assertEquals("https://example.com/large.jpg", items.first().url)
    }

    @Test
    fun tiktokPrivateAccountIsPrivateNotParseFailed() {
        val html = "<html><body>This account is private</body></html>"
        assertEquals(
            ExtractionProblem.PRIVATE_ACCOUNT,
            ExtractionDiagnostics.classify(html, 200, "tiktok")
        )
    }

    @Test
    fun tiktokStructureChangeKeepsDistinctDiagnostic() {
        // Beklenen JSON işaretleri yoksa (yapı değişmiş olabilir) PARSE_FAILED döner;
        // captcha (BOT_CHECK) ve unavailable (NOT_FOUND) ayrımı korunur.
        val changed = "<html><body><div id=\"app\">loading</div></body></html>"
        assertEquals(ExtractionProblem.PARSE_FAILED, ExtractionDiagnostics.classify(changed, 200, "tiktok"))
        assertEquals(ExtractionProblem.BOT_CHECK, ExtractionDiagnostics.classify("<html>Verify to continue</html>", 200, "tiktok"))
    }

    @Test
    fun snapchatLoginWallIsLoginRequired() {
        val html = "<html><body>Sign in to continue to Snapchat</body></html>"
        assertEquals(
            ExtractionProblem.LOGIN_REQUIRED,
            ExtractionDiagnostics.classify(html, 200, "snapchat")
        )
    }
}
