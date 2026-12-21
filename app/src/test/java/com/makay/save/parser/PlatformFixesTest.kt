package com.makay.save.parser

import com.makay.save.data.model.MediaType
import com.makay.save.util.LinkUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** K1/O4 YouTube ses akışı eşleştirme, Y1 X çoklu foto, O1 Pinterest video testleri. */
class PlatformFixesTest {

    @Test
    fun youtubeAdaptiveVideoCarriesAudioUrlForMuxing() {
        val html = """
        <html><head><meta property="og:title" content="Test Video"></head><body>
        <script>var ytInitialPlayerResponse = {"playabilityStatus":{"status":"OK"},
          "streamingData":{
            "formats":[{"mimeType":"video/mp4; codecs=\"avc1\"","qualityLabel":"360p","width":640,"height":360,"bitrate":500000,"url":"https://rr1.googlevideo.com/videoplayback?itag=18"}],
            "adaptiveFormats":[
              {"mimeType":"video/mp4; codecs=\"avc1\"","qualityLabel":"1080p","width":1920,"height":1080,"bitrate":4000000,"url":"https://rr1.googlevideo.com/videoplayback?itag=137"},
              {"mimeType":"audio/mp4; codecs=\"mp4a\"","bitrate":128000,"url":"https://rr1.googlevideo.com/videoplayback?itag=140"},
              {"mimeType":"audio/mp4; codecs=\"mp4a\"","bitrate":48000,"url":"https://rr1.googlevideo.com/videoplayback?itag=139"}
            ]}};</script>
        </body></html>
        """.trimIndent()
        val link = LinkUtils.parseLink("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        val items = YouTubeParser.parse(html, link, "dQw4w9WgXcQ", "best")
        val video = items.firstOrNull { it.type == MediaType.VIDEO }
        assertNotNull(video)
        assertTrue(video!!.url.contains("itag=137"))
        // En yüksek bitrate'li ses akışı (128 kbps) seçilmeli
        assertTrue(video.audioUrl?.contains("itag=140") == true)
        val audio = items.firstOrNull { it.type == MediaType.AUDIO }
        assertNotNull(audio)
        assertTrue(audio!!.url.contains("itag=140"))
    }

    @Test
    fun youtubeProgressiveOnlyHasNoAudioUrl() {
        val html = """
        <html><body><script>var ytInitialPlayerResponse = {"playabilityStatus":{"status":"OK"},
          "streamingData":{"formats":[{"mimeType":"video/mp4","qualityLabel":"720p","width":1280,"height":720,"url":"https://rr1.googlevideo.com/videoplayback?itag=22"}]}};
        </script></body></html>
        """.trimIndent()
        val items = YouTubeParser.parse(html, LinkUtils.parseLink("https://www.youtube.com/watch?v=abc"), "abc", "best")
        val video = items.firstOrNull { it.type == MediaType.VIDEO }
        assertNotNull(video)
        assertEquals(null, video!!.audioUrl)
    }

    @Test
    fun twitterMultiplePhotosFromExtendedEntities() {
        val html = """
        <html><head><meta property="og:image" content="https://pbs.twimg.com/media/thumb1.jpg?name=small"></head><body>
        <script>window.__INITIAL_STATE__ = {"entities":{"extended_entities":{"media":[
          {"type":"photo","media_url_https":"https://pbs.twimg.com/media/p1.jpg?name=small","original_info":{"width":1200,"height":800}},
          {"type":"photo","media_url_https":"https://pbs.twimg.com/media/p2.jpg?name=small","original_info":{"width":1200,"height":800}},
          {"type":"photo","media_url_https":"https://pbs.twimg.com/media/p3.jpg?name=small","original_info":{"width":1200,"height":800}},
          {"type":"photo","media_url_https":"https://pbs.twimg.com/media/p4.jpg?name=small","original_info":{"width":1200,"height":800}},
          {"type":"video","media_url_https":"https://pbs.twimg.com/media/video_thumb.jpg"}
        ]}}};</script></body></html>
        """.trimIndent()
        val link = LinkUtils.parseLink("https://x.com/nasa/status/123456789")
        val items = TwitterParser.parse(html, link, "best")
        val photos = items.filter { it.type == MediaType.PHOTO }
        assertEquals(4, photos.size)
        assertTrue(photos.all { it.url.contains("name=large") })
        assertTrue(photos.none { it.url.contains("video_thumb") })
    }

    @Test
    fun pinterestVideoSelectsMp4WhenAvailableEvenIfHlsPresent() {
        val html = """
        <html><head>
        <meta property="og:image" content="https://i.pinimg.com/236x/aa/bb/thumb.jpg">
        <meta property="og:video" content="https://v.pinimg.com/videos/abc/hls.m3u8">
        </head><body><script>{"video_url":"https://v.pinimg.com/videos/abc/720p.mp4"}</script></body></html>
        """.trimIndent()
        val items = PinterestParser.parse(html, LinkUtils.parseLink("https://www.pinterest.com/pin/123/"), "best")
        val video = items.firstOrNull { it.type == MediaType.VIDEO }
        assertNotNull(video)
        assertTrue(video!!.url.contains("720p.mp4"))
    }

    @Test
    fun pinterestHlsVideoIsNoLongerDropped() {
        val html = """
        <html><head>
        <meta property="og:image" content="https://i.pinimg.com/236x/aa/bb/thumb.jpg">
        <meta property="og:video" content="https://v.pinimg.com/videos/abc/hls.m3u8">
        </head></html>
        """.trimIndent()
        val items = PinterestParser.parse(html, LinkUtils.parseLink("https://www.pinterest.com/pin/123/"), "best")
        val video = items.firstOrNull { it.type == MediaType.VIDEO }
        assertNotNull(video)
        assertTrue(video!!.url.contains("hls.m3u8"))
    }

    @Test
    fun offlineMuxerHelperExistsAndRejectsMissingFiles() {
        val dir = java.nio.file.Files.createTempDirectory("makay_mux").toFile()
        try {
            val ok = com.makay.save.worker.MediaMuxerHelper.mux(
                java.io.File(dir, "missing_video.mp4"),
                java.io.File(dir, "missing_audio.m4a"),
                java.io.File(dir, "out.mp4")
            )
            assertTrue(!ok)
        } finally {
            dir.deleteRecursively()
        }
    }
}
