package com.makay.save.ui

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList

/** Uygulama ekranları — tek back stack ile gezinilir. */
sealed interface AppScreen {
    data object Home : AppScreen
    data object Accounts : AppScreen
    data object Downloads : AppScreen
    data object Gallery : AppScreen
    data object Settings : AppScreen
    data object History : AppScreen
    data class LinkResult(val url: String) : AppScreen
    data class WebLogin(val platformId: String, val nextUrl: String? = null) : AppScreen
    data class WebBrowse(val url: String, val platformId: String) : AppScreen
    data class MediaViewer(val itemId: String) : AppScreen
    data class ProfileScan(val url: String, val platformId: String) : AppScreen
    data object Lock : AppScreen
    data object Pro : AppScreen
    data object Legal : AppScreen
}

/** Tek back stack ile ekran gezinmesi. */
class AppNavigator(start: AppScreen = AppScreen.Home) {
    private val stack: SnapshotStateList<AppScreen> = mutableStateListOf(start)

    val current: AppScreen
        get() = stack.lastOrNull() ?: AppScreen.Home

    val canPop: Boolean
        get() = stack.size > 1

    /** Compose recomposition tetiklemek için stack boyutu. */
    val depth: Int
        get() = stack.size

    fun navigate(screen: AppScreen) {
        if (stack.lastOrNull() == screen) return
        stack.add(screen)
    }

    fun replace(screen: AppScreen) {
        if (stack.isEmpty()) stack.add(screen) else stack[stack.lastIndex] = screen
    }

    fun resetTo(screen: AppScreen) {
        stack.clear()
        stack.add(screen)
    }

    fun pop(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        return true
    }

    fun popTo(screen: AppScreen): Boolean {
        val idx = stack.indexOfLast { it == screen }
        if (idx < 0) return false
        while (stack.lastIndex > idx) stack.removeAt(stack.lastIndex)
        return true
    }

    /** Kök ekrana dönüp verilen sekmeye gider (tab geçişleri için). */
    fun resetToTab(tab: AppScreen) {
        stack.clear()
        stack.add(tab)
    }
}
