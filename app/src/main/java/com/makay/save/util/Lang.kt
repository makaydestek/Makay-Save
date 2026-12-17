package com.makay.save.util

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * Uygulama içi dil yöneticisi (Türkçe / İngilizce).
 * Android 13+ sistem dil ayarı ve uygulama içi seçim bu sınıf üzerinden yönetilir.
 */
object Lang {
    enum class Lang(val code: String, val display: String) {
        TR("tr", "Türkçe"),
        EN("en", "English")
    }

    private const val PREFS = "lang_prefs"
    private const val KEY = "lang_code"

    @Volatile
    private var current: Lang = Lang.TR

    fun init(context: Context) {
        val saved = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)
        current = Lang.entries.firstOrNull { it.code == saved } ?: Lang.TR
    }

    fun current(): Lang = current

    fun set(context: Context?, lang: Lang) {
        current = lang
        val prefs = context?.applicationContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs?.edit()?.putString(KEY, lang.code)?.apply()
    }

    /** İki dilli metin seçimi: uygulama içi dil İngilizce ise [en], değilse [tr]. */
    fun t(tr: String, en: String, context: Context? = null): String =
        if (current == Lang.EN || context?.resources?.configuration?.locales?.get(0)?.language == "en") en else tr

    /** Yeni bir Configuration üretir (Activity.recreate + attachBaseContext için). */
    fun wrap(context: Context): Context {
        val config = Configuration(context.resources.configuration)
        config.setLocale(Locale.forLanguageTag(current.code))
        return context.createConfigurationContext(config)
    }
}
