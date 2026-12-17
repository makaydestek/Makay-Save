package com.makay.save.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppNavigatorTest {

    @Test
    fun navigateAndPopRestoresPrevious() {
        val nav = AppNavigator(AppScreen.Home)
        nav.navigate(AppScreen.Accounts)
        nav.navigate(AppScreen.Settings)
        assertEquals(AppScreen.Settings, nav.current)
        assertTrue(nav.pop())
        assertEquals(AppScreen.Accounts, nav.current)
        assertTrue(nav.pop())
        assertEquals(AppScreen.Home, nav.current)
        assertFalse(nav.pop())
    }

    @Test
    fun resetToClearsStack() {
        val nav = AppNavigator(AppScreen.Home)
        nav.navigate(AppScreen.Downloads)
        nav.navigate(AppScreen.Settings)
        nav.resetTo(AppScreen.Home)
        assertEquals(AppScreen.Home, nav.current)
        assertEquals(1, nav.depth)
    }

    @Test
    fun linkResultRoundTrip() {
        val nav = AppNavigator(AppScreen.Home)
        nav.navigate(AppScreen.LinkResult("https://www.instagram.com/p/ABC/"))
        nav.navigate(AppScreen.MediaViewer("item_1"))
        assertEquals(AppScreen.MediaViewer("item_1"), nav.current)
        assertTrue(nav.pop())
        assertEquals(AppScreen.LinkResult("https://www.instagram.com/p/ABC/"), nav.current)
    }

    @Test
    fun galleryIsReachableAsTab() {
        val nav = AppNavigator(AppScreen.Home)
        nav.navigate(AppScreen.Gallery)
        assertEquals(AppScreen.Gallery, nav.current)
        nav.resetTo(AppScreen.Home)
        assertEquals(1, nav.depth)
    }

    @Test
    fun webLoginReplacedByBrowse() {
        val nav = AppNavigator(AppScreen.Home)
        nav.navigate(AppScreen.WebLogin("instagram"))
        nav.replace(AppScreen.WebBrowse("https://www.instagram.com/explore/", "instagram"))
        assertEquals(AppScreen.WebBrowse("https://www.instagram.com/explore/", "instagram"), nav.current)
        assertEquals(2, nav.depth)
    }
}
