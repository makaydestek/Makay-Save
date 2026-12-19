package com.makay.save.net

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Oturum tespiti: anonim ziyaretçi çerezleri (csrftoken, mid, ...) oturum sayılmamalı;
 * yalnızca gerçek kimlik doğrulama çerezleri (sessionid vb.) oturum kanıtı olmalı.
 */
class SessionAuthPolicyTest {

    @Test
    fun anonymousInstagramCookiesAreNotASession() {
        val anon = "csrftoken=AKq5Q2oUhvSuuZXPIwIMrh; mid=ayYaBQALAAHwF-j1RmW_jU8nUk-3; ig_did=abc; ig_nrcb=1; datr=xyz"
        assertFalse(SessionAuthPolicy.hasAuthSession("instagram", anon))
    }

    @Test
    fun realSessionidIsASession() {
        val loggedIn = "sessionid=123456%3AabcDEF; csrftoken=xyz; ds_user_id=98765; mid=abc"
        assertTrue(SessionAuthPolicy.hasAuthSession("instagram", loggedIn))
        assertTrue(SessionAuthPolicy.hasAuthSession("threads", loggedIn))
    }

    @Test
    fun emptyOrBlankSessionValueIsNotASession() {
        assertFalse(SessionAuthPolicy.hasAuthSession("instagram", "sessionid=; csrftoken=xyz"))
        assertFalse(SessionAuthPolicy.hasAuthSession("instagram", "sessionid=   "))
        assertFalse(SessionAuthPolicy.hasAuthSession("instagram", ""))
        assertFalse(SessionAuthPolicy.hasAuthSession("instagram", null))
    }

    @Test
    fun otherPlatformsUseTheirOwnAuthCookies() {
        assertTrue(SessionAuthPolicy.hasAuthSession("facebook", "c_user=12345; xs=abc; datr=z"))
        assertFalse(SessionAuthPolicy.hasAuthSession("facebook", "datr=z; sb=1; fr=2"))
        assertTrue(SessionAuthPolicy.hasAuthSession("twitter", "auth_token=abc; ct0=def"))
        assertTrue(SessionAuthPolicy.hasAuthSession("tiktok", "sid_tt=abc; ttwid=zzz"))
        assertTrue(SessionAuthPolicy.hasAuthSession("youtube", "SID=abc; HSID=def"))
        assertTrue(SessionAuthPolicy.hasAuthSession("linkedin", "li_at=abc"))
    }

    @Test
    fun unknownPlatformIgnoresAnonymousCookies() {
        assertFalse(SessionAuthPolicy.hasAuthSession("unknown", "csrftoken=abc; mid=def"))
        assertTrue(SessionAuthPolicy.hasAuthSession("unknown", "custom_token=abc"))
    }
}
