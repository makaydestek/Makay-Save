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
        // scontent host'undan servis edilen uygulama asset'leri (logo/ikon) — host başına bakmak yetmez
        assertTrue(isJunkMediaUrl("https://scontent.cdninstagram.com/v/t39.10808-6/358000000_1234_5678_n.png"))
        assertTrue(isJunkMediaUrl("https://scontent.cdninstagram.com/v/t39.20808-6/c0.100.750.750a/insta_logo.webp"))
        // Avatar yol deseninin yeni varyantları (t51.*-19)
        assertTrue(isJunkMediaUrl("https://scontent.cdninstagram.com/v/t51.29350-19/avatar_n.jpg"))
        // Diğer statik kalıntılar
        assertTrue(isJunkMediaUrl("https://cdn.example.com/icons/sprite.svg"))
        assertTrue(isJunkMediaUrl("https://static.xx.fbcdn.net/rsrc.php/v3/y4/r/emoji_u1f600.png"))
        assertTrue(isJunkMediaUrl("https://scontent.cdninstagram.com/v/t51.2885-15/abc_s50x50.jpg"))
        // CDN dosya adlarında geçen asset kelimeleri
        assertTrue(isJunkMediaUrl("https://scontent.cdninstagram.com/v/t51.2885-15/insta_logo_n.png"))
        assertTrue(isJunkMediaUrl("https://scontent.cdninstagram.com/v/t51.2885-15/small_icon.webp"))
        assertTrue(isJunkMediaUrl("https://scontent.cdninstagram.com/v/t51.2885-15/user_avatar_n.jpg"))
        // Gerçek gönderi medyası junk değildir
        assertTrue(!isJunkMediaUrl("https://scontent.cdninstagram.com/v/t51.2885-15/123456_n.jpg?stp=dst-jpg_s1080x1080"))
        assertTrue(!isJunkMediaUrl("https://scontent.cdninstagram.com/v/t50.2886-16/123456_n.mp4?efg=abc"))
        assertTrue(!isJunkMediaUrl("https://scontent.cdninstagram.com/v/t51.2885-15/123456_n.jpg?stp=dst-jpg_s640x640"))
        // Facebook fotoğrafları da t39.* yolunu kullanır ama fbcdn.net host'undadır — elenmemelidir
        assertTrue(!isJunkMediaUrl("https://scontent.xx.fbcdn.net/v/t39.30808-6/240709163_975363733171246_1284256946377383776_n.jpg"))
        assertTrue(!isJunkMediaUrl("https://scontent-man2-2.xx.fbcdn.net/v/t39.30808-6/p1000x1000/123456_n.jpg"))
    }

    @Test
    fun shellPageOgImageIsNotTrustedWithoutPostData() {
        // Kabuk sayfa: og:image "makul" bir scontent URL'si gibi görünse de sayfada gerçek
        // gönderi verisi (shortcode_media / image_versions2 / video_versions ...) yoksa
        // meta etiketlerine güvenilmez — bu görüntü çoğu ağda logo/yer tutucudur.
        val html = """
        <html><head><title>Instagram</title>
        <meta property="og:image" content="https://scontent.cdninstagram.com/v/t51.2885-15/shell_placeholder_n.jpg">
        <meta property="og:description" content="Fake açıklama">
        </head><body><div id="splash-screen"></div></body></html>
        """.trimIndent()
        val items = InstagramParser.parse(html, link("https://www.instagram.com/p/DhDhSkbDZNc/"), "best")
        assertEquals(0, items.size)
    }

    @Test
    fun shellPageWithScontentLogoAssetsYieldsNoMedia() {
        // Gizli tarayıcının toplayabileceği türden: scontent host'undan t39.* uygulama asset'i (logo)
        val html = """
        <html><head><title>Instagram</title></head><body>
        <script>var preloaded = ["https://scontent.cdninstagram.com/v/t39.10808-6/358000000_1234_5678_n.png",
        "https://static.cdninstagram.com/rsrc.php/yr/r/rzWiSjZRxk5.webp"];</script>
        </body></html>
        """.trimIndent()
        val items = InstagramParser.parse(html, link("https://www.instagram.com/reel/DhDhSkbDZNc/"), "best")
        assertEquals(0, items.size)
    }

    @Test
    fun pageWithRealPostDataStillUsesOgImageFallback() {
        // Sayfada gerçek gönderi verisi işaretleyicisi varsa og:image güvenilir bir yedektir
        val html = """
        <html><head>
        <meta property="og:image" content="https://scontent.cdninstagram.com/v/t51.2885-15/real_photo_n.jpg">
        <meta property="og:description" content="Gerçek gönderi açıklaması">
        </head><body><script>/* image_versions2 işaretleyicisi sayfada var */</script>
        <script>var marker = "image_versions2";</script></body></html>
        """.trimIndent()
        val items = InstagramParser.parse(html, link("https://www.instagram.com/p/DhDhSkbDZNc/"), "best")
        assertEquals(1, items.size)
        assertTrue(items.first().url.contains("real_photo"))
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
