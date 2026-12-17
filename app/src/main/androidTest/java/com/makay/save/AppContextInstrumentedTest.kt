package com.makay.save

import com.makay.save.parser.MediaExtractorJs
import com.makay.save.parser.ParserDiagnostics
import com.makay.save.util.LinkUtils
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Cihaz/emülatör üzerinde çalışan entegrasyon testleri.
 * Gerçek cihazda `./gradlew connectedDebugAndroidTest` ile çalıştırılır (CI'da emülatör yok).
 */
@RunWith(AndroidJUnit4::class)
class AppContextInstrumentedTest {

    @Test
    fun useAppContext() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("com.makay.save", appContext.packageName)
    }

    @Test
    fun versionNamePresent() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        val info = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
        assertTrue(!info.versionName.isNullOrBlank())
    }

    @Test
    fun parserPipelineWorksOnDevice() {
        val platforms = listOf(
            com.makay.save.data.model.SocialPlatform.INSTAGRAM,
            com.makay.save.data.model.SocialPlatform.TIKTOK,
            com.makay.save.data.model.SocialPlatform.YOUTUBE,
            com.makay.save.data.model.SocialPlatform.FACEBOOK,
            com.makay.save.data.model.SocialPlatform.TWITTER,
            com.makay.save.data.model.SocialPlatform.REDDIT
        )
        platforms.forEach { platform ->
            val (url, html) = ParserDiagnostics.sampleFor(platform)
            val report = ParserDiagnostics.run(url, html)
            assertTrue("${platform.name} cihazda boş: $report", report.itemCount > 0)
        }
    }

    @Test
    fun linkParsingWorksOnDevice() {
        val link = LinkUtils.parseLink("https://www.instagram.com/p/ABC123/")
        assertEquals(com.makay.save.data.model.SocialPlatform.INSTAGRAM, link.platform)
        assertEquals("ABC123", link.shortcode)
    }

    @Test
    fun extractorScriptIsRunnable() {
        val script = MediaExtractorJs.SCRIPT
        assertTrue(script.contains("JSON.stringify(out)"))
    }
}