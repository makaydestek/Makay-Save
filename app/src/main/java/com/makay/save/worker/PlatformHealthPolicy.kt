package com.makay.save.worker

import android.content.Context

/**
 * Platform çözümleme sağlığı: üst üste başarısız çözümlemeler "platform yapısı değişti
 * olabilir" sinyali sayılır ve kullanıcıya güncelleme önerisi göstermek için kullanılır.
 * Saf karar mantığı [PlatformHealthPolicy] içinde test edilir.
 */
object PlatformHealthPolicy {

    const val FAILURE_THRESHOLD = 3

    fun nextFailures(previous: Int, ok: Boolean): Int = if (ok) 0 else previous + 1

    fun isDegraded(failures: Int): Boolean = failures >= FAILURE_THRESHOLD
}

/** Platform sağlık sayaçlarının cihazda kalıcı olarak tutulduğu küçük depo (hassas veri değil). */
class PlatformHealthStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("platform_health", Context.MODE_PRIVATE)

    fun failures(platformId: String): Int = prefs.getInt("f_$platformId", 0)

    fun record(platformId: String, ok: Boolean): Int {
        val next = PlatformHealthPolicy.nextFailures(failures(platformId), ok)
        prefs.edit().putInt("f_$platformId", next).apply()
        return next
    }

    fun degradedPlatforms(): Set<String> {
        val out = mutableSetOf<String>()
        prefs.all.forEach { (k, v) ->
            if (k.startsWith("f_") && v is Int && PlatformHealthPolicy.isDegraded(v)) {
                out.add(k.removePrefix("f_"))
            }
        }
        return out
    }

    fun clear(platformId: String) {
        prefs.edit().remove("f_$platformId").apply()
    }
}
