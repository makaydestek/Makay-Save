package com.makay.save.parser

import com.makay.save.util.LinkUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Oturumlu Instagram API çözümlemesi (WebView'sız) için yardımcı testler. */
class InstagramApiParseTest {

    @Test
    fun shortcodeConvertsToMediaPk() {
        // Bilinen örnek: https://www.instagram.com/p/Dg74rqNj37P/ → 4052081580616679119
        assertEquals("4052081580616679119", ScraperRepository.mediaIdFromShortcode("Dg74rqNj37P"))
        assertEquals(null, ScraperRepository.mediaIdFromShortcode(""))
        assertEquals(null, ScraperRepository.mediaIdFromShortcode("geçersiz!!"))
    }

    @Test
    fun apiInfoJsonYieldsCarouselMedia() {
        val json = """
        {"items":[{"code":"Dg74rqNj37P","user":{"username":"nasa"},
          "image_versions2":{"candidates":[
            {"url":"https://scontent.cdninstagram.com/v/t51.2885-15/low_n.jpg","width":320,"height":320},
            {"url":"https://scontent.cdninstagram.com/v/t51.2885-15/high_n.jpg","width":1080,"height":1350}
          ]},
          "video_versions":[{"url":"https://scontent.cdninstagram.com/v/t50.2886-16/video_n.mp4","width":720,"height":1280}],
          "carousel_media":[
            {"image_versions2":{"candidates":[{"url":"https://scontent.cdninstagram.com/v/t51.2885-15/c1_n.jpg","width":1080,"height":1080}]}},
            {"video_versions":[{"url":"https://scontent.cdninstagram.com/v/t50.2886-16/c2_n.mp4","width":720,"height":1280}]}
          ]
        }]}
        """.trimIndent()
        val link = LinkUtils.parseLink("https://www.instagram.com/p/Dg74rqNj37P/")
        val items = InstagramParser.parseJson(json, link, "best")
        // Carousel varsa yalnızca carousel çocukları medya olarak döner
        assertTrue(items.any { it.url.contains("c1_n.jpg") })
        assertTrue(items.any { it.url.contains("c2_n.mp4") })
    }

    @Test
    fun singleMediaApiJsonPicksBestImage() {
        val json = """
        {"items":[{"image_versions2":{"candidates":[
          {"url":"https://scontent.cdninstagram.com/v/t51.2885-15/low_n.jpg","width":320,"height":320},
          {"url":"https://scontent.cdninstagram.com/v/t51.2885-15/high_n.jpg","width":1080,"height":1350}
        ]},"user":{"username":"nasa"}}]}
        """.trimIndent()
        val items = InstagramParser.parseJson(json, LinkUtils.parseLink("https://www.instagram.com/p/Dg74rqNj37P/"), "best")
        assertEquals(1, items.size)
        assertTrue(items.first().url.contains("high_n.jpg"))
    }

    @Test
    fun graphQlResponseIsParsed() {
        val json = """
        {"data":{"xdt_shortcode_media":{"shortcode":"ABC","owner":{"username":"nasa"},
          "image_versions2":{"candidates":[
            {"url":"https://scontent.cdninstagram.com/v/t51.2885-15/photo_n.jpg","width":1080,"height":1350}
          ]},"video_versions":[]}}}
        """.trimIndent()
        val items = InstagramParser.parseJson(json, LinkUtils.parseLink("https://www.instagram.com/p/ABC/"), "best")
        assertEquals(1, items.size)
        assertTrue(items.first().url.contains("photo_n.jpg"))
        assertEquals("nasa", items.first().username)
    }

    @Test
    fun sidecarGraphQlChildrenYieldAllCarouselItems() {
        // Eski GraphQL/web carousel formatı: edge_sidecar_to_children.edges[].node
        val json = """
        {"data":{"xdt_shortcode_media":{"shortcode":"DhDhSKbDZNc","owner":{"username":"nasa"},
          "display_url":"https://scontent.cdninstagram.com/v/t51.2885-15/cover_n.jpg",
          "edge_sidecar_to_children":{"edges":[
            {"node":{"display_url":"https://scontent.cdninstagram.com/v/t51.2885-15/s1_n.jpg","is_video":false}},
            {"node":{"display_url":"https://scontent.cdninstagram.com/v/t51.2885-15/s2_n.jpg","is_video":false}},
            {"node":{"display_url":"https://scontent.cdninstagram.com/v/t51.2885-15/s3_n.jpg","is_video":true,
              "video_url":"https://scontent.cdninstagram.com/v/t50.2886-16/s3_n.mp4"}}
          ]}}}}
        """.trimIndent()
        val items = InstagramParser.parseJson(json, LinkUtils.parseLink("https://www.instagram.com/p/DhDhSKbDZNc/"), "best")
        assertEquals(3, items.size)
        assertTrue(items.any { it.url.contains("s1_n.jpg") })
        assertTrue(items.any { it.url.contains("s2_n.jpg") })
        assertTrue(items.any { it.url.contains("s3_n.mp4") })
        assertTrue(items[1].isCarouselChild)
        assertTrue(items[2].isCarouselChild)
    }

    @Test
    fun htmlParserScansAllJsonBlocksForCarousel() {
        // Post verisi sayfadaki ikinci script bloğunda (xdt_shortcode_media + sidecar) — ilk blok
        // alakasız yapılandırma JSON'u. Parser tüm blokları taramalı.
        val html = """
        <html><body>
        <script>var config = {"viewer":null,"platform":"web"};</script>
        <script>window.__additionalDataLoaded('/p/DhDhSKbDZNc/', {"xdt_shortcode_media":{
          "shortcode":"DhDhSKbDZNc","owner":{"username":"nasa"},
          "edge_sidecar_to_children":{"edges":[
            {"node":{"display_url":"https://scontent.cdninstagram.com/v/t51.2885-15/a1_n.jpg","is_video":false}},
            {"node":{"display_url":"https://scontent.cdninstagram.com/v/t51.2885-15/a2_n.jpg","is_video":false}},
            {"node":{"display_url":"https://scontent.cdninstagram.com/v/t51.2885-15/a3_n.jpg","is_video":true,
              "video_url":"https://scontent.cdninstagram.com/v/t50.2886-16/a3_n.mp4"}}
          ]}
        }});</script>
        </body></html>
        """.trimIndent()
        val items = InstagramParser.parse(html, LinkUtils.parseLink("https://www.instagram.com/p/DhDhSKbDZNc/"), "best")
        assertEquals(3, items.size)
        assertTrue(items.any { it.url.contains("a1_n.jpg") })
        assertTrue(items.any { it.url.contains("a2_n.jpg") })
        assertTrue(items.any { it.url.contains("a3_n.mp4") })
    }

    @Test
    fun junkAssetsAreFilteredFromApiJson() {
        val json = """
        {"items":[{"image_versions2":{"candidates":[
          {"url":"https://scontent.cdninstagram.com/v/t39.10808-6/logo_n.png","width":1080,"height":1080}
        ]}}]}
        """.trimIndent()
        val items = InstagramParser.parseJson(json, LinkUtils.parseLink("https://www.instagram.com/p/ABC/"), "best")
        assertEquals(0, items.size)
    }
}
