package com.makay.save.worker

import com.makay.save.data.model.DownloadRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** İndirme kaydı saklama politikası: aktif kayıtlar korunur, eskiler atılır. */
class DownloadRetentionPolicyTest {

    private fun rec(i: Int, status: String, createdAt: Long = i.toLong()) = DownloadRecord(
        id = "id$i", url = "https://cdn/$i.jpg", platformId = "instagram", typeId = "photo",
        status = status, createdAt = createdAt
    )

    @Test
    fun smallListIsUnchanged() {
        val list = (1..10).map { rec(it, DownloadRecord.STATUS_DONE) }
        assertEquals(list, DownloadRetentionPolicy.prune(list, maxRecords = 400))
    }

    @Test
    fun oldestFinishedAreDroppedNewestKept() {
        val list = (1..10).map { rec(it, DownloadRecord.STATUS_DONE) }
        val pruned = DownloadRetentionPolicy.prune(list, maxRecords = 4)
        assertEquals(4, pruned.size)
        assertTrue(pruned.map { it.id }.containsAll(listOf("id7", "id8", "id9", "id10")))
    }

    @Test
    fun activeRecordsAreAlwaysKept() {
        val list = listOf(
            rec(1, DownloadRecord.STATUS_QUEUED, createdAt = 1),
            rec(2, DownloadRecord.STATUS_RUNNING, createdAt = 2),
            rec(3, DownloadRecord.STATUS_DONE, createdAt = 3),
            rec(4, DownloadRecord.STATUS_DONE, createdAt = 4),
            rec(5, DownloadRecord.STATUS_DONE, createdAt = 5)
        )
        val pruned = DownloadRetentionPolicy.prune(list, maxRecords = 3)
        assertEquals(3, pruned.size)
        val ids = pruned.map { it.id }
        assertTrue(ids.containsAll(listOf("id1", "id2", "id5")))
    }

    @Test
    fun failedAndCancelledAreAlsoPruned() {
        val list = (1..6).map {
            rec(it, if (it % 2 == 0) DownloadRecord.STATUS_FAILED else DownloadRecord.STATUS_CANCELLED)
        }
        val pruned = DownloadRetentionPolicy.prune(list, maxRecords = 2)
        assertEquals(2, pruned.size)
        assertFalse(pruned.map { it.id }.contains("id1"))
    }

    @Test
    fun orderIsPreserved() {
        val list = (1..6).map { rec(it, DownloadRecord.STATUS_DONE) }
        val pruned = DownloadRetentionPolicy.prune(list, maxRecords = 3)
        assertEquals(listOf("id4", "id5", "id6"), pruned.map { it.id })
    }
}
