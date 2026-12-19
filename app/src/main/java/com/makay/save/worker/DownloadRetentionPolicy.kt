package com.makay.save.worker

import com.makay.save.data.model.DownloadRecord

/**
 * İndirme kayıtları listesinin sınırsız büyümesini önleyen saklama (retention) politikası.
 *
 * - Aktif kayıtlar (queued/running) her zaman korunur.
 * - Tamamlanan/başarısız/iptal kayıtlarından en yeni [MAX_RECORDS] tanesi tutulur; eskiler atılır.
 * - Kayıtların sırası bozulmaz.
 */
object DownloadRetentionPolicy {

    const val MAX_RECORDS = 400

    private val ACTIVE = setOf(DownloadRecord.STATUS_QUEUED, DownloadRecord.STATUS_RUNNING)

    fun isActive(status: String): Boolean = status in ACTIVE

    fun prune(records: List<DownloadRecord>, maxRecords: Int = MAX_RECORDS): List<DownloadRecord> {
        if (records.size <= maxRecords) return records
        val active = records.filter { isActive(it.status) }
        val finished = records.filterNot { isActive(it.status) }
            .sortedByDescending { it.createdAt }
        val room = (maxRecords - active.size).coerceAtLeast(0)
        val keepFinishedIds = finished.take(room).map { it.id }.toHashSet()
        return records.filter { isActive(it.status) || it.id in keepFinishedIds }
    }
}
