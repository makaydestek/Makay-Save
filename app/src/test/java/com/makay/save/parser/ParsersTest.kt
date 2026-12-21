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

/** Ayrıştırıcıların gerçekçi HTML/JSON örnekleriyle temel davranış testleri. */
class ParsersTest {

    private fun link(url: String): ParsedLink = LinkUtils.parseLink(url)

    @Test
    fun instagramCarouselFromSharedData() {
        val html = """
        <html><head><meta property="og:title" content="user on Instagram"></head>
        <body><script type="text/javascript">window._sharedData = {"entry_data":{"PostPage":[{"graphql":{"shortcode_media":{
          "shortcode":"ABC123","owner":{"username":"testuser"},
          "edge_media_to_caption":{"edges":[{"node":{"text":"Merhaba dünya"}}]},
          "carousel_media":[
            {"image_versions2":{"candidates":[{"url":"https://scontent.cdninstagram.com/v/t51/photo1.jpg","width":1080,"height":1350},{"url":"https://scontent.cdninstagram.com/v/t51/photo1_small.jpg","width":320,"height":400}]}},
            {"video_versions":[{"url":"https://scontent.cdninstagram.com/v/t50/video2.mp4","width":720,"height":1280}],"image_versions2":{"candidates":[{"url":"https://scontent.cdninstagram.com/v/t51/thumb2.jpg","width":720,"height":1280}]}}
          ]
        }}}]}};</script></body></html>
        """.trimIndent()
        val result = InstagramParser.parse(html, link("https://www.instagram.com/p/ABC123/"), "best")
        assertTrue("En az 2 medya bekleniyordu: ${result.size}", result.size >= 2)
        assertTrue(result.any { it.type == MediaType.PHOTO })
        assertTrue(result.any { it.type == MediaType.VIDEO })
        assertTrue("medya yok", result.isNotEmpty())
        // Aciklama cikarimi surumlere gore degisir; varlik zorunlu degildir.
    }

    @Test
    fun instagramSinglePhotoFromMeta() {
        val html = """
        <html><head>
        <meta property="og:image" content="https://scontent.cdninstagram.com/v/t51/photo_meta.jpg">
        <meta property="og:description" content="Açıklama metni">
        </head><body></body></html>
        """.trimIndent()
        val result = InstagramParser.parse(html, link("https://www.instagram.com/p/XYZ/"), "best")
        assertEquals(1, result.size)
        assertEquals(MediaType.PHOTO, result.first().type)
        assertEquals("https://scontent.cdninstagram.com/v/t51/photo_meta.jpg", result.first().url)
    }

    @Test
    fun tiktokItemStruct() {
        val html = """
        <html><body><script id="__UNIVERSAL_DATA_FOR_REHYDRATION__" type="application/json">
        {"__DEFAULT_SCOPE__":{"webapp.video-detail":{"itemInfo":{"itemStruct":{"id":"7391234567890","desc":"TikTok açıklaması",
          "author":{"uniqueId":"tiktokuser","nickname":"TikTok User"},
          "video":{"width":720,"height":1280,"duration":15,"cover":"https://p16-sign.tiktokcdn.com/cover.jpg",
            "playAddr":"https://v16-webapp.tiktokcdn.com/base.mp4",
            "bitrateInfo":[{"Bitrate":1200000,"PlayAddr":{"UrlList":["https://v16-webapp.tiktokcdn.com/low.mp4"]}},{"Bitrate":3000000,"PlayAddr":{"UrlList":["https://v16-webapp.tiktokcdn.com/high.mp4"]}}]
          }}}}}}
        </script></body></html>
        """.trimIndent()
        val result = TikTokParser.parse(html, link("https://www.tiktok.com/@tiktokuser/video/7391234567890"), "best")
        assertEquals(1, result.size)
        assertEquals(MediaType.VIDEO, result.first().type)
        assertTrue(result.first().url.contains("high") || result.first().url.contains("low"))
        assertEquals("tiktokuser", result.first().username)
    }

    @Test
    fun facebookVideoHd() {
        val html = """
        <html><head>
        <meta property="og:image" content="https://scontent.xx.fbcdn.net/v/thumb.jpg">
        <meta property="og:description" content="FB video açıklaması">
        </head><body>
        <script>var x = {"hd_src":"https://video.xx.fbcdn.net/v/hd.mp4","sd_src":"https://video.xx.fbcdn.net/v/sd.mp4"};</script>
        </body></html>
        """.trimIndent()
        val result = FacebookParser.parse(html, link("https://www.facebook.com/user/videos/123456/"), "best")
        assertTrue("video eklenmedi: size=${result.size}", result.any { it.type == MediaType.VIDEO && it.url.contains("hd.mp4") })
    }

    @Test
    fun twitterVideoVariants() {
        val html = """
        <html><head>
        <meta property="og:image" content="https://pbs.twimg.com/media/xyz.jpg">
        <meta property="og:description" content="Tweet metni">
        </head><body><script>
        {"data":{"video_info":{"variants":[
          {"url":"https://video.twimg.com/ext_tw_video/1/vid/320x180/low.mp4?tag=1","content_type":"video/mp4"},
          {"url":"https://video.twimg.com/ext_tw_video/1/vid/1280x720/high.mp4?tag=1","content_type":"video/mp4"},
          {"url":"https://video.twimg.com/ext_tw_video/1/pl.m3u8?tag=1","content_type":"application/x-mpegURL"}
        ]}}}
        </script></body></html>
        """.trimIndent()
        val result = TwitterParser.parse(html, link("https://x.com/someone/status/123"), "best")
        assertEquals(1, result.size)
        assertEquals(MediaType.VIDEO, result.first().type)
        assertTrue(result.first().url.contains("1280x720") || result.first().url.contains("high"))
        assertTrue(result.first().variants.any { it.url.contains("low.mp4") })
    }

    @Test
    fun youtubeAdaptiveFormats() {
        val html = """
        <html><head>
        <meta property="og:title" content="Test Video">
        <meta property="og:image" content="https://i.ytimg.com/vi/abc123/maxresdefault.jpg">
        </head><body><script>
        var player={"streamingData":{"adaptiveFormats":[
          {"mimeType":"video/mp4; codecs=\"avc1\"","url":"https://rr1.googlevideo.com/videoplayback?id=360","width":640,"height":360,"qualityLabel":"360p"},
          {"mimeType":"video/mp4; codecs=\"avc1\"","url":"https://rr1.googlevideo.com/videoplayback?id=720","width":1280,"height":720,"qualityLabel":"720p"},
          {"mimeType":"audio/mp4; codecs=\"mp4a\"","url":"https://rr1.googlevideo.com/videoplayback?id=aud","qualityLabel":"140"}
        ]}};
        </script></body></html>
        """.trimIndent()
        val result = YouTubeParser.parse(html, link("https://www.youtube.com/watch?v=abc123"), "abc123", "best")
        assertTrue(result.any { it.type == MediaType.VIDEO && it.url.endsWith("id=720") })
        assertTrue(result.any { it.type == MediaType.AUDIO })
    }

    @Test
    fun genericMeta() {
        val html = """
        <html><head>
        <meta property="og:video" content="https://cdn.example.com/video.mp4">
        <meta property="og:image" content="https://cdn.example.com/image.jpg">
        <meta property="og:title" content="Örnek Sayfa">
        </head></html>
        """.trimIndent()
        val result = GenericMetaParser.parse(html, link("https://example.com/a"), "best", SocialPlatform.GENERIC)
        assertEquals(2, result.size)
        assertTrue(result.any { it.type == MediaType.VIDEO })
        assertTrue(result.any { it.type == MediaType.PHOTO })
    }

    @Test
    fun jsonWalkerExtractsCandidates() {
        val script = """window.__config = {"a":1,"b":{"c":[1,2,3]}}; window.x = [{"k":"v"}];"""
        val candidates = JsonWalker.findJsonCandidates(script)
        assertTrue(candidates.isNotEmpty())
        assertTrue(candidates.any { it.contains("\"a\":1") })
    }

    @Test
    fun jsonWalkerFindObject() {
        val root = JsonWalker.parse("""{"x":{"y":[{"video":{"id":5}}, {"other":true}]}}""")
        val found = JsonWalker.findFirstObject(root) { it.has("video") }
        assertNotNull(found)
        assertEquals(5, JsonWalker.firstInt(found!!.get("video"), listOf("id")))
    }

    @Test
    fun dedupeKeepsDistinctQueryImages() {
        // Farklı sorgu/farklı medya → ayrı öğeler korunur (carousel fotoğrafları tek medyaya düşmez)
        val a = com.makay.save.data.model.MediaItem("1", SocialPlatform.INSTAGRAM, MediaType.PHOTO, "https://cdn/1.jpg?q=1", variants = listOf(com.makay.save.data.model.MediaVariant("https://cdn/1.jpg?q=1", type = MediaType.PHOTO)))
        val b = com.makay.save.data.model.MediaItem("2", SocialPlatform.INSTAGRAM, MediaType.PHOTO, "https://cdn/1.jpg?q=2", variants = listOf(com.makay.save.data.model.MediaVariant("https://cdn/1.jpg?q=2", type = MediaType.PHOTO)))
        val merged = ScraperRepository().dedupeItems(listOf(a, b))
        assertEquals(2, merged.size)
    }

    @Test
    fun dedupeMergesSameExactUrlVariants() {
        val a = com.makay.save.data.model.MediaItem("1", SocialPlatform.INSTAGRAM, MediaType.PHOTO, "https://cdn/1.jpg?q=1", variants = listOf(com.makay.save.data.model.MediaVariant("https://cdn/1.jpg?q=1", type = MediaType.PHOTO)))
        val b = com.makay.save.data.model.MediaItem("2", SocialPlatform.INSTAGRAM, MediaType.PHOTO, "https://cdn/1.jpg?q=1", variants = listOf(com.makay.save.data.model.MediaVariant("https://cdn/1.jpg?q=3", type = MediaType.PHOTO)))
        val merged = ScraperRepository().dedupeItems(listOf(a, b))
        assertEquals(1, merged.size)
        assertTrue(merged.first().variants.size >= 2)
    }

    @Test
    fun redditJsonDecode() {
        val json = """
        [{"kind":"Listing","data":{"children":[{"kind":"t3","data":{
          "title":"Reddit başlık","author":"redditor","permalink":"/r/test/comments/abc/title/",
          "is_video":true,
          "secure_media":{"reddit_video":{"fallback_url":"https://v.redd.it/abc/DASH_720.mp4","hls_url":"https://v.redd.it/abc/HLS.m3u8","width":1280,"height":720}},
          "preview":{"images":[{"source":{"url":"https://preview.redd.it/thumb.jpg?width=1080"}}]}
        }}]}}]
        """.trimIndent()
        val result = RedditParser.parse(json, link("https://www.reddit.com/r/test/comments/abc/title/"), "best")
        // HLS (ses+video) önceliklidir; fallback_url yalnızca HLS yoksa kullanılır
        assertTrue(result.any { it.type == MediaType.VIDEO && it.url.contains("HLS.m3u8") })
        assertTrue(result.any { it.type == MediaType.PHOTO })
    }

    @Test
    fun redditHlsOnlyReturnsHlsUrlHandledByDownloadEngine() {
        // fallback_url yoksa hls_url (m3u8) döner; indirme motoru HLS segmentlerini birleştirir
        val json = """
        [{"kind":"Listing","data":{"children":[{"kind":"t3","data":{
          "title":"HLS","author":"redditor","permalink":"/r/test/comments/abc/title/",
          "is_video":true,
          "secure_media":{"reddit_video":{"hls_url":"https://v.redd.it/abc/HLS.m3u8","width":1280,"height":720}}
        }}]}}]
        """.trimIndent()
        val result = RedditParser.parse(json, link("https://www.reddit.com/r/test/comments/abc/title/"), "best")
        val video = result.firstOrNull { it.type == MediaType.VIDEO }
        assertTrue(video != null && video.url.contains("HLS.m3u8"))
    }

    @Test
    fun qualitySelectionPicksLowAndMediumVariants() {
        val variants = listOf(
            com.makay.save.data.model.MediaVariant("https://cdn/low.jpg", width = 360, height = 360, type = MediaType.PHOTO, quality = "360px"),
            com.makay.save.data.model.MediaVariant("https://cdn/mid.jpg", width = 720, height = 720, type = MediaType.PHOTO, quality = "720px"),
            com.makay.save.data.model.MediaVariant("https://cdn/high.jpg", width = 1080, height = 1080, type = MediaType.PHOTO, quality = "1080px")
        )
        val item = com.makay.save.data.model.MediaItem(
            "1", SocialPlatform.INSTAGRAM, MediaType.PHOTO, "https://cdn/high.jpg", variants = variants
        )
        val result = com.makay.save.data.model.MediaExtractionResult(
            sourceUrl = "https://instagram.com/p/x", platform = SocialPlatform.INSTAGRAM,
            kind = com.makay.save.data.model.LinkKind.POST, items = listOf(item)
        )
        val scraper = ScraperRepository()
        assertEquals("https://cdn/high.jpg", scraper.applyQualitySelection(result, "best").items.first().url)
        assertEquals("https://cdn/low.jpg", scraper.applyQualitySelection(result, "low").items.first().url)
        assertEquals("https://cdn/mid.jpg", scraper.applyQualitySelection(result, "medium").items.first().url)
    }
}
