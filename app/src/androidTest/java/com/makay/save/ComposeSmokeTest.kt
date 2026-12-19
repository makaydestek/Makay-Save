package com.makay.save

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.makay.save.ui.EmptyState
import com.makay.save.ui.AppIcons
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Cihaz/emülatör üzerinde çalışan basit Compose UI smoke testi.
 * `./gradlew connectedDebugAndroidTest` veya CI'daki "Cihaz testi (emülatör)" işi ile çalışır.
 */
@RunWith(AndroidJUnit4::class)
class ComposeSmokeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun emptyStateRendersTitle() {
        composeRule.setContent {
            EmptyState(icon = AppIcons.Home, title = "Test başarılı", subtitle = "alt başlık")
        }
        composeRule.onNodeWithText("Test başarılı").assertIsDisplayed()
    }

    @Test
    fun basicTextIsDisplayed() {
        composeRule.setContent { Text("MakaySave") }
        composeRule.onNodeWithText("MakaySave").assertIsDisplayed()
    }
}
