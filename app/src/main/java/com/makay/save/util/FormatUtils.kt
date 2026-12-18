package com.makay.save.util

import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FormatUtils {

    private val decimal = DecimalFormat("#.##")

    fun bytes(bytes: Long): String = when {
        bytes < 0 -> "?"
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${decimal.format(bytes / 1024.0)} KB"
        bytes < 1024 * 1024 * 1024 -> "${decimal.format(bytes / (1024.0 * 1024.0))} MB"
        else -> "${decimal.format(bytes / (1024.0 * 1024.0 * 1024.0))} GB"
    }

    fun dateTime(millis: Long): String =
        SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(millis))

    fun dateOnly(millis: Long): String =
        SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(millis))

    fun relativeTime(millis: Long, now: Long = System.currentTimeMillis()): String {
        val diff = now - millis
        return when {
            diff < 60_000L -> "az önce"
            diff < 3_600_000L -> "${diff / 60_000L} dk önce"
            diff < 86_400_000L -> "${diff / 3_600_000L} sa önce"
            diff < 7 * 86_400_000L -> "${diff / 86_400_000L} gün önce"
            else -> dateOnly(millis)
        }
    }

    /**
     * Dosya adı için güvenli hale getirir (uzunluk sınırı dahil).
     * Türkçe karakterleri korur; yalnızca dosya sisteminde yasaklı karakterleri değiştirir.
     */
    fun sanitizeFileName(name: String, maxLength: Int = 80): String {
        val cleaned = name.replace(Regex("""[\\/:*?"<>|\r\n\t]+"""), "_")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trim('.', ' ')
        return cleaned.take(maxLength).ifBlank { "makay_media" }
    }

    /** "1,2M beğeni" / "842K takipçi" gibi sayısal metni Long'a çevirir. */
    fun parseCount(text: String?): Long? {
        val raw = text?.trim()?.lowercase() ?: return null
        val number = Regex("([0-9]+(?:[.,][0-9]+)?)").find(raw)?.groupValues?.getOrNull(1) ?: return null
        val base = number.replace(',', '.').toDoubleOrNull() ?: return null
        return when {
            raw.contains('m') -> (base * 1_000_000).toLong()
            raw.contains('k') -> (base * 1_000).toLong()
            raw.contains('b') -> (base * 1_000_000_000L).toLong()
            else -> base.toLong()
        }
    }
}

