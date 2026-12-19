package com.makay.save.worker

/**
 * HTTP Range ile kaldığı yerden devam (resume) için saf karar mantığı.
 * Ağ kesintisi / uygulama kapanması sonrası yarım kalan `.part` dosyası kullanılır:
 * `Range: bytes=<offset>-` + mümkünse `If-Range: <ETag|Last-Modified>` gönderilir.
 * Sunucu aralığı desteklemezse (200) veya doğrulayıcı değiştiyse baştan başlanır.
 */
object ResumePolicy {

    /** Kısmi dosya uzunluğuna göre `Range` başlığı (0 veya negatifse null — baştan indir). */
    fun rangeHeader(offset: Long): String? = if (offset > 0) "bytes=$offset-" else null

    /** `If-Range` için en güvenilir doğrulayıcı: ETag öncelikli, yoksa Last-Modified. */
    fun ifRangeValidator(etag: String?, lastModified: String?): String? {
        val e = etag?.trim()?.takeIf { it.isNotEmpty() }
        if (e != null) return e
        return lastModified?.trim()?.takeIf { it.isNotEmpty() }
    }

    /**
     * `Content-Range: bytes 100-199/1000` başlığından toplam boyutu çıkarır.
     * `bytes * /1000` (416 yanıtı) biçiminde de toplam döner; bulunamazsa null.
     */
    fun parseTotalFromContentRange(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val slash = header.lastIndexOf('/')
        if (slash < 0) return null
        return header.substring(slash + 1).trim().toLongOrNull()?.takeIf { it > 0 }
    }

    /** `Content-Range: bytes 100-199/1000` başlığından başlangıç ofseti (aralık başlangıcı). */
    fun parseStartFromContentRange(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val m = Regex("""bytes\s+(\d+)-""").find(header) ?: return null
        return m.groupValues[1].toLongOrNull()
    }

    /**
     * Yanıt koduna göre gerçekten hangi ofsetten itibaren yazılacağını döner.
     * 206 ise istenen ofset korunur; 200 ise sunucu aralığı yok saymıştır → baştan.
     */
    fun effectiveOffset(requestedOffset: Long, statusCode: Int): Long =
        if (statusCode == 206 && requestedOffset > 0) requestedOffset else 0L

    /** Sunucu 416 (Range Not Satisfiable) döndüğünde kısmi dosya baştan mı indirilmeli? */
    fun shouldRestartAfter416(offset: Long, totalFromContentRange: Long?): Boolean {
        // Kısmi dosya zaten toplam boyuta eşitse yeniden indirmek anlamsız; yine de baştan
        // denemekten zarar gelmez (dosya bozuk olabilir). Her durumda kısmi dosya silinir.
        return offset > 0
    }
}
