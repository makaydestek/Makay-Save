package com.makay.save.parser

import com.makay.save.data.model.MediaType
import com.makay.save.util.LinkUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Instagram girişsiz kabuk sayfasındaki statik logo/ikon asset'lerinin medya sanılmaması. */
class InstagramLogoFilterTest {

    private fun link(url: String) = LinkUtils.parseLink(url)

    @Test
    fun junkAssetUrlsAreRecognized() {
        assertTrue(isJunkMediaUrl("https://static.cdninstagram.com/rsrc.php/yr/r/rzWiSjZRxk5.webp"))
        assertTrue(isJunkMediaUrl("https://static.cdninstagram.com/rsrc.php/y4/r/QaBlI0OZiks.ico"))
        assertTrue(isJunkMediaUrl("https://scontent.cdninstagram.com/v/t51.2885-19/abc_n.jpg"))
        assertTrue(isJunkMediaUrl("https://scontent.cdninstagram.com/v/t51.2885-15/abc_s150x150.jpg"))
        assertTrue(isJunkMediaUrl("https://www.instagram.com/static/images/logo.png"))
        // Gerçek gönderi medyası junk değildir
        assertTrue(!isJunkMediaUrl("https://scontent.cdninstagram.com/v/t51.2885-15/123456_n.jpg?stp=dst-jpg_s1080x1080"))
        assertTrue(!isJunkMediaUrl("https://scontent.cdninstagram.com/v/t50.2886-16/123456_n.mp4?efg=abc"))
    }

    @Test
    fun loginShellHtmlYieldsNoMediaAndIsClassifiedAsLoginRequired() {
        // Gerçek girişsiz Instagram yanıtının özeti: yalnızca statik rsrc asset'leri ve splash logo
        val html = """
        <html><head><title>Instagram</title>
        <link rel="apple-touch-icon" href="https://static.cdninstagram.com/rsrc.php/y4/r/QaBlI0OZiks.ico">
        <meta property="og:image" content="https://static.cdninstagram.com/rsrc.php/yr/r/rzWiSjZRxk5.webp">
        </head><body>
        <div id="splash-screen"><img src="data:image/png;base64,AAAA"></div>
        <script>var x = ["https://static.cdninstagram.com/rsrc.php/yr/r/rzWiSjZRxk5.webp",
        "https://static.cdninstagram.com/rsrc.php/yj/r/f01UdNyJjJj.webp",
        "https://scontent.cdninstagram.com/v/t51.2885-19/profile_pic_s150x150.jpg"];</script>
        </body></html>
        """.trimIndent()
        val items = InstagramParser.parse(html, link("https://www.instagram.com/p/DhDhSkbDZNc/"), "best")
        assertEquals(0, items.size)
        assertEquals(
            ExtractionProblem.LOGIN_REQUIRED,
            ExtractionDiagnostics.classify(html, 200, "instagram")
        )
    }

    @Test
    fun tinyProfilePicCandidateIsIgnoredButRealPostPhotoKept() {
        val html = """
        <html><body><script>
        window._sharedData = {"entry_data":{"PostPage":[{"graphql":{"shortcode_media":{
          "shortcode":"DhDhSkbDZNc","owner":{"username":"testuser"},
          "image_versions2":{"candidates":[
            {"url":"https://scontent.cdninstagram.com/v/t51.2885-19/avatar_s150x150.jpg","width":150,"height":150},
            {"url":"https://scontent.cdninstagram.com/v/t51.2885-15/real_photo_n.jpg","width":1080,"height":1350}
          ]}
        }}}]}};
        </script></body></html>
        """.trimIndent()
        val items = InstagramParser.parse(html, link("https://www.instagram.com/p/DhDhSkbDZNc/"), "best")
        assertEquals(1, items.size)
        assertEquals(MediaType.PHOTO, items.first().type)
        assertTrue(items.first().url.contains("2885-15"))
        assertTrue(!items.first().url.contains("2885-19"))
    }
}
