package com.makay.save.util

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * Uygulama içi dil yöneticisi (Türkçe / İngilizce).
 * Android 13+ sistem dil ayarı ve uygulama içi seçim bu sınıf üzerinden yönetilir.
 * Seçim yapılmadıysa (`current == null`) sistem diline göre karar verilir.
 */
object Lang {
    enum class Lang(val code: String, val display: String) {
        TR("tr", "Türkçe"),
        EN("en", "English")
    }

    private const val PREFS = "lang_prefs"
    private const val KEY = "lang_code"

    @Volatile
    private var current: Lang? = null

    fun init(context: Context) {
        val saved = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)
        current = Lang.entries.firstOrNull { it.code == saved }
    }

    /** Kullanıcının açık seçimi (yoksa null → sistem dili). */
    fun current(): Lang? = current

    fun set(context: Context?, lang: Lang?) {
        current = lang
        val prefs = context?.applicationContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (lang == null) prefs?.edit()?.remove(KEY)?.apply() else prefs?.edit()?.putString(KEY, lang.code)?.apply()
    }

    /**
     * Arayüz İngilizce mi? Önce kullanıcı seçimi, yoksa sistem dili.
     */
    fun isEnglish(context: Context? = null): Boolean {
        current?.let { return it == Lang.EN }
        return context?.resources?.configuration?.locales?.get(0)?.language == "en"
    }

    /** İki dilli metin seçimi: uygulama/sistem dili İngilizce ise [en], değilse [tr]. */
    fun t(tr: String, en: String, context: Context? = null): String =
        if (isEnglish(context)) en else tr

    /** Yeni bir Configuration üretir (Activity.recreate + attachBaseContext için). */
    fun wrap(context: Context): Context {
        val config = Configuration(context.resources.configuration)
        config.setLocale(Locale.forLanguageTag((current ?: Lang.TR).code))
        return context.createConfigurationContext(config)
    }
}
