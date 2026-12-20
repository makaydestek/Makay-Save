package com.makay.save.util

import android.content.Context
import android.content.Intent
import android.os.Build
import com.makay.save.BuildConfig
import com.makay.save.data.model.DownloadRecord
import com.makay.save.net.Http
import com.makay.save.net.SessionAuthPolicy

/**
 * Kullanıcının "Teşhis → Paylaş" eylemi için tanılama paketi üretir.
 * İçerik: uygulama sürümü, cihaz/Android bilgisi, oturum durumu (yalnızca var/yok),
 * son çözümleme özeti, indirme sayaçları ve son günlük kayıtları.
 * Gizlilik: çerez DEĞERLERİ, kullanıcı adı/şifre ve dosya içerikleri rapora KONULMAZ;
 * URL'ler host'a kısaltılır, token benzeri değerler maskelenir.
 */
object SupportBundle {

    /** Son bağlantı çözümlemesinin kısa özeti (hata ayıklama için). */
    data class ResolveInfo(
        val platformId: String,
        val kind: String,
        val itemCount: Int,
        val problemCode: String?,
        val errorMessage: String?,
        val requiresLogin: Boolean,
        val sessionLinked: Boolean,
        val timestamp: Long = System.currentTimeMillis()
    )

    @Volatile
    var lastResolve: ResolveInfo? = null

    fun build(context: Context, extra: String = ""): String {
        val sb = StringBuilder()
        sb.appendLine("MakaySave Hata Raporu")
        sb.appendLine("Sürüm: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        sb.appendLine("Cihaz: ${Build.MANUFACTURER} ${Build.MODEL}")
        sb.appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        sb.appendLine("WebView: ${WebViewInfo.currentVersionName() ?: "bilinmiyor"}")
        sb.appendLine("Zaman: ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date())}")
        sb.appendLine()

        val app = context.applicationContext as? com.makay.save.MakaySaveApplication
        if (app != null) {
            sb.appendLine("--- Oturum durumu (değerler gizli) ---")
            listOf("instagram", "tiktok", "facebook", "twitter", "youtube", "pinterest", "reddit", "linkedin", "snapchat", "threads")
                .forEach { p ->
                    sb.appendLine("$p: bağlı=${app.sessionStore.hasSession(p)}")
                }
            sb.appendLine("Şifreli depo: ${app.sessionStore.isEncryptionAvailable}")
            sb.appendLine("Instagram UA: ${Http.instagramUserAgent?.take(80) ?: "-"}")
            val recs = app.downloadsRepo.records.value
            sb.appendLine(
                "İndirmeler: toplam=${recs.size} tamam=${recs.count { it.status == DownloadRecord.STATUS_DONE }} " +
                    "başarısız=${recs.count { it.status == DownloadRecord.STATUS_FAILED }} " +
                    "kuyrukta=${recs.count { it.status == DownloadRecord.STATUS_QUEUED || it.status == DownloadRecord.STATUS_RUNNING }}"
            )
            sb.appendLine()
        }

        lastResolve?.let { r ->
            sb.appendLine("--- Son çözümleme ---")
            sb.appendLine("platform=${r.platformId} tür=${r.kind} medya=${r.itemCount} teşhis=${r.problemCode ?: "-"} " +
                "requiresLogin=${r.requiresLogin} oturumBağlı=${r.sessionLinked}")
            sb.appendLine("hata=${redact(r.errorMessage ?: "-")}")
            sb.appendLine()
        }

        if (extra.isNotBlank()) {
            sb.appendLine("--- Ek bilgi ---")
            sb.appendLine(extra)
            sb.appendLine()
        }
        sb.appendLine("--- Son günlük kayıtları ---")
        val logs = SoftErrorLogger.snapshot()
        if (logs.isEmpty()) sb.appendLine("(kayıt yok)")
        else logs.takeLast(120).forEach { sb.appendLine(redact(it)) }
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
