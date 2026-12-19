package com.makay.save.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppUpdateShaGateTest {

    @Test
    fun normalizeUpdateSha_rejectsMissingOrInvalid() {
        assertNull(AppUpdateRepository.normalizeUpdateSha(null))
        assertNull(AppUpdateRepository.normalizeUpdateSha(""))
        assertNull(AppUpdateRepository.normalizeUpdateSha("abc"))
        assertNull(AppUpdateRepository.normalizeUpdateSha("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b85")) // 63
    }

    @Test
    fun normalizeUpdateSha_acceptsHex64() {
        val sha = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
        assertEquals(sha, AppUpdateRepository.normalizeUpdateSha("  " + sha.uppercase() + "  "))
    }

    @Test
    fun compareVersions_ordersSemver() {
        assertEquals(0, AppUpdateRepository.compareVersions("1.0.0", "v1.0.0"))
        assertEquals(-1, AppUpdateRepository.compareVersions("1.0.0", "1.0.1"))
        assertEquals(1, AppUpdateRepository.compareVersions("1.2.0", "1.1.9"))
        assertEquals(-1, AppUpdateRepository.compareVersions("1.0.0", "2.0"))
    }

    @Test
    fun normalizeVersion_stripsPrefix() {
        assertEquals("1.2.3", AppUpdateRepository.normalizeVersion(" v1.2.3 "))
        assertEquals("1.2.3", AppUpdateRepository.normalizeVersion("V1.2.3"))
    }

    @Test
    fun criticalMarkerInReleaseNotesForcesUpdate() {
        org.junit.Assert.assertTrue(AppUpdateRepository.isCriticalNotes("Düzeltmeler\n[ZORUNLU] güvenlik yaması"))
        org.junit.Assert.assertTrue(AppUpdateRepository.isCriticalNotes("[critical] mandatory"))
        org.junit.Assert.assertFalse(AppUpdateRepository.isCriticalNotes("Normal sürüm notları"))
        org.junit.Assert.assertFalse(AppUpdateRepository.isCriticalNotes(null))
    }
}
