package com.makay.save.worker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** HTTP Range ile kaldığı yerden devam kararları ve .part/.meta deposu. */
class ResumePolicyTest {

    @Test
    fun rangeHeaderOnlyWhenOffsetPositive() {
        assertNull(ResumePolicy.rangeHeader(0))
        assertNull(ResumePolicy.rangeHeader(-5))
        assertEquals("bytes=1024-", ResumePolicy.rangeHeader(1024))
    }

    @Test
    fun ifRangeValidatorPrefersEtag() {
        assertEquals("\"abc123\"", ResumePolicy.ifRangeValidator("\"abc123\"", "Wed, 21 Oct 2026 07:28:00 GMT"))
        assertEquals("Wed, 21 Oct 2026 07:28:00 GMT", ResumePolicy.ifRangeValidator(null, "Wed, 21 Oct 2026 07:28:00 GMT"))
        assertEquals("Wed, 21 Oct 2026 07:28:00 GMT", ResumePolicy.ifRangeValidator("  ", "Wed, 21 Oct 2026 07:28:00 GMT"))
        assertNull(ResumePolicy.ifRangeValidator(null, null))
        assertNull(ResumePolicy.ifRangeValidator("", "  "))
    }

    @Test
    fun contentRangeParsesTotalAndStart() {
        assertEquals(1000L, ResumePolicy.parseTotalFromContentRange("bytes 100-199/1000"))
        assertEquals(1000L, ResumePolicy.parseTotalFromContentRange("bytes */1000"))
        assertNull(ResumePolicy.parseTotalFromContentRange("bytes 100-199/*"))
        assertNull(ResumePolicy.parseTotalFromContentRange(null))
        assertEquals(100L, ResumePolicy.parseStartFromContentRange("bytes 100-199/1000"))
        assertNull(ResumePolicy.parseStartFromContentRange("bytes */1000"))
    }

    @Test
    fun effectiveOffsetOnlyKeptFor206() {
        assertEquals(500L, ResumePolicy.effectiveOffset(500L, 206))
        assertEquals(0L, ResumePolicy.effectiveOffset(500L, 200))  // sunucu aralığı yok saydı → baştan
        assertEquals(0L, ResumePolicy.effectiveOffset(0L, 206))
        assertEquals(0L, ResumePolicy.effectiveOffset(500L, 416))
    }

    @Test
    fun partialStoreSavesAndRestoresMetaAndPrunesOrphans() {
        val dir = Files.createTempDirectory("makay_partial_test").toFile()
        try {
            val store = PartialDownloadStore(dir)
            store.partFile("id1").writeBytes(ByteArray(128) { 7 })
            store.writeMeta("id1", PartialDownloadStore.Meta("https://cdn/x.mp4", "\"etag\"", null, 1024))
            assertEquals(128L, store.length("id1"))
            val meta = store.readMeta("id1")
            assertEquals("https://cdn/x.mp4", meta?.url)
            assertEquals("\"etag\"", meta?.etag)
            assertEquals(1024L, meta?.totalBytes)

            store.partFile("orphan").writeBytes(ByteArray(10))
            store.writeMeta("orphan", PartialDownloadStore.Meta("https://cdn/y.jpg"))
            store.prune(setOf("id1"))
            assertTrue(store.partFile("id1").exists())
            assertTrue(store.readMeta("id1") != null)
            assertFalse(store.partFile("orphan").exists())
            assertFalse(File(dir, "orphan.meta").exists())

            store.discard("id1")
            assertFalse(store.partFile("id1").exists())
            assertNull(store.readMeta("id1"))
            assertEquals(0L, store.length("id1"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
