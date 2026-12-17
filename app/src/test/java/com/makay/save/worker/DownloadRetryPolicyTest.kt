package com.makay.save.worker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadRetryPolicyTest {

    @Test
    fun transientAndRateLimitCodesAreRetryable() {
        assertTrue(DownloadRetryPolicy.isRetryableHttp(408))
        assertTrue(DownloadRetryPolicy.isRetryableHttp(429))
        assertTrue(DownloadRetryPolicy.isRetryableHttp(500))
        assertTrue(DownloadRetryPolicy.isRetryableHttp(503))
        assertFalse(DownloadRetryPolicy.isRetryableHttp(200))
        assertFalse(DownloadRetryPolicy.isRetryableHttp(404))
    }

    @Test
    fun authRecoverableCodesCoverSessionExpiry() {
        assertTrue(DownloadRetryPolicy.isAuthRecoverable(401))
        assertTrue(DownloadRetryPolicy.isAuthRecoverable(403))
        assertTrue(DownloadRetryPolicy.isAuthRecoverable(407))
        assertTrue(DownloadRetryPolicy.isAuthRecoverable(410))
        assertFalse(DownloadRetryPolicy.isAuthRecoverable(404))
        assertFalse(DownloadRetryPolicy.isAuthRecoverable(500))
    }

    @Test
    fun delayIsBounded() {
        assertEquals(1200L, DownloadRetryPolicy.delayForAttempt(1))
        assertEquals(2400L, DownloadRetryPolicy.delayForAttempt(2))
        assertTrue(DownloadRetryPolicy.delayForAttempt(10) <= 6000L)
        assertTrue(DownloadRetryPolicy.MAX_ATTEMPTS == 3)
    }
}
