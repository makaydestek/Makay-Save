package com.makay.save.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Çeviri tablosunun tutarlılığı: anahtarlar boş olmamalı, İngilizce değerler benzersiz Türkçe anahtarlara bağlı olmalı. */
class L10nCoverageTest {

    @Test
    fun everyKeyHasNonBlankTranslation() {
        L10n.en.forEach { (k, v) ->
            assertTrue("Boş anahtar", k.isNotBlank())
            assertTrue("Boş çeviri: $k", v.isNotBlank())
        }
        L10n.enLong.forEach { (k, v) ->
            assertTrue("Boş anahtar", k.isNotBlank())
            assertTrue("Boş çeviri: $k", v.isNotBlank())
        }
    }

    @Test
    fun shortTableHasCoreScreens() {
        val required = listOf(
            "Ana Sayfa", "Hesaplar", "Galeri", "İndirilenler", "Ayarlar", "Geçmiş",
            "Bağlantıyı Çöz", "Yapıştır", "Yenile", "Güvenlik", "Hakkında",
            "Tamamlandı", "Başarısız", "İndiriliyor", "Seçili", "Seç", "Aç", "Sil", "Geri", "İndirilenler"
        )
        required.forEach { key ->
            assertTrue("Çeviri eksik: $key", L10n.en.containsKey(key))
        }
    }

    @Test
    fun translateRespectsLanguageFlag() {
        assertEquals("Ayarlar", Translate.key("Ayarlar", english = false))
        assertEquals("Settings", Translate.key("Ayarlar", english = true))
        assertEquals("Bilinmeyen metin", Translate.key("Bilinmeyen metin", english = true))
    }
}
