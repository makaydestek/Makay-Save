package com.makay.save.worker

/**
 * İndirme öncesi / sırasında disk alanı güvenlik kontrolleri (saf mantık, test edilebilir).
 *
 * - Başlangıçta: cihazda hiç yer yoksa indirmeyi başlatma (anlamsız deneme yapma).
 * - Yazma sırasında: Content-Length biliniyorsa kalan bayt + güvenlik payı için yer var mı?
 * - Boyut bilinmiyorsa (chunked) yalnızca sert alt sınır kontrol edilir.
 *
 * Sonuç: kullanıcıya anlamlı "Depolama alanı yetersiz" mesajı; ham IOException yerine.
 */
object StoragePolicy {

    /** Cihazda en az bu kadar boş yer yoksa indirme başlatılmaz (cihaz tamamen dolu). */
    const val MIN_FREE_TO_START: Long = 20L * 1024 * 1024 // 20 MB

    /** Yazma sırasında hedef dosya boyutunun üzerine eklenen güvenlik payı. */
    const val WRITE_MARGIN: Long = 32L * 1024 * 1024 // 32 MB

    data class Decision(val ok: Boolean, val message: String? = null) {
        companion object {
            val PASS = Decision(true)
            fun fail(message: String) = Decision(false, message)
        }
    }

    /** İndirme başlamadan önce yeterli boş alan var mı? */
    fun canStart(availableBytes: Long): Decision {
        if (availableBytes < 0) return Decision.PASS // bilinmiyorsa engelleme
        if (availableBytes < MIN_FREE_TO_START) {
            return Decision.fail(insufficientMessage(availableBytes, MIN_FREE_TO_START))
        }
        return Decision.PASS
    }

    /**
     * Yazma sırasında: [remainingBytes] (Content-Length) biliniyorsa kalan + pay kadar yer gerekir.
     * Bilinmiyorsa yalnızca sert alt sınır kontrol edilir.
     */
    fun canWrite(availableBytes: Long, remainingBytes: Long): Decision {
        if (availableBytes < 0) return Decision.PASS
        val needed = if (remainingBytes > 0) remainingBytes + WRITE_MARGIN else MIN_FREE_TO_START
        if (availableBytes < needed) {
            return Decision.fail(insufficientMessage(availableBytes, needed))
        }
        return Decision.PASS
    }

    fun insufficientMessage(availableBytes: Long, neededBytes: Long): String {
        val free = formatMb(availableBytes)
        val need = formatMb(neededBytes)
        return "Depolama alanı yetersiz: ${free} boş, en az ${need} gerekli. Yer açıp tekrar deneyin."
    }

    private fun formatMb(bytes: Long): String {
        if (bytes < 1024L * 1024L) return "${bytes / 1024} KB"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024) String.format(java.util.Locale.US, "%.1f GB", mb / 1024.0)
        else String.format(java.util.Locale.US, "%.0f MB", mb)
    }
}

/** Depolama alanı yetersiz olduğunda fırlatılır (deterministik — tekrar denemek anlamsız). */
class InsufficientStorageException(message: String) : IllegalStateException(message)

/** Cihazın boş alanını okuma soyutlaması (testlerde taklit edilebilir). */
fun interface FreeSpaceProvider {
    /** Hedef birimdeki boş bayt; bilinmiyorsa -1. */
    fun availableBytes(): Long
}
