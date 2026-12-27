package com.makay.save.parser

import com.makay.save.data.model.LinkKind
import com.makay.save.data.model.MediaType
import com.makay.save.data.model.ParsedLink
import com.makay.save.data.model.SocialPlatform
import com.makay.save.util.LinkUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Yeni eklenen ayrıştırıcılar ve iyileştirilmiş yardımcıların regresyon testleri. */
class NewParserRegressionTest {

    private fun link(url: String): ParsedLink = LinkUtils.parseLink(url)

    // -----------------------------------------------------------------------
    // LinkedInParser
    // -----------------------------------------------------------------------

    @Test
    fun linkedInOgMetaVideo() {
        val html = """
        <html><head>
        <meta property="og:title" content="LinkedIn paylaşımı">
        <meta property="og:description" content="Profesyonel bir içerik">
        <meta property="og:image" content="https://media.licdn.com/dms/image/thumb.jpg">
        <meta property="og:video" content="https://media.licdn.com/dms/video/shared/mp4/video.mp4">
        </head><body></body></html>
        """.trimIndent()
        val result = LinkedInParser.parse(html, link("https://www.linkedin.com/posts/activity-123"), "best")
        assertEquals(2, result.size)
        assertTrue(result.any { it.type == MediaType.VIDEO && it.url.contains("video.mp4") })
        assertTrue(result.any { it.type == MediaType.PHOTO && it.url.contains("thumb.jpg") })
    }

    @Test
    fun linkedInOgMetaImageOnly() {
        val html = """
        <html><head>
        <meta property="og:image" content="https://media.licdn.com/dms/image/share.jpg">
        </head><body></body></html>
        """.trimIndent()
        val result = LinkedInParser.parse(html, link("https://www.linkedin.com/posts/activity-456"), "best")
        assertEquals(1, result.size)
        assertEquals(MediaType.PHOTO, result.first().type)
        assertEquals("https://media.licdn.com/dms/image/share.jpg", result.first().url)
    }

    // -----------------------------------------------------------------------
    // SnapchatParser
    // -----------------------------------------------------------------------

    @Test
    fun snapchatOgMetaVideo() {
        val html = """
        <html><head>
        <meta property="og:title" content="Snapchat spotlight">
        <meta property="og:description" content="Spotlight videosu">
        <meta property="og:video" content="https://sc-cdn.net/snap/video.mp4">
        <meta property="og:image" content="https://sc-cdn.net/snap/thumb.jpg">
        </head><body></body></html>
        """.trimIndent()
        val result = SnapchatParser.parse(html, link("https://www.snapchat.com/spotlight/abc"), "best")
        assertEquals(1, result.size)
        assertEquals(MediaType.VIDEO, result.first().type)
        assertTrue(result.first().url.contains("video.mp4"))
    }

    @Test
    fun snapchatEmptyReturnsEmpty() {
        val html = "<html><body>No media here</body></html>"
        val result = SnapchatParser.parse(html, link("https://www.snapchat.com/add-friends"), "best")
        assertTrue(result.isEmpty())
    }

    // -----------------------------------------------------------------------
    // unescapeHtml improvements
    // -----------------------------------------------------------------------

    @Test
    fun unescapeHtmlHandlesNamedEntities() {
        val result = unescapeHtml("&amp; &quot; &apos; &lt; &gt; &nbsp; &copy; &reg; &trade;")
        assertEquals("& \" ' < >   © ® ™", result)
    }

    @Test
    fun unescapeHtmlHandlesNumericEntities() {
        val result = unescapeHtml("&#65; &#x41; &#128512;")
        assertEquals("A A 😀", result)
    }

    @Test
    fun unescapeHtmlBlankReturnsBlank() {
        assertEquals("", unescapeHtml(""))
        assertEquals("   ", unescapeHtml("   "))
    }

    // -----------------------------------------------------------------------
    // ParserHelpers quality selection
    // -----------------------------------------------------------------------

    @Test
    fun applyQualitySelectionMediumPicksMiddleVariant() {
        val item = com.makay.save.data.model.MediaItem(
            id = "test",
            platform = SocialPlatform.YOUTUBE,
            type = MediaType.VIDEO,
            url = "https://example.com/video.mp4",
            variants = listOf(
                com.makay.save.data.model.MediaVariant(url = "low.mp4", width = 320, height = 240, type = MediaType.VIDEO, quality = "360p"),
                com.makay.save.data.model.MediaVariant(url = "mid.mp4", width = 640, height = 480, type = MediaType.VIDEO, quality = "480p"),
                com.makay.save.data.model.MediaVariant(url = "high.mp4", width = 1280, height = 720, type = MediaType.VIDEO, quality = "720p")
            )
        )
        val scraper = ScraperRepository()
        val result = scraper.applyQualityToItem(item, "medium")
        assertEquals("mid.mp4", result.url.substringAfterLast("/"))
        assertEquals(640, result.width)
    }

    @Test
    fun applyQualitySelectionLowPicksSmallest() {
        val item = com.makay.save.data.model.MediaItem(
            id = "test",
            platform = SocialPlatform.YOUTUBE,
            type = MediaType.VIDEO,
            url = "https://example.com/video.mp4",
            variants = listOf(
                com.makay.save.data.model.MediaVariant(url = "low.mp4", width = 320, height = 240, type = MediaType.VIDEO, quality = "360p"),
                com.makay.save.data.model.MediaVariant(url = "high.mp4", width = 1280, height = 720, type = MediaType.VIDEO, quality = "720p")
            )
        )
        val scraper = ScraperRepository()
        val result = scraper.applyQualityToItem(item, "low")
        assertEquals("low.mp4", result.url.substringAfterLast("/"))
    }
}
