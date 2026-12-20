package com.makay.save.util

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Sessiz hataları toplayan hafif günlükçü (uygulama çökmez, log satırı yazar).
 * Son [MAX_LOGS] kaydı bellekte halka tamponunda tutar ve aynı zamanda `filesDir/makay_log.txt`
 * dosyasına yazar; böylece süreç kapansa / uygulama çökse bile tanılama kayıtları korunur ve
 * kullanıcı "Hata raporunu paylaş" ile dışa aktarabilir.
 */
object SoftErrorLogger {
    private const val TAG = "MakaySave"
    private const val MAX_LOGS = 400
    private const val FILE_NAME = "makay_log.txt"

    private val recent = ArrayDeque<String>(MAX_LOGS)
    private val lock = Any()
    @Volatile
    private var logFile: File? = null

    /** Uygulama başlangıcında çağrılır: önceki oturumun günlüklerini yükler, çökme yakalayıcıyı kurar. */
    fun init(context: Context) {
        runCatching {
            val f = File(context.applicationContext.filesDir, FILE_NAME)
            logFile = f
            if (f.isFile) {
                val lines = f.readLines().takeLast(MAX_LOGS)
                synchronized(lock) {
                    recent.clear()
                    recent.addAll(lines)
                }
            }
        }
        installCrashHandler()
    }

    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is CrashHandler) return
        Thread.setDefaultUncaughtExceptionHandler(CrashHandler(previous))
    }

    private class CrashHandler(private val previous: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, throwable: Throwable) {
            runCatching {
                val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
                val stack = throwable.stackTrace.take(12).joinToString(" ← ") { "${it.className}.${it.methodName}:${it.lineNumber}" }
                val line = "$time CRASH [${thread.name}] ${throwable.javaClass.simpleName}: ${throwable.message ?: ""} @ $stack"
                synchronized(lock) {
                    if (recent.size >= MAX_LOGS) recent.removeFirst()
                    recent.addLast(line)
                    logFile?.let { f -> runCatching { f.appendText(line + "\n") } }
                }
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun record(level: String, tag: String, message: String, t: Throwable?) {
        runCatching {
            val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            val line = "$time $level [$tag] $message" + (t?.let { " — ${it.javaClass.simpleName}: ${it.message ?: ""}" } ?: "")
            synchronized(lock) {
                if (recent.size >= MAX_LOGS) recent.removeFirst()
                recent.addLast(line)
                logFile?.let { f -> runCatching { f.appendText(line + "\n") } }
            }
            // Dosya çok büyürse kırp (yalnızca son MAX_LOGS satır kalsın)
            val f = logFile
            if (f != null && f.length() > 96_000L) {
                runCatching {
                    val tail = f.readLines().takeLast(MAX_LOGS)
                    f.writeText(tail.joinToString("\n", postfix = "\n"))
                }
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

    /** Günlük tamponunu (bellek + dosya) temizler. */
    fun clearRecent() = synchronized(lock) {
        recent.clear()
        runCatching { logFile?.delete() }
    }
}
