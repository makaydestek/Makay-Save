package com.makay.save.worker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Paralel parça indirme ve HLS (m3u8) çalma listesi ayrıştırma testleri. */
class ParallelAndHlsTest {

    @Test
    fun parallelOnlyForLargeFreshFilesWithRangeSupport() {
        assertTrue(ParallelDownloadPolicy.shouldParallel(10_000_000, 0, supportsRanges = true))
        assertFalse(ParallelDownloadPolicy.shouldParallel(1_000_000, 0, supportsRanges = true))
        assertFalse(ParallelDownloadPolicy.shouldParallel(10_000_000, 0, supportsRanges = false))
        assertFalse(ParallelDownloadPolicy.shouldParallel(10_000_000, 5_000_000, supportsRanges = true))
    }

    @Test
    fun partsCoverWholeFileWithoutGapsOrOverlap() {
        val total = 10_000_000L
        val parts = ParallelDownloadPolicy.parts(total)
        assertEquals(4, parts.size)
        assertEquals(0L, parts.first().first)
        assertEquals(total - 1, parts.last().last)
        for (i in 1 until parts.size) {
            assertEquals(parts[i - 1].last + 1, parts[i].first)
        }
        val sum = parts.sumOf { it.last - it.first + 1 }
        assertEquals(total, sum)
    }

    @Test
    fun smallFilesUseSinglePart() {
        assertEquals(1, ParallelDownloadPolicy.parts(1_000_000).size)
        assertEquals(listOf(0L until 1_000_000L), ParallelDownloadPolicy.parts(1_000_000))
        assertTrue(ParallelDownloadPolicy.parts(0).isEmpty())
    }

    @Test
    fun rangeHeaderIsInclusiveEnd() {
        assertEquals("bytes=0-99", ParallelDownloadPolicy.rangeHeader(0L..99L))
    }

    @Test
    fun hlsMasterPlaylistPicksHighestVariant() {
        val playlist = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=500000,RESOLUTION=640x360
            low/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720
            https://cdn.example.com/high/index.m3u8
        """.trimIndent()
        val media = HlsPlaylist.parse(playlist, "https://cdn.example.com/video/master.m3u8")
        assertNotNull(media)
        assertTrue(media!!.isMaster)
        assertEquals(2, media.variants.size)
        assertEquals("https://cdn.example.com/high/index.m3u8", media.variants.maxByOrNull { it.bandwidth }!!.url)
        assertEquals("https://cdn.example.com/video/low/index.m3u8", media.variants[0].url)
    }

    @Test
    fun hlsMediaPlaylistParsesSegmentsAndInit() {
        val playlist = """
            #EXTM3U
            #EXT-X-VERSION:7
            #EXT-X-TARGETDURATION:6
            #EXT-X-MAP:URI="init.mp4"
            #EXTINF:6.0,
            seg1.m4s
            #EXTINF:6.0,
            seg2.m4s
            #EXT-X-ENDLIST
        """.trimIndent()
        val media = HlsPlaylist.parse(playlist, "https://cdn.example.com/v/play.m3u8")
        assertNotNull(media)
        assertFalse(media!!.isMaster)
        assertFalse(media.isLive)
        assertEquals("https://cdn.example.com/v/init.mp4", media.initUrl)
        assertEquals(
            listOf("https://cdn.example.com/v/seg1.m4s", "https://cdn.example.com/v/seg2.m4s"),
            media.segments
        )
    }

    @Test
    fun hlsLivePlaylistIsMarkedLive() {
        val playlist = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXTINF:6.0,
            seg1.ts
            #EXTINF:6.0,
            seg2.ts
        """.trimIndent()
        val media = HlsPlaylist.parse(playlist, "https://cdn.example.com/live/play.m3u8")
        assertNotNull(media)
        assertTrue(media!!.isLive)
    }

    @Test
    fun nonPlaylistAndBlankReturnNull() {
        assertEquals(null, HlsPlaylist.parse("", "https://x/y.m3u8"))
        assertEquals(null, HlsPlaylist.parse("<html>not a playlist</html>", "https://x/y.m3u8"))
    }
}
