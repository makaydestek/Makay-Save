package com.makay.save.worker

import com.makay.save.data.model.DownloadRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Disk alanı güvenlik politikası: başlangıç ve yazma kontrolleri. */
class StoragePolicyTest {

    private val mb = 1024L * 1024L

    @Test
    fun startAllowedWhenPlentyOfSpace() {
        assertTrue(StoragePolicy.canStart(500 * mb).ok)
        assertTrue(StoragePolicy.canStart(StoragePolicy.MIN_FREE_TO_START).ok)
    }

    @Test
    fun startBlockedWhenDeviceFull() {
        val d = StoragePolicy.canStart(5 * mb)
        assertFalse(d.ok)
        assertTrue(d.message!!.contains("Depolama alanı yetersiz"))
    }

    @Test
    fun unknownSpaceDoesNotBlock() {
        assertTrue(StoragePolicy.canStart(-1L).ok)
        assertTrue(StoragePolicy.canWrite(-1L, 999 * mb).ok)
    }

    @Test
    fun writeNeedsRemainingPlusMargin() {
        val remaining = 100 * mb
        val needed = remaining + StoragePolicy.WRITE_MARGIN
        assertTrue(StoragePolicy.canWrite(needed + 1, remaining).ok)
        assertFalse(StoragePolicy.canWrite(needed - 1, remaining).ok)
    }

    @Test
    fun writeWithoutKnownSizeChecksHardMinimum() {
        assertFalse(StoragePolicy.canWrite(StoragePolicy.MIN_FREE_TO_START - 1, -1L).ok)
        assertTrue(StoragePolicy.canWrite(StoragePolicy.MIN_FREE_TO_START, 0L).ok)
        assertTrue(StoragePolicy.canWrite(100 * mb, 0L).ok)
    }

    @Test
    fun messageFormatsFreeAndNeeded() {
        val msg = StoragePolicy.insufficientMessage(5 * mb, 32 * mb)
        assertTrue(msg.contains("5 MB"))
        assertTrue(msg.contains("32 MB"))
        assertTrue(msg.contains("GB") || msg.contains("MB"))
    }
}

/** Çift indirme engeli: kuyrukta/indiriliyor/tamamlandı ise tekrar eklenmez. */
class DownloadDedupePolicyTest {

    private fun rec(id: String, url: String, status: String) = DownloadRecord(
        id = id, url = url, platformId = "instagram", typeId = "photo", status = status
    )

    @Test
    fun blockingStatusesAreQueuedRunningDone() {
        assertTrue(DownloadDedupePolicy.isBlocking(DownloadRecord.STATUS_QUEUED))
        assertTrue(DownloadDedupePolicy.isBlocking(DownloadRecord.STATUS_RUNNING))
        assertTrue(DownloadDedupePolicy.isBlocking(DownloadRecord.STATUS_DONE))
        assertFalse(DownloadDedupePolicy.isBlocking(DownloadRecord.STATUS_FAILED))
        assertFalse(DownloadDedupePolicy.isBlocking(DownloadRecord.STATUS_CANCELLED))
    }

    @Test
    fun duplicateBlockedOnlyForBlockingStatus() {
        val existing = listOf(
            rec("1", "https://cdn/a.jpg", DownloadRecord.STATUS_DONE),
            rec("2", "https://cdn/b.jpg", DownloadRecord.STATUS_FAILED),
            rec("3", "https://cdn/c.jpg", DownloadRecord.STATUS_QUEUED)
        )
        assertTrue(DownloadDedupePolicy.isDuplicate("https://cdn/a.jpg", existing))
        assertTrue(DownloadDedupePolicy.isDuplicate("https://cdn/c.jpg", existing))
        // Başarısız kayıt tekrar denenebilir
        assertFalse(DownloadDedupePolicy.isDuplicate("https://cdn/b.jpg", existing))
        assertFalse(DownloadDedupePolicy.isDuplicate("https://cdn/new.jpg", existing))
    }

    @Test
    fun partitionSplitsFreshAndSkipped() {
        val existing = listOf(
            rec("1", "https://cdn/a.jpg", DownloadRecord.STATUS_DONE),
            rec("2", "https://cdn/b.jpg", DownloadRecord.STATUS_RUNNING)
        )
        val urls = listOf("https://cdn/a.jpg", "https://cdn/b.jpg", "https://cdn/new.jpg", "https://cdn/new.jpg")
        val (kept, skipped) = DownloadDedupePolicy.partition(urls, existing)
        assertEquals(listOf("https://cdn/new.jpg"), kept)
        assertEquals(3, skipped) // 2 mevcut + 1 aynı listedeki tekrar
    }

    @Test
    fun fullUrlWithQueryIsComparedExactly() {
        val existing = listOf(rec("1", "https://cdn/x.jpg?q=1", DownloadRecord.STATUS_DONE))
        assertTrue(DownloadDedupePolicy.isDuplicate("https://cdn/x.jpg?q=1", existing))
        // Farklı carousel fotoğrafı (farklı sorgu/URL) engellenmez
        assertFalse(DownloadDedupePolicy.isDuplicate("https://cdn/x.jpg?q=2", existing))
    }

    @Test
    fun whitespaceAroundUrlIsIgnored() {
        val existing = listOf(rec("1", " https://cdn/a.jpg ", DownloadRecord.STATUS_DONE))
        assertTrue(DownloadDedupePolicy.isDuplicate("https://cdn/a.jpg", existing))
    }
}
