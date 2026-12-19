package com.makay.save.util

import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Sessiz hataları toplayan hafif günlükçü (uygulama çökmez, log satırı yazar).
 * Ayrıca son 200 kaydı bellekte halka tamponunda tutar; kullanıcı "Hata raporu paylaş"
 * ile bu kayıtları cihaz/tanılama bilgisiyle birlikte dışa aktarabilir.
 */
object SoftErrorLogger {
    private const val TAG = "MakaySave"
    private const val MAX_LOGS = 200

    private val recent = ArrayDeque<String>(MAX_LOGS)
    private val lock = Any()

    private fun record(level: String, tag: String, message: String, t: Throwable?) {
        runCatching {
            val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            val line = "$time $level [$tag] $message" + (t?.let { " — ${it.javaClass.simpleName}: ${it.message ?: ""}" } ?: "")
            synchronized(lock) {
                if (recent.size >= MAX_LOGS) recent.removeFirst()
                recent.addLast(line)
            }
        }
    }

    fun warn(tag: String, message: String, t: Throwable? = null) {
        runCatching {
            if (t != null) Log.w(TAG, "[$tag] $message", t) else Log.w(TAG, "[$tag] $message")
        }
        record("WARN", tag, message, t)
    }

    fun debug(tag: String, message: String) {
        runCatching { Log.d(TAG, "[$tag] $message") }
        record("DEBUG", tag, message, null)
    }

    /** Son günlük kayıtlarının kopyası (en eski → en yeni). */
    fun snapshot(): List<String> = synchronized(lock) { recent.toList() }

    /** Günlük tamponunu temizler. */
    fun clearRecent() = synchronized(lock) { recent.clear() }
}
