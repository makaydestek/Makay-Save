package com.makay.save.util

import org.junit.Assert.assertEquals
import org.junit.Test

class LangTest {

    @Test
    fun trTextIsDefault() {
        Lang.set(null, Lang.Lang.TR)
        assertEquals("Merhaba", Lang.t("Merhaba", "Hello"))
    }

    @Test
    fun englishSwitchReturnsEnglish() {
        Lang.set(null, Lang.Lang.EN)
        assertEquals("Hello", Lang.t("Merhaba", "Hello"))
        Lang.set(null, Lang.Lang.TR)
        assertEquals("Merhaba", Lang.t("Merhaba", "Hello"))
    }
}
