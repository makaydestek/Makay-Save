package com.makay.save.worker

import com.makay.save.data.model.MediaType

/** İndirme içeriği doğrulaması başarısız olduğunda fırlatılır (HTML yerine medya, logo boyutu vb.). */
class MediaValidationException(message: String) : IllegalStateException(message)

/**
 * İndirme sırasında sunucunun döndürdüğü içeriği kaydetmeden önce doğrulayan emniyet ağı.
 *
 * Ayrıştırıcılar ne kadar iyi filtrelenirse filtrelensin, platformlar zamanla değişir:
 * bir "medya" URL'si aslında giriş sayfası (HTML), hata JSON'u ya da Instagram logosu gibi
 * küçük bir statik asset olabilir. Bu doğrulayıcı üç kontrol yapar:
 *
 *  1. **Content-Type**: medya türüyle uyumlu olmalı; text/html / application/json reddedilir.
 *  2. **Boyut**: biliniyorsa içerik uzunluğu makul alt sınırın üzerinde olmalı
 *     (logo/ikon asset'leri genelde < 10 KB'tır; gerçek fotoğraf/video çok daha büyüktür).
 *  3. **Magic byte'lar**: akışın ilk baytları bilinen bir medya imzası taşımalı;
 *     HTML/JSON/metin cevapları burada yakalanır.
 *
 * Tüm kontroller saf (pure) fonksiyonlardır; birim testi [MediaContentValidatorTest] ile yapılır.
 */
object MediaContentValidator {

    /** Görseller için alt sınır: 10 KB altı dosya fotoğraf değil, ikon/logo/avatar olabilir. */
    const val MIN_IMAGE_BYTES: Long = 10L * 1024

    /** Video/ses/GIF için alt sınır (etiketli GIF'ler ve kısa sesler küçük olabilir). */
    const val MIN_OTHER_BYTES: Long = 2L * 1024

    data class Verdict(val ok: Boolean, val reason: String? = null) {
        companion object {
            val PASS = Verdict(true)
            fun fail(reason: String) = Verdict(false, reason)
        }
    }

    /**
     * Yanıt başlıklarını doğrular.
     *
     * @param contentType Yanıtın Content-Type değeri (boş/null olabilir; CDN'ler bazen göndermez).
     * @param contentLength Yanıtın Content-Length değeri (-1 = bilinmiyor).
     * @param expected Beklenen medya türü (kayıttan).
     */
    fun validateHeaders(contentType: String?, contentLength: Long, expected: MediaType): Verdict {
        val ct = contentType?.trim()?.lowercase().orEmpty()

        // 1) Açıkça medya olmayan türler: giriş sayfası / hata yanıtı
        if (ct.contains("text/html") || ct.contains("application/json") ||
            ct.contains("text/plain") || ct.contains("application/xhtml")
        ) {
            return Verdict.fail(
                "Sunucu medya yerine web sayfası döndürdü (platform oturum istiyor olabilir)"
            )
        }

        // 2) Tür uyumu: beklenen tür ile sunucunun bildirdiği tür çelişiyorsa reddet.
        //    "application/octet-stream" ve boş Content-Type'a güvenilir (CDN'ler böyle döner).
        if (ct.isNotEmpty() && ct != "application/octet-stream" && ct != "binary/octet-stream") {
            val mismatch = when (expected) {
                MediaType.PHOTO, MediaType.GIF ->
                    ct.startsWith("video/") || ct.startsWith("audio/") || ct.startsWith("text/")
                MediaType.VIDEO -> ct.startsWith("audio/") || ct.startsWith("text/")
                MediaType.AUDIO -> ct.startsWith("video/") || ct.startsWith("text/")
            }
            if (mismatch) {
                return Verdict.fail("İçerik türü uyumsuz: $ct bekleniyordu (${expected.name.lowercase()})")
            }
        }

        // 3) Boyut alt sınırı: logo/ikon asset'leri çok küçüktür.
        //    Yalnızca sunucu uzunluğu bildirdiyse uygulanır.
        if (contentLength in 1 until minBytesFor(expected)) {
            return Verdict.fail(
                "Dosya çok küçük (${contentLength} bayt) — logo/ikon olabilir, medya kaydedilmedi"
            )
        }
        return Verdict.PASS
    }

    /**
     * Akışın ilk baytlarını (magic byte) doğrular.
     *
     * @param head Akışın ilk baytları (en az 12 bayt önerilir; eksikse kontrol atlanır).
     * @param expected Beklenen medya türü.
     */
    fun validateMagicBytes(head: ByteArray?, expected: MediaType): Verdict {
        if (head == null || head.size < 4) return Verdict.PASS // karar verilemez; engelleme
        val textHead = String(head, 0, minOf(head.size, 16), Charsets.ISO_8859_1).trim()

        // HTML / JSON / yönlendirme metni: medya asla böyle başlamaz
        if (textHead.startsWith("<") || textHead.startsWith("{") || textHead.startsWith("[")) {
            return Verdict.fail("İçerik medya değil, web sayfası/metin döndü")
        }

        val isJpeg = head.size >= 3 && (head[0].toInt() and 0xFF) == 0xFF &&
            (head[1].toInt() and 0xFF) == 0xD8 && (head[2].toInt() and 0xFF) == 0xFF
        val isPng = head.size >= 4 && (head[0].toInt() and 0xFF) == 0x89 && head[1] == 0x50.toByte() &&
            head[2] == 0x4E.toByte() && head[3] == 0x47.toByte()
        val isGif = head.size >= 3 && head[0] == 'G'.code.toByte() && head[1] == 'I'.code.toByte() &&
            head[2] == 'F'.code.toByte()
        val isRiff = head.size >= 4 && head[0] == 'R'.code.toByte() && head[1] == 'I'.code.toByte() &&
            head[2] == 'F'.code.toByte() && head[3] == 'F'.code.toByte() // WEBP (görsel) veya WAV (ses)
        val isWebp = isRiff && head.size >= 12 && String(head, 8, 4, Charsets.ISO_8859_1) == "WEBP"
        val isMp4Family = head.size >= 8 && String(head, 4, 4, Charsets.ISO_8859_1) == "ftyp"
        val isMp3 = head.size >= 3 && (
            (head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte()) ||
                ((head[0].toInt() and 0xFF) == 0xFF && (head[1].toInt() and 0xFF) in 0xFA..0xFF)
            )
        val isOgg = head.size >= 4 && String(head, 0, 4, Charsets.ISO_8859_1) == "OggS"
        val isZip = head.size >= 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() // bazı konteynerler
        val isMpegTs = head.size >= 1 && (head[0].toInt() and 0xFF) == 0x47 // .ts akışları

        val knownMedia = isJpeg || isPng || isGif || isWebp || isRiff || isMp4Family ||
            isMp3 || isOgg || isZip || isMpegTs

        // Bilinen bir imza varsa uyumu kontrol et; bilinmeyen imza engellenmez
        // (her CDN standart imza kullanmaz; yanlış pozitif indirmeyi bozmamalı).
        if (knownMedia) {
            val looksLikeImage = isJpeg || isPng || isGif || isWebp
            val looksLikeAudioVideo = isMp4Family || isMp3 || isOgg || isMpegTs
            when (expected) {
                MediaType.PHOTO, MediaType.GIF ->
                    if (looksLikeAudioVideo && !looksLikeImage) {
                        return Verdict.fail("Görsel beklenirken video/ses içeriği döndü")
                    }
                MediaType.VIDEO, MediaType.AUDIO ->
                    if (looksLikeImage) {
                        return Verdict.fail("Video/ses beklenirken görsel içeriği döndü")
                    }
                }
        }
        return Verdict.PASS
    }

    /**
     * İndirme tamamlandıktan sonra nihai dosya boyutunu doğrular.
     * Özellikle Content-Length göndermeyen (chunked) sunucularda küçük logo/ikon
     * asset'lerinin medya sanılmasını engeller.
     */
    fun validateFinalSize(actualBytes: Long, expected: MediaType): Verdict {
        val min = minBytesFor(expected)
        if (actualBytes < min) {
            return Verdict.fail(
                "Dosya çok küçük (${actualBytes} bayt) — logo/ikon olabilir, medya kaydedilmedi"
            )
        }
        return Verdict.PASS
    }

    private fun minBytesFor(type: MediaType): Long = when (type) {
        MediaType.PHOTO -> MIN_IMAGE_BYTES
        else -> MIN_OTHER_BYTES
    }
}
