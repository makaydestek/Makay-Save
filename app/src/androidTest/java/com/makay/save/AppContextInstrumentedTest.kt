package com.makay.save

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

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
}
