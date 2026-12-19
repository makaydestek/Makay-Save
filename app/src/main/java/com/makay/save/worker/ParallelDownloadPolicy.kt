package com.makay.save.worker

/**
 * Çoklu bağlantılı (paralel) parça indirme kararları (saf mantık).
 * Büyük dosyalar (video) birden çok `Range` isteğiyle eşzamanlı indirilir; sunucu
 * aralık desteği vermiyorsa veya dosya küçükse tek akışa düşülür.
 */
object ParallelDownloadPolicy {

    /** Bu boyutun altındaki dosyalarda paralel indirme denenmez. */
    const val PARALLEL_THRESHOLD_BYTES: Long = 4L * 1024 * 1024

    /** En fazla parça sayısı. */
    const val MAX_PARTS: Int = 4

    /** En küçük parça boyutu (anlamsız küçük parçalar açma). */
    const val MIN_PART_BYTES: Long = 512L * 1024

    fun shouldParallel(totalBytes: Long, offset: Long, supportsRanges: Boolean): Boolean {
        if (!supportsRanges) return false
        if (offset != 0L) return false
        return totalBytes >= PARALLEL_THRESHOLD_BYTES
    }

    /** Toplam boyutu parçalara böler (dahil başlangıç-bitiş bayt aralıkları). */
    fun parts(totalBytes: Long, maxParts: Int = MAX_PARTS): List<LongRange> {
        if (totalBytes <= 0L) return emptyList()
        val count = maxParts.coerceIn(1, MAX_PARTS)
        // Çok küçük dosyalarda parça sayısını azalt
        val byMinSize = (totalBytes / MIN_PART_BYTES).toInt().coerceAtLeast(1)
        val n = minOf(count, byMinSize)
        if (n <= 1) return listOf(0L until totalBytes)
        val partSize = totalBytes / n
        val out = mutableListOf<LongRange>()
        for (i in 0 until n) {
            val start = i * partSize
            val endExclusive = if (i == n - 1) totalBytes else (i + 1) * partSize
            out.add(start until endExclusive)
        }
        return out
    }

    /** `Range` başlığı: `bytes=<start>-<end>` (bitiş dahil). */
    fun rangeHeader(range: LongRange): String = "bytes=${range.first}-${range.last}"
}
