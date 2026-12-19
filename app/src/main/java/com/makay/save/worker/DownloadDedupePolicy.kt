package com.makay.save.worker

import com.makay.save.data.model.DownloadRecord

/**
 * Aynı medyanın tekrar kuyruğa eklenmesini engelleyen saf politika.
 *
 * Kural: bir URL zaten kuyrukta (queued), indiriliyor (running) veya tamamlandıysa (done)
 * yeniden eklenmez. Başarısız (failed) / iptal (cancelled) kayıtlar engellemez — kullanıcı
 * tekrar deneyebilir. URL karşılaştırması sorgu parametreleriyle birlikte tam URL üzerinden
 * yapılır (farklı carousel fotoğrafları farklı URL'lerdir).
 */
object DownloadDedupePolicy {

    private val BLOCKING_STATUSES = setOf(
        DownloadRecord.STATUS_QUEUED,
        DownloadRecord.STATUS_RUNNING,
        DownloadRecord.STATUS_DONE
    )

    fun isBlocking(status: String): Boolean = status in BLOCKING_STATUSES

    /** Mevcut kayıtlar arasında bu URL'yi engelleyen bir kayıt var mı? */
    fun isDuplicate(url: String, existing: List<DownloadRecord>): Boolean {
        val key = normalize(url)
        return existing.any { normalize(it.url) == key && isBlocking(it.status) }
    }

    /** Mevcut kayıtlara göre yeni öğeleri süzer; (eklenecekler, atlanan sayısı) döner. */
    fun partition(urls: List<String>, existing: List<DownloadRecord>): Pair<List<String>, Int> {
        val blocking = existing.filter { isBlocking(it.status) }.map { normalize(it.url) }.toHashSet()
        val kept = mutableListOf<String>()
        var skipped = 0
        urls.forEach { u ->
            val key = normalize(u)
            if (key in blocking || kept.any { normalize(it) == key }) skipped++ else kept.add(u)
        }
        return kept to skipped
    }

    private fun normalize(url: String): String = url.trim()
}
