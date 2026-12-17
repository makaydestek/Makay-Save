package com.makay.save.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkIntegrityVerifierTest {

    @Test
    fun testTrustedGitHubReleaseUrl() {
        // Test default owner "makaydestek" and repo "Makay-Save"
        assertTrue(
            ApkIntegrityVerifier.isTrustedGitHubReleaseUrl(
                "https://github.com/makaydestek/Makay-Save/releases/download/v1.0.0/MakaySave_v1.0.0.apk"
            )
        )
        assertTrue(ApkIntegrityVerifier.isTrustedGitHubReleaseUrl("https://objects.githubusercontent.com/some/asset"))
        assertTrue(ApkIntegrityVerifier.isTrustedGitHubReleaseUrl("https://release-assets.githubusercontent.com/some/asset"))

        assertFalse(
            ApkIntegrityVerifier.isTrustedGitHubReleaseUrl(
                "http://github.com/makaydestek/Makay-Save/releases/download/v1.0.0/MakaySave_v1.0.0.apk"
            )
        )
        assertFalse(
            ApkIntegrityVerifier.isTrustedGitHubReleaseUrl(
                "https://evil.com/makaydestek/Makay-Save/releases/download/v1.0.0/MakaySave_v1.0.0.apk"
            )
        )
        assertFalse(
            ApkIntegrityVerifier.isTrustedGitHubReleaseUrl(
                "https://github.com/otherowner/Makay-Save/releases/download/v1.0.0/MakaySave_v1.0.0.apk"
            )
        )
        // Yanlış depo (ör. Makay-Cleaner) kabul edilmemeli
        assertFalse(
            ApkIntegrityVerifier.isTrustedGitHubReleaseUrl(
                "https://github.com/makaydestek/makay-cleaner/releases/download/v1.0.0/MakaySave_v1.0.0.apk"
            )
        )
    }

    @Test
    fun testParseSha256Fingerprint() {
        val content = """
            abc123def456
            e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855  MakaySave_v1.0.0.apk
            other text
        """.trimIndent()

        val sha = ApkIntegrityVerifier.parseSha256Fingerprint(content, "MakaySave_v1.0.0.apk")
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", sha)
    }
}
