package com.makay.save.util

import android.util.Log

/** Sessiz hataları toplayan hafif günlükçü (uygulama çökmez, log satırı yazar). */
object SoftErrorLogger {
    private const val TAG = "MakaySave"

    fun warn(tag: String, message: String, t: Throwable? = null) {
        runCatching {
            if (t != null) Log.w(TAG, "[$tag] $message", t) else Log.w(TAG, "[$tag] $message")
        }
    }

    fun debug(tag: String, message: String) {
        runCatching { Log.d(TAG, "[$tag] $message") }
    }
}
