package com.makay.save.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.makay.save.util.SoftErrorLogger

/**
 * Oturum çerezleri ve hassas ayarlar için şifreli depo (Android Keystore).
 * Keystore açılamazsa uygulama çökmez; düz SharedPreferences'e düşer ve
 * [isEncryptionAvailable] false olur. Bu durumda kullanıcı uyarılır.
 */
class SecureStorage(context: Context) {

    private val appContext = context.applicationContext

    private val prefs: SharedPreferences =
        encryptedPrefs(appContext) ?: appContext.getSharedPreferences(FALLBACK_FILE, Context.MODE_PRIVATE)

    val isEncryptionAvailable: Boolean get() = encryptedPrefs(appContext) != null

    fun saveString(key: String, value: String, commit: Boolean = false) {
        val e = prefs.edit().putString(key, value)
        if (commit) e.commit() else e.apply()
    }

    fun getString(key: String, defaultValue: String = ""): String =
        runCatching { prefs.getString(key, defaultValue) }.getOrNull() ?: defaultValue

    fun saveInt(key: String, value: Int, commit: Boolean = false) {
        val e = prefs.edit().putInt(key, value)
        if (commit) e.commit() else e.apply()
    }

    fun getInt(key: String, defaultValue: Int = 0): Int =
        runCatching { prefs.getInt(key, defaultValue) }.getOrNull() ?: defaultValue

    fun saveBoolean(key: String, value: Boolean, commit: Boolean = false) {
        val e = prefs.edit().putBoolean(key, value)
        if (commit) e.commit() else e.apply()
    }

    fun getBoolean(key: String, defaultValue: Boolean = false): Boolean =
        runCatching { prefs.getBoolean(key, defaultValue) }.getOrNull() ?: defaultValue

    fun saveLong(key: String, value: Long, commit: Boolean = false) {
        val e = prefs.edit().putLong(key, value)
        if (commit) e.commit() else e.apply()
    }

    fun getLong(key: String, defaultValue: Long = 0L): Long =
        runCatching { prefs.getLong(key, defaultValue) }.getOrNull() ?: defaultValue

    fun remove(key: String, commit: Boolean = false) {
        val e = prefs.edit().remove(key)
        if (commit) e.commit() else e.apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val TAG = "SecureStorage"
        private const val ENCRYPTED_FILE = "makay_save_secure"
        private const val FALLBACK_FILE = "makay_save_secure_fallback"

        @Volatile
        private var cachedEncrypted: SharedPreferences? = null

        @Volatile
        private var initAttempted = false

        private fun encryptedPrefs(context: Context): SharedPreferences? {
            if (initAttempted) return cachedEncrypted
            synchronized(this) {
                if (initAttempted) return cachedEncrypted
                cachedEncrypted = createEncrypted(context)
                if (cachedEncrypted == null) {
                    // Anahtar geçersizleşmiş / dosya bozulmuş olabilir: şifreli dosyayı
                    // sıfırlayıp bir kez daha dene (eski oturumlar kaybolur, ayarlar yeniden kurulur).
                    runCatching {
                        SoftErrorLogger.warn(TAG, "Şifreli depo açılamadı; sıfırlanıp yeniden denenecek")
                        context.getSharedPreferences(ENCRYPTED_FILE, Context.MODE_PRIVATE).edit().clear().commit()
                    }
                    cachedEncrypted = createEncrypted(context)
                }
                if (cachedEncrypted == null) {
                    SoftErrorLogger.warn(TAG, "EncryptedSharedPreferences açılamadı; düz depo kullanılacak")
                }
                initAttempted = true
                return cachedEncrypted
            }
        }

        private fun createEncrypted(context: Context): SharedPreferences? = runCatching {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                ENCRYPTED_FILE,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrNull()
    }
}
