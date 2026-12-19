package com.makay.save.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Profil tarama döngüsü: sabit 18 yerine durgunluk + üst sınır. */
class ProfileScanPolicyTest {

    @Test
    fun continuesWhileNewPostsArrive() {
        assertTrue(ProfileScanPolicy.shouldContinue(step = 0, stagnantSteps = 0, foundCount = 0))
        assertTrue(ProfileScanPolicy.shouldContinue(step = 30, stagnantSteps = 0, foundCount = 300))
    }

    @Test
    fun stopsAfterStagnation() {
        assertTrue(ProfileScanPolicy.shouldContinue(20, stagnantSteps = ProfileScanPolicy.MAX_STAGNANT_STEPS - 1, foundCount = 100))
        assertFalse(ProfileScanPolicy.shouldContinue(20, stagnantSteps = ProfileScanPolicy.MAX_STAGNANT_STEPS, foundCount = 100))
    }

    @Test
    fun stopsAtHardScrollLimit() {
        assertFalse(ProfileScanPolicy.shouldContinue(ProfileScanPolicy.MAX_SCROLL_STEPS, 0, 100))
        assertTrue(ProfileScanPolicy.shouldContinue(ProfileScanPolicy.MAX_SCROLL_STEPS - 1, 0, 100))
        assertTrue(ProfileScanPolicy.MAX_SCROLL_STEPS > 18)
    }

    @Test
    fun stopsAtPostLimit() {
        assertFalse(ProfileScanPolicy.shouldContinue(5, 0, ProfileScanPolicy.MAX_POSTS))
        assertTrue(ProfileScanPolicy.shouldContinue(5, 0, ProfileScanPolicy.MAX_POSTS - 1))
    }

    @Test
    fun stagnationResetsOnNewPosts() {
        assertEquals(0, ProfileScanPolicy.nextStagnant(2, previousCount = 10, newCount = 14))
        assertEquals(3, ProfileScanPolicy.nextStagnant(2, previousCount = 10, newCount = 10))
        assertEquals(1, ProfileScanPolicy.nextStagnant(0, previousCount = 0, newCount = 0))
    }

    @Test
    fun stopReasonMatchesCondition() {
        assertNull(ProfileScanPolicy.stopReason(5, 0, 50))
        assertNotNull(ProfileScanPolicy.stopReason(5, ProfileScanPolicy.MAX_STAGNANT_STEPS, 50))
        assertNotNull(ProfileScanPolicy.stopReason(ProfileScanPolicy.MAX_SCROLL_STEPS, 0, 50))
        assertNotNull(ProfileScanPolicy.stopReason(5, 0, ProfileScanPolicy.MAX_POSTS))
    }
}
