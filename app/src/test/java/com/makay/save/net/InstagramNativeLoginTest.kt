package com.makay.save.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Yerel Instagram giriş yanıtlarının yorumlanması (saf mantık). */
class InstagramNativeLoginTest {

    @Test
    fun successResponseIsParsed() {
        val json = """{"authenticated":true,"user":"nasa","userId":"12345","status":"ok"}"""
        val out = InstagramNativeLogin.parseResponse(json)
        assertTrue(out is InstagramNativeLogin.Outcome.Success)
        assertEquals("nasa", (out as InstagramNativeLogin.Outcome.Success).username)
    }

    @Test
    fun successWithoutUserFallsBackToUsername() {
        val out = InstagramNativeLogin.parseResponse("""{"authenticated":true}""", fallbackUsername = "testuser")
        assertEquals("testuser", (out as InstagramNativeLogin.Outcome.Success).username)
    }

    @Test
    fun booleanUserTrueIsNotUsedAsUsername() {
        // Instagram bazen {"authenticated":true,"user":true,"userId":"..."} döndürür
        val out = InstagramNativeLogin.parseResponse("""{"authenticated":true,"user":true,"userId":"123"}""", fallbackUsername = "jackman870")
        assertTrue(out is InstagramNativeLogin.Outcome.Success)
        assertEquals("jackman870", (out as InstagramNativeLogin.Outcome.Success).username)
    }

    @Test
    fun twoFactorIsDetected() {
        val json = """{"message":"two_factor_required","two_factor_required":true,"two_factor_info":{"two_factor_identifier":"abc123","username":"nasa"}}"""
        val out = InstagramNativeLogin.parseResponse(json)
        assertTrue(out is InstagramNativeLogin.Outcome.TwoFactor)
        val tf = out as InstagramNativeLogin.Outcome.TwoFactor
        assertEquals("abc123", tf.identifier)
        assertEquals("nasa", tf.username)
    }

    @Test
    fun challengeIsDetectedWithUrl() {
        val json = """{"message":"challenge_required","challenge":{"url":"https://i.instagram.com/challenge/xyz/"},"status":"fail"}"""
        val out = InstagramNativeLogin.parseResponse(json)
        assertTrue(out is InstagramNativeLogin.Outcome.Challenge)
        assertEquals("https://i.instagram.com/challenge/xyz/", (out as InstagramNativeLogin.Outcome.Challenge).url)
    }

    @Test
    fun challengeRelativeUrlGetsHost() {
        val json = """{"message":"challenge_required","checkpoint_url":"/challenge/abc/"}"""
        val out = InstagramNativeLogin.parseResponse(json)
        assertEquals("https://www.instagram.com/challenge/abc/", (out as InstagramNativeLogin.Outcome.Challenge).url)
    }

    @Test
    fun wrongPasswordMessageIsHumanReadable() {
        val json = """{"message":"The password you entered is incorrect. Please try again.","status":"fail"}"""
        val out = InstagramNativeLogin.parseResponse(json)
        assertTrue(out is InstagramNativeLogin.Outcome.Failure)
        assertTrue((out as InstagramNativeLogin.Outcome.Failure).message.contains("hatalı"))
    }

    @Test
    fun rateLimitMessageIsHumanReadable() {
        val json = """{"message":"Please wait a few minutes before you try again.","status":"fail"}"""
        val out = InstagramNativeLogin.parseResponse(json)
        assertTrue(out is InstagramNativeLogin.Outcome.Failure)
        assertTrue((out as InstagramNativeLogin.Outcome.Failure).message.contains("bekleyip"))
    }

    @Test
    fun csrfExtractedFromHtml() {
        val html = """<html><script>window._sharedData = {"csrf_token":"ABC123xyz"};</script></html>"""
        assertEquals("ABC123xyz", InstagramNativeLogin.extractCsrfFromHtml(html))
        org.junit.Assert.assertNull(InstagramNativeLogin.extractCsrfFromHtml("<html></html>"))
        org.junit.Assert.assertNull(InstagramNativeLogin.extractCsrfFromHtml(null))
    }

    @Test
    fun setCookiePairsAreParsed() {
        val pairs = InstagramNativeLogin.parseSetCookiePairs(
            listOf(
                "csrftoken=FsUGXS18; expires=Mon, 24-Jan-2028 08:59:29 GMT; path=/; domain=.instagram.com; secure; SameSite=None",
                "mid=ayeY8QABAAHD; expires=Mon, 24-Jan-2028 08:59:29 GMT; path=/; domain=.instagram.com; secure; httponly",
                "malformed",
                "empty="
            )
        )
        assertEquals("FsUGXS18", pairs["csrftoken"])
        assertEquals("ayeY8QABAAHD", pairs["mid"])
        assertEquals(2, pairs.size)
    }

    @Test
    fun invalidJsonDoesNotCrash() {
        val out = InstagramNativeLogin.parseResponse("<html>not json</html>")
        assertTrue(out is InstagramNativeLogin.Outcome.Failure)
        val empty = InstagramNativeLogin.parseResponse("")
        assertTrue(empty is InstagramNativeLogin.Outcome.Failure)
    }
}
