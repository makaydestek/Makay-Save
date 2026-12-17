package com.makay.save.util

import com.makay.save.data.model.LinkKind
import com.makay.save.data.model.SocialPlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkUtilsTest {

    @Test
    fun instagramPost() {
        val link = LinkUtils.parseLink("https://www.instagram.com/p/CxyzAbc123/?igsh=abc")
        assertEquals(SocialPlatform.INSTAGRAM, link.platform)
        assertEquals(LinkKind.POST, link.kind)
        assertEquals("CxyzAbc123", link.shortcode)
    }

    @Test
    fun instagramProfile() {
        val link = LinkUtils.parseLink("https://www.instagram.com/nasa/")
        assertEquals(SocialPlatform.INSTAGRAM, link.platform)
        assertEquals(LinkKind.PROFILE, link.kind)
        assertEquals("nasa", link.username)
        assertTrue(link.isProfileListing)
    }

    @Test
    fun instagramReel() {
        val link = LinkUtils.parseLink("https://instagram.com/reel/AbcD_ef?utm_source=ig")
        assertEquals(LinkKind.REEL, link.kind)
        assertEquals("AbcD_ef", link.shortcode)
    }

    @Test
    fun tiktokVideo() {
        val link = LinkUtils.parseLink("https://www.tiktok.com/@user.name/video/7391234567890123456")
        assertEquals(SocialPlatform.TIKTOK, link.platform)
        assertEquals(LinkKind.VIDEO, link.kind)
        assertEquals("user.name", link.username)
        assertEquals("7391234567890123456", link.shortcode)
    }

    @Test
    fun tiktokShort() {
        val link = LinkUtils.parseLink("https://vm.tiktok.com/ZMAbcDeFg/")
        assertEquals(SocialPlatform.TIKTOK, link.platform)
        assertEquals(LinkKind.SHORT, link.kind)
    }

    @Test
    fun facebookGroupDecode() {
        val link = LinkUtils.parseLink("https://www.facebook.com/groups/123/posts/456")
        assertEquals(SocialPlatform.FACEBOOK, link.platform)
        assertEquals(LinkKind.PROFILE, link.kind)
    }

    @Test
    fun facebookReel() {
        val link = LinkUtils.parseLink("https://m.facebook.com/reel/987654321")
        assertEquals(SocialPlatform.FACEBOOK, link.platform)
        assertEquals(LinkKind.REEL, link.kind)
        assertEquals("987654321", link.shortcode)
    }

    @Test
    fun twitterStatus() {
        val link = LinkUtils.parseLink("https://x.com/jack/status/20")
        assertEquals(SocialPlatform.TWITTER, link.platform)
        assertEquals(LinkKind.POST, link.kind)
        assertEquals("jack", link.username)
        assertEquals("20", link.shortcode)
    }

    @Test
    fun youtubeShort() {
        val link = LinkUtils.parseLink("https://youtube.com/shorts/dQw4w9WgXcQ?feature=share")
        assertEquals(SocialPlatform.YOUTUBE, link.platform)
        assertEquals(LinkKind.SHORT, link.kind)
        assertEquals("dQw4w9WgXcQ", link.shortcode)
    }

    @Test
    fun youtubeWatch() {
        val link = LinkUtils.parseLink("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        assertEquals(SocialPlatform.YOUTUBE, link.platform)
        assertEquals(LinkKind.VIDEO, link.kind)
    }

    @Test
    fun pinterestPin() {
        val link = LinkUtils.parseLink("https://www.pinterest.com/pin/123456789012345678/")
        assertEquals(SocialPlatform.PINTEREST, link.platform)
        assertEquals(LinkKind.PIN, link.kind)
        assertEquals("123456789012345678", link.shortcode)
    }

    @Test
    fun redditPost() {
        val link = LinkUtils.parseLink("https://www.reddit.com/r/android/comments/abc123/some_title/")
        assertEquals(SocialPlatform.REDDIT, link.platform)
        assertEquals(LinkKind.POST, link.kind)
    }

    @Test
    fun genericWeb() {
        val link = LinkUtils.parseLink("https://example.com/some/page")
        assertEquals(SocialPlatform.GENERIC, link.platform)
        assertEquals(LinkKind.UNKNOWN, link.kind)
    }

    @Test
    fun extractFirstUrlFromShareText() {
        val text = "Buna bak! https://www.instagram.com/p/CxYz123/ çok güzel"
        val url = LinkUtils.extractFirstUrl(text)
        assertNotNull(url)
        assertTrue(url!!.startsWith("https://www.instagram.com/p/CxYz123/"))
    }

    @Test
    fun cleanTrailingPunctuation() {
        assertEquals("https://www.instagram.com/p/abc/", LinkUtils.cleanUrl("https://www.instagram.com/p/abc/)."))
    }

    @Test
    fun noUrl() {
        assertNull(LinkUtils.extractFirstUrl("sadece metin"))
    }

    @Test
    fun malformedUrlDoesNotCrash() {
        val link = LinkUtils.parseLink("not a url")
        assertNotNull(link)
    }
}
