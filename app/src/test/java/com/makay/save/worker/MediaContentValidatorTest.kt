package com.makay.save.worker

import com.makay.save.data.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * İndirme emniyet ağı: sunucu medya yerine giriş sayfası (HTML), hata JSON'u ya da
 * logo boyutunda küçük bir asset döndürürse kayıt yapılmamalıdır.
 */
class MediaContentValidatorTest {

    // ------------------------------------------------------------------
    // Content-Type doğrulaması
    // ------------------------------------------------------------------

    @Test
    fun htmlContentTypeIsRejected() {
        val v = MediaContentValidator.validateHeaders("text/html; charset=utf-8", 50_000, MediaType.PHOTO)
        assertFalse(v.ok)
        assertTrue(v.reason!!.contains("web sayfası"))
    }

    @Test
    fun jsonContentTypeIsRejected() {
        val v = MediaContentValidator.validateHeaders("application/json", 200, MediaType.VIDEO)
        assertFalse(v.ok)
    }

    @Test
    fun mediaContentTypesAreAccepted() {
        assertTrue(MediaContentValidator.validateHeaders("image/jpeg", 250_000, MediaType.PHOTO).ok)
        assertTrue(MediaContentValidator.validateHeaders("video/mp4", 5_000_000, MediaType.VIDEO).ok)
        assertTrue(MediaContentValidator.validateHeaders("audio/mp4", 500_000, MediaType.AUDIO).ok)
        assertTrue(MediaContentValidator.validateHeaders("image/gif", 900_000, MediaType.GIF).ok)
    }

    @Test
    fun missingOrOctetStreamContentTypeIsAccepted() {
        // CDN'ler bazen Content-Type göndermez ya da generic octet-stream döner
        assertTrue(MediaContentValidator.validateHeaders(null, -1L, MediaType.PHOTO).ok)
        assertTrue(MediaContentValidator.validateHeaders("", -1L, MediaType.VIDEO).ok)
        assertTrue(MediaContentValidator.validateHeaders("application/octet-stream", 100_000, MediaType.PHOTO).ok)
    }

    @Test
    fun stronglyMismatchedContentTypeIsRejected() {
        val v = MediaContentValidator.validateHeaders("video/mp4", 5_000_000, MediaType.PHOTO)
        assertFalse(v.ok)
    }

    // ------------------------------------------------------------------
    // Boyut alt sınırı (logo/ikon tespiti)
    // ------------------------------------------------------------------

    @Test
    fun tinyImageIsRejectedAsPossibleLogo() {
        // Instagram logosu PNG'leri ~5-15 KB'tır; gerçek fotoğraflar çok daha büyüktür
        val v = MediaContentValidator.validateHeaders("image/png", 6_000, MediaType.PHOTO)
        assertFalse(v.ok)
        assertTrue(v.reason!!.contains("küçük"))
    }

    @Test
    fun smallButValidImagePasses() {
        assertTrue(MediaContentValidator.validateHeaders("image/jpeg", 45_000, MediaType.PHOTO).ok)
    }

    @Test
    fun unknownContentLengthSkipsSizeCheck() {
        assertTrue(MediaContentValidator.validateHeaders("image/png", -1L, MediaType.PHOTO).ok)
        assertTrue(MediaContentValidator.validateHeaders("image/png", 0L, MediaType.PHOTO).ok)
    }

    @Test
    fun tinyAudioPassesLowerThreshold() {
        // Kısa ses/gif 2 KB üstü olabilir; video/ses eşiği daha düşüktür
        assertTrue(MediaContentValidator.validateHeaders("audio/mp4", 4_000, MediaType.AUDIO).ok)
        assertTrue(MediaContentValidator.validateHeaders("video/mp4", 1_000, MediaType.VIDEO).let { !it.ok })
    }

    // ------------------------------------------------------------------
    // Magic byte doğrulaması
    // ------------------------------------------------------------------

    private fun bytes(vararg ints: Int): ByteArray = ints.map { it.toByte() }.toByteArray()

    private fun ascii(s: String): ByteArray = s.toByteArray(Charsets.ISO_8859_1)

    @Test
    fun htmlAndJsonMagicBytesAreRejected() {
        val html = ascii("<!DOCTYPE html><html>")
        val json = ascii("{\"message\":\"login\"}")
        assertFalse(MediaContentValidator.validateMagicBytes(html, MediaType.PHOTO).ok)
        assertFalse(MediaContentValidator.validateMagicBytes(json, MediaType.VIDEO).ok)
    }

    @Test
    fun knownMediaSignaturesPass() {
        // JPEG
        assertTrue(
            MediaContentValidator.validateMagicBytes(
                bytes(0xFF, 0xD8, 0xFF, 0xE0, 0x00, 0x10, 0x4A, 0x46), MediaType.PHOTO
            ).ok
        )
        // PNG
        assertTrue(
            MediaContentValidator.validateMagicBytes(
                bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A), MediaType.PHOTO
            ).ok
        )
        // MP4 (ftyp)
        assertTrue(
            MediaContentValidator.validateMagicBytes(
                bytes(0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70, 0x69, 0x73, 0x6F, 0x6D), MediaType.VIDEO
            ).ok
        )
    }

    @Test
    fun imageExpectedButVideoBytesRejected() {
        val mp4 = bytes(0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70, 0x69, 0x73, 0x6F, 0x6D)
        assertFalse(MediaContentValidator.validateMagicBytes(mp4, MediaType.PHOTO).ok)
    }

    @Test
    fun videoExpectedButImageBytesRejected() {
        val jpeg = bytes(0xFF, 0xD8, 0xFF, 0xE0, 0x00, 0x10, 0x4A, 0x46, 0x49, 0x46)
        assertFalse(MediaContentValidator.validateMagicBytes(jpeg, MediaType.VIDEO).ok)
    }

    @Test
    fun unknownOrShortSignaturesAreNotBlocked() {
        // Her CDN standart imza kullanmaz; yanlış pozitif engellenmemeli
        val unknown = bytes(0x01, 0x02, 0x03, 0x04, 0x05, 0x06)
        assertEquals(true, MediaContentValidator.validateMagicBytes(unknown, MediaType.PHOTO).ok)
        assertEquals(true, MediaContentValidator.validateMagicBytes(ByteArray(2), MediaType.VIDEO).ok)
        assertEquals(true, MediaContentValidator.validateMagicBytes(null, MediaType.AUDIO).ok)
    }
    // ------------------------------------------------------------------
    // Nihai boyut doğrulaması (chunked yanıtlar)
    // ------------------------------------------------------------------

    @Test
    fun finalSizeRejectsTinyChunkedImage() {
        val v = MediaContentValidator.validateFinalSize(4_000, MediaType.PHOTO)
        assertFalse(v.ok)
        assertTrue(v.reason!!.contains("küçük"))
    }

    @Test
    fun finalSizeAcceptsNormalImage() {
        assertTrue(MediaContentValidator.validateFinalSize(120_000, MediaType.PHOTO).ok)
        assertTrue(MediaContentValidator.validateFinalSize(3_000, MediaType.VIDEO).ok)
    }

    @Test
    fun finalSizeRejectsTinyVideo() {
        assertFalse(MediaContentValidator.validateFinalSize(500, MediaType.VIDEO).ok)
    }
}
