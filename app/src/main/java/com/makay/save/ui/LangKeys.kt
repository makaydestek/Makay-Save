package com.makay.save.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.makay.save.util.Lang

/**
 * Tüm ekran metinlerinin iki dilli (TR/EN) çeviri yardımcıları.
 * - [tr] : Anahtar çevirisi — `tr("Ayarlar")` → İngilizce'de "Settings"; tabloda yoksa olduğu gibi döner.
 * - [loc]: İki dilli serbest metin — `loc("Bağlantı yok", "No link")` (dinamik metinler için).
 */
object Translate {
    fun key(key: String, english: Boolean): String {
        if (!english) return key
        L10n.en[key]?.let { return it }
        L10n.enLong[key]?.let { return it }
        return key
    }
}

/** Anahtar çevirisi: `tr("Ayarlar")` */
fun tr(key: String): String = Translate.key(key, Lang.isEnglish())

/** Bağlam diline göre anahtar çevirisi: `tr(context, "Ayarlar")` */
fun tr(context: Context?, key: String): String = Translate.key(key, Lang.isEnglish(context))

/** Dil değişikliğini hemen uygulamak için Activity'yi yeniden başlatır. */
fun restartForLanguage(context: Context) {
    runCatching { (context as? android.app.Activity)?.recreate() }
}

/** İki dilli serbest metin: `loc("TR", "EN")` (dinamik metinler için). */
@Composable
fun loc(trText: String, enText: String): String {
    val context = LocalContext.current
    return Lang.t(trText, enText, context)
}
