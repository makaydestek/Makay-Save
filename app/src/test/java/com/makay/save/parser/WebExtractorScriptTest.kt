package com.makay.save.parser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** JS çıkarıcısının sözdizimsel temel denetimleri (parantez dengesi, anahtar kelimeler). */
class WebExtractorScriptTest {

    @Test
    fun scriptHasBalancedBracesAndReturnsJson() {
        val script = MediaExtractorJs.SCRIPT
        assertTrue(script.contains("JSON.stringify(out)"))
        assertTrue(script.contains("pageUrl: location.href"))
        assertTrue(script.contains("addMedia"))
        assertTrue(script.contains("addPost"))
        assertTrue(script.contains("performance.getEntriesByType"))

        var depth = 0
        var inString = false
        var quote = ' '
        var escaped = false
        script.forEach { ch ->
            if (inString) {
                if (escaped) escaped = false
                else if (ch == '\\') escaped = true
                else if (ch == quote) inString = false
            } else {
                when (ch) {
                    '"', '\'', '`' -> { inString = true; quote = ch }
                    '{' -> depth++
                    '}' -> depth--
                }
            }
        }
        assertTrue("Parantez dengesi bozuk: $depth", depth == 0)
    }

    @Test
    fun noUnescapedUnicodeSequenceInRawString() {
        // `\u0026` JS içinde gerçek "&" dönüşümü için iki ters bölüyle gelmelidir
        assertFalse(MediaExtractorJs.SCRIPT.contains("\"\\\u0026\""))
    }
}
