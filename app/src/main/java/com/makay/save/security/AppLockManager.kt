package com.makay.save.security

import android.content.Context
import android.os.SystemClock
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * PIN + biyometrik uygulama kilidi (MakayCleaner'daki AppLockManager deseninin sadeleştirilmiş hâli).
 * - PIN PBKDF2-HMAC-SHA256 (120.000 tur) + rastgele tuz ile şifreli depoda saklanır.
 * - 5 hatalı denemede üstel bekleme uygulanır.
 * - Biyometrik yalnızca PIN açıkken etkinleştirilebilir.
 */
class AppLockManager(context: Context) {

    private val appContext = context.applicationContext
    private val secure = SecureStorage(appContext)

    companion object {
        private const val KEY_PIN_ENABLED = "pin_enabled"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        private const val KEY_LAST_UNLOCK = "last_unlock_elapsed"
        private const val KEY_FAILED_ATTEMPTS = "failed_attempts"
        private const val KEY_LOCKOUT_UNTIL = "lockout_until_elapsed"

        const val RELOCK_TIMEOUT_MS = 60_000L
        const val MIN_PIN_LENGTH = 4
        private const val MAX_ATTEMPTS_BEFORE_LOCKOUT = 5
        private const val LOCKOUT_STEP_MS = 30_000L
        private const val LOCKOUT_MAX_MS = 15 * 60_000L
    }

    private fun generateSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /** PIN'i kalıcı olarak kurar. Başarısızsa false. */
    fun setPin(pin: String): Boolean {
        if (pin.length < MIN_PIN_LENGTH || pin.any { !it.isDigit() }) return false
        val salt = generateSalt()
        val hash = PinHash.derive(pin, salt)
        return try {
            secure.saveString(KEY_PIN_SALT, salt)
            secure.saveString(KEY_PIN_HASH, hash)
            secure.saveBoolean(KEY_PIN_ENABLED, true, commit = true)
            secure.saveInt(KEY_FAILED_ATTEMPTS, 0)
            secure.saveLong(KEY_LOCKOUT_UNTIL, 0L)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun verifyPin(pin: String): Boolean {
        if (isLockedOut()) return false
        val savedHash = secure.getString(KEY_PIN_HASH)
        val salt = secure.getString(KEY_PIN_SALT)
        if (savedHash.isEmpty() || salt.isEmpty()) return false
        val ok = PinHash.verify(pin, salt, savedHash)
        if (ok) {
            secure.saveInt(KEY_FAILED_ATTEMPTS, 0)
            secure.saveLong(KEY_LOCKOUT_UNTIL, 0L)
            markUnlocked()
        } else {
            registerFailure()
        }
        return ok
    }

    fun removePin() {
        secure.remove(KEY_PIN_HASH, commit = true)
        secure.remove(KEY_PIN_SALT)
        secure.saveBoolean(KEY_PIN_ENABLED, false, commit = true)
        secure.saveBoolean(KEY_BIOMETRIC_ENABLED, false)
        secure.saveInt(KEY_FAILED_ATTEMPTS, 0)
        secure.saveLong(KEY_LOCKOUT_UNTIL, 0L)
    }

    fun isPinEnabled(): Boolean = secure.getBoolean(KEY_PIN_ENABLED, false)

    fun isAnyLockEnabled(): Boolean = isPinEnabled()

    fun setBiometricEnabled(enabled: Boolean): Boolean {
        if (enabled && !isPinEnabled()) return false
        secure.saveBoolean(KEY_BIOMETRIC_ENABLED, enabled)
        return true
    }

    fun isBiometricEnabled(): Boolean = isPinEnabled() && secure.getBoolean(KEY_BIOMETRIC_ENABLED, false)

    fun markUnlocked() {
        secure.saveLong(KEY_LAST_UNLOCK, SystemClock.elapsedRealtime(), commit = true)
    }

    fun shouldLock(): Boolean {
        if (!isAnyLockEnabled()) return false
        val last = secure.getLong(KEY_LAST_UNLOCK, 0L)
        if (last == 0L) return true
        val now = SystemClock.elapsedRealtime()
        val elapsed = now - last
        if (elapsed < 0) return true
        return elapsed > RELOCK_TIMEOUT_MS
    }

    fun lockoutRemainingMs(): Long {
        val until = secure.getLong(KEY_LOCKOUT_UNTIL, 0L)
        if (until <= 0L) return 0L
        return (until - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
    }

    fun isLockedOut(): Boolean = lockoutRemainingMs() > 0L

    private fun registerFailure() {
        val attempts = secure.getInt(KEY_FAILED_ATTEMPTS, 0) + 1
        secure.saveInt(KEY_FAILED_ATTEMPTS, attempts, commit = true)
        if (attempts % MAX_ATTEMPTS_BEFORE_LOCKOUT == 0) {
            val steps = attempts / MAX_ATTEMPTS_BEFORE_LOCKOUT
            val backoff = (LOCKOUT_STEP_MS * steps).coerceAtMost(LOCKOUT_MAX_MS)
            secure.saveLong(KEY_LOCKOUT_UNTIL, SystemClock.elapsedRealtime() + backoff, commit = true)
        }
    }
}

/** PIN hash yardımcıları (PBKDF2-HMAC-SHA256). */
internal object PinHash {
    private const val ITERATIONS = 120_000
    private const val KEY_LENGTH_BITS = 256

    fun derive(pin: String, salt: String, iterations: Int = ITERATIONS): String {
        val hex = pbkdf2Hex(pin, salt, iterations)
        return "pbkdf2\$$iterations\$$hex"
    }

    fun verify(pin: String, salt: String, stored: String): Boolean {
        if (!stored.startsWith("pbkdf2$")) return false
        val parts = stored.split('$')
        if (parts.size != 3) return false
        val iterations = parts[1].toIntOrNull() ?: return false
        val expected = parts[2]
        val actual = pbkdf2Hex(pin, salt, iterations)
        return constantTimeEquals(actual, expected)
    }

    private fun pbkdf2Hex(pin: String, salt: String, iterations: Int): String {
        val spec = PBEKeySpec(pin.toCharArray(), salt.toByteArray(Charsets.UTF_8), iterations, KEY_LENGTH_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        try {
            return factory.generateSecret(spec).encoded.joinToString("") { "%02x".format(it) }
        } finally {
            spec.clearPassword()
        }
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
        return diff == 0
    }
}
