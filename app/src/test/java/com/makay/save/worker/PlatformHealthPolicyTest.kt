package com.makay.save.worker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Platform sağlık politikası: üst üste başarısız çözümlemeler bozulma sayılır. */
class PlatformHealthPolicyTest {

    @Test
    fun failureCountIncrementsAndResetsOnSuccess() {
        assertEquals(1, PlatformHealthPolicy.nextFailures(0, ok = false))
        assertEquals(2, PlatformHealthPolicy.nextFailures(1, ok = false))
        assertEquals(0, PlatformHealthPolicy.nextFailures(5, ok = true))
    }

    @Test
    fun degradedOnlyAtThreshold() {
        assertFalse(PlatformHealthPolicy.isDegraded(0))
        assertFalse(PlatformHealthPolicy.isDegraded(PlatformHealthPolicy.FAILURE_THRESHOLD - 1))
        assertTrue(PlatformHealthPolicy.isDegraded(PlatformHealthPolicy.FAILURE_THRESHOLD))
        assertTrue(PlatformHealthPolicy.isDegraded(PlatformHealthPolicy.FAILURE_THRESHOLD + 2))
    }
}
