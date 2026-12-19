package com.makay.save.util

/**
 * Profil tarama döngüsünün ne zaman duracağına karar veren saf politika.
 *
 * Eski davranış sabit 18 kaydırmayla sınırlıydı; büyük profillerin tamamı listelenemiyordu.
 * Yeni yaklaşım:
 *  - Üst sınır 60 kaydırma (sonsuz döngüye karşı güvence)
 *  - Durgunluk: üst üste 4 kaydırmada yeni gönderi gelmiyorsa (sayfa sonu / yükleme durdu) dur
 *  - Toplanan gönderi sayısı 1000'i aşarsa dur (bellek koruması)
 */
object ProfileScanPolicy {

    const val MAX_SCROLL_STEPS = 60
    const val MAX_STAGNANT_STEPS = 4
    const val MAX_POSTS = 1000

    fun shouldContinue(step: Int, stagnantSteps: Int, foundCount: Int): Boolean {
        if (step >= MAX_SCROLL_STEPS) return false
        if (stagnantSteps >= MAX_STAGNANT_STEPS) return false
        if (foundCount >= MAX_POSTS) return false
        return true
    }

    /** Yeni kaydırma sayısını günceller: yeni gönderi geldiyse durgunluk sıfırlanır. */
    fun nextStagnant(currentStagnant: Int, previousCount: Int, newCount: Int): Int =
        if (newCount > previousCount) 0 else currentStagnant + 1

    /** Kullanıcıya gösterilecek durum metni için kısa neden. */
    fun stopReason(step: Int, stagnantSteps: Int, foundCount: Int): String? = when {
        foundCount >= MAX_POSTS -> "Gönderi sınırına ulaşıldı"
        stagnantSteps >= MAX_STAGNANT_STEPS -> "Sayfa sonu"
        step >= MAX_SCROLL_STEPS -> "Kaydırma sınırına ulaşıldı"
        else -> null
    }
}
