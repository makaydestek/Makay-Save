package com.makay.save.util

import android.content.Context
import android.content.Intent
import android.os.Build
import com.makay.save.BuildConfig

/**
 * Kullanıcının "Hata raporu paylaş" eylemi için tanılama paketi üretir.
 * İçerik: uygulama sürümü, cihaz/Android bilgisi, ayar özeti, son günlük kayıtları.
 * Gizlilik: çerez değerleri, kullanıcı adı/şifre ve dosya içerikleri rapora KONULMAZ;
 * yalnızca URL'lerin host kısmı ve günlük satırları yer alır (URL'ler kısaltılır).
 */
object SupportBundle {

    fun build(context: Context, extra: String = ""): String {
        val sb = StringBuilder()
        sb.appendLine("MakaySave Hata Raporu")
        sb.appendLine("Sürüm: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        sb.appendLine("Cihaz: ${Build.MANUFACTURER} ${Build.MODEL}")
        sb.appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        sb.appendLine("Zaman: ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date())}")
        sb.appendLine()
        if (extra.isNotBlank()) {
            sb.appendLine("--- Ek bilgi ---")
            sb.appendLine(extra)
            sb.appendLine()
        }
        sb.appendLine("--- Son günlük kayıtları ---")
        val logs = SoftErrorLogger.snapshot()
        if (logs.isEmpty()) sb.appendLine("(kayıt yok)")
        else logs.forEach { sb.appendLine(redact(it)) }
        return sb.toString()
    }

    /** URL'lerdeki sorgu ve yolları kısaltır, olası hassas parçaları maskeler. */
    fun redact(line: String): String {
        var s = line
        // Uzun URL'leri yalnızca şema+host olarak kısalt
        s = Regex("""https?://[^\s]+""").replace(s) { m ->
            val u = m.value
            val host = runCatching { java.net.URI(u).host }.getOrNull()
            if (host != null) "https://$host/…" else "https://…"
        }
        // sessionid / token benzeri değerleri maskele
        s = Regex("""(?i)(sessionid|auth_token|csrftoken|xs|sid_tt|li_at)=([^;,\s]+)""").replace(s, "$1=***")
        return s
    }

    /** Raporu paylaşma intent'i (ACTION_SEND, metin). */
    fun shareIntent(context: Context, report: String): Intent {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "MakaySave ${BuildConfig.VERSION_NAME} hata raporu")
            putExtra(Intent.EXTRA_TEXT, report)
        }
        return Intent.createChooser(send, "Hata raporunu paylaş")
    }
}
