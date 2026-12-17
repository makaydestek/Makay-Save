package com.makay.save.worker

/** İndirme hatalarında yeniden deneme davranışını belirler (test edilebilir saf mantık). */
object DownloadRetryPolicy {

    /** Yeniden denemenin anlamlı olduğu HTTP kodları: geçici sunucu / sınırlama hataları. */
    fun isRetryableHttp(code: Int): Boolean = when (code) {
        408, 425, 429 -> true
        in 500..599 -> true
        else -> false
    }

    /**
     * Oturum (çerez) ile yeniden denemenin işe yarayabileceği kodlar.
     * Bu durumlarda düz istemci başarısız olunca oturumlu istemci (authedClient) ile tekrar denenir.
     */
    fun isAuthRecoverable(code: Int): Boolean = code in setOf(401, 403, 407, 410)

    /** Denemeler arası bekleme (ms): üstel ama sınırlı. */
    fun delayForAttempt(attempt: Int): Long = (1200L * attempt).coerceIn(1200L, 6000L)

    /** Toplam deneme sayısı. */
    const val MAX_ATTEMPTS = 3
}
