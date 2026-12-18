package com.makay.save.util

import com.makay.save.data.model.LinkKind
import com.makay.save.data.model.MediaItem
import com.makay.save.data.model.MediaType
import com.makay.save.data.model.SocialPlatform
import com.makay.save.parser.ScraperRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Kopyalama sonrası eklenen `==` ve takip parametrelerinin temizlenmesi + tekilleştirme düzeltmesi. */
class LinkCleanTest {

    @Test
    fun stripsTrailingDoubleEquals() {
        assertEquals(
            "https://www.instagram.com/p/DhDhSkbDZNc/?igsh=MTdzOTY0cm1venVraQ",
            LinkUtils.cleanUrl("https://www.instagram.com/p/DhDhSkbDZNc/?igsh=MTdzOTY0cm1venVraQ==")
        )
        assertEquals(
            "https://www.instagram.com/p/DhDhSkbDZNc/",
            LinkUtils.cleanUrl("https://www.instagram.com/p/DhDhSkbDZNc/==")
        )
    }

    @Test
    fun extractFirstUrlStripsEqualsFromShareText() {
        val u = LinkUtils.extractFirstUrl("Bence harika! https://www.instagram.com/p/DhDhSkbDZNc/==")
        assertEquals("https://www.instagram.com/p/DhDhSkbDZNc/", u)
    }

    @Test
    fun parseLinkOfShareLinkResolvesShortcode() {
        val link = LinkUtils.parseLink("https://www.instagram.com/p/DhDhSkbDZNc/?igsh=MTdzOTY0cm1venVraQ==")
        assertEquals(SocialPlatform.INSTAGRAM, link.platform)
        assertEquals(LinkKind.POST, link.kind)
        assertEquals("DhDhSkbDZNc", link.shortcode)
    }

    @Test
    fun normalizeForFetchRemovesTrackingParams() {
        val raw = "https://www.instagram.com/p/DhDhSkbDZNc/?igsh=MTdzOTY0cm1venVraQ&utm_source=ig_web_copy_link"
        val n = LinkUtils.normalizeForFetch(raw)
        assertFalse(n.contains("igsh"))
        assertFalse(n.contains("utm_source"))
        assertTrue(n.startsWith("https://www.instagram.com/p/DhDhSkbDZNc/"))
    }

    @Test
    fun distinctCarouselPhotosAreNotMerged() {
        // Aynı path, farklı sorgu/parça → iki ayrı fotoğraf kalmalı
        val img1 = MediaItem(
            id = "1", platform = SocialPlatform.INSTAGRAM, type = MediaType.PHOTO,
            url = "https://scontent.cdninstagram.com/v/t51.2885-15/aaa_111_n.jpg?stp=dst-jpg_s1080x1080&_nc_ht=a"
        )
        val img2 = MediaItem(
            id = "2", platform = SocialPlatform.INSTAGRAM, type = MediaType.PHOTO,
            url = "https://scontent.cdninstagram.com/v/t51.2885-15/bbb_222_n.jpg?stp=dst-jpg_s1080x1080&_nc_ht=b"
        )
        val out = ScraperRepository().dedupeItems(listOf(img1, img2))
        assertEquals(2, out.size)
    }
}
