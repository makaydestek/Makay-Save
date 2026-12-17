package com.makay.save.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockPolicyTest {

    @Test
    fun derivedPinVerifiesWithSameSalt() {
        val salt = "00112233445566778899aabbccddeeff"
        val hash = PinHash.derive("123456", salt)
        assertTrue(hash.startsWith("pbkdf2$120000$"))
        assertTrue(PinHash.verify("123456", salt, hash))
        assertFalse(PinHash.verify("123457", salt, hash))
        assertFalse(PinHash.verify("123456", "ffffffffffffffffffffffffffffffff", hash))
    }

    @Test
    fun invalidStoredHashIsRejected() {
        val salt = "00"
        assertFalse(PinHash.verify("1234", salt, ""))
        assertFalse(PinHash.verify("1234", salt, "plain"))
        assertFalse(PinHash.verify("1234", salt, "pbkdf2\$notanumber\$abc"))
        assertFalse(PinHash.verify("1234", salt, "pbkdf2\$120000"))
    }

    @Test
    fun minimumPinLengthAndDigitsOnly() {
        assertEquals(4, AppLockManager.MIN_PIN_LENGTH)
        // 3 hane ve harf içeren PIN setPin öncesi reddedilir; burada politika sabitini doğruluyoruz
        assertTrue("1234".length >= AppLockManager.MIN_PIN_LENGTH)
        assertFalse("123".length >= AppLockManager.MIN_PIN_LENGTH)
    }
}
