package com.makay.save.parser

import com.makay.save.data.model.LinkKind
import com.makay.save.data.model.SocialPlatform
import com.makay.save.util.LinkUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Profil sayfalama imleci ve YouTube oynatma listesi bağlantı ayrıştırma testleri. */
class CursorAndPlaylistTest {

    @Test
    fun extractsEndCursorFromJson() {
        val html = """{"data":{"user":{"edge_owner_to_timeline_media":{"page_info":{"end_cursor":"QVFB123","has_next_page":true}}}}}"""
        assertEquals("QVFB123", ScraperRepository.extractNextCursor(html))
    }

    @Test
    fun extractsNextMaxIdWhenEndCursorAbsent() {
        val html = """{"items":[1],"next_max_id":"XYZ_999"}"""
        assertEquals("XYZ_999", ScraperRepository.extractNextCursor(html))
    }

    @Test
    fun returnsNullWhenNoCursorOrBlank() {
        assertNull(ScraperRepository.extractNextCursor("<html></html>"))
        assertNull(ScraperRepository.extractNextCursor(""))
        assertNull(ScraperRepository.extractNextCursor(null))
        assertNull(ScraperRepository.extractNextCursor("\"end_cursor\":\"null\""))
    }

    @Test
    fun youtubePlaylistUrlIsParsedAsProfileListing() {
        val link = LinkUtils.parseLink("https://www.youtube.com/playlist?list=PL123ABC")
        assertEquals(SocialPlatform.YOUTUBE, link.platform)
        assertEquals(LinkKind.PROFILE, link.kind)
        assertEquals("PL123ABC", link.shortcode)
    }

    @Test
    fun watchUrlWithListStaysVideo() {
        val link = LinkUtils.parseLink("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PL123ABC")
        assertEquals(LinkKind.VIDEO, link.kind)
        assertNotNull(link)
    }
}
