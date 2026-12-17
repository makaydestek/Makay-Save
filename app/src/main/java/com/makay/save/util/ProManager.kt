package com.makay.save.util

import android.content.Context
import com.makay.save.BuildConfig
import java.security.MessageDigest

/**
 * Pro kapısı (MakayCleaner ile aynı mantık).
 * `BuildConfig.PRO_GATING_ENABLED` false iken tüm özellikler ücretsizdir.
 * Açıldığında `local.properties` içindeki `PRO_UNLOCK_CODE_SHA256` (büyük harfli kodun SHA-256'sı)
 * ile doğrulama yapılır; düz metin kod kaynakta tutulmaz.
 */
object ProManager {

    private const val PREFS = "pro_prefs"
    private const val KEY_UNLOCKED = "pro_unlocked"

    /** Pro kapısı etkin mi? */
    fun isGatingEnabled(): Boolean = BuildConfig.PRO_GATING_ENABLED

    /** Kapı kapalıysa her zaman true (tüm özellikler açık). */
    fun isPro(context: Context): Boolean {
        if (!isGatingEnabled()) return true
        return context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_UNLOCKED, false)
    }

    /** Kullanıcının girdiği kodu doğrular; başarılıysa kilidi açar. */
    fun unlock(context: Context, code: String): Boolean {
        if (!isGatingEnabled()) return true
        val expected = BuildConfig.PRO_UNLOCK_CODE_SHA256.trim().lowercase()
        if (expected.length != 64) return false
        val actual = sha256Hex(code.trim().uppercase())
        if (actual != expected) return false
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_UNLOCKED, true).apply()
        return true
    }

    fun lock(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_UNLOCKED, false).apply()
    }

    private fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }
}
