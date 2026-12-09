package com.gammaerp.android.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gammaerp.android.ui.navigation.appDestinations
import com.gammaerp.android.ui.theme.GammaErpTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * A portrait phone is the only place the bottom bar is drawn, so these tests
 * run at phone size and pin two things: every item keeps a thumb-sized width,
 * and a bar with every destination still renders.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-port-xhdpi")
class BottomBarPortraitTest {

    @get:Rule
    val compose = createComposeRule()

    private fun showBar(keys: List<String> = emptyList()) {
        compose.setContent {
            val nav = rememberNavController()
            CompositionLocalProvider(LocalAppChrome provides AppChrome(bottomBarKeys = keys)) {
                GammaErpTheme(darkTheme = false) { AppBottomBar(nav, keys) }
            }
        }
    }

    private fun widthOf(tag: String): Float {
        val bounds = compose.onNodeWithTag(tag).getBoundsInRoot()
        return bounds.right.value - bounds.left.value
    }

    @Test
    fun defaultBarGivesEveryItemAThumbSizedWidth() {
        showBar()
        listOf("bar:dashboard", "bar:sales", "bar:products", "bar:ledger", "bar:more").forEach { tag ->
            compose.onNodeWithTag(tag).assertIsDisplayed()
            val width = widthOf(tag)
            assertTrue("$tag was ${width}dp wide", width >= 72f)
        }
    }

    @Test
    fun anOverfullBarScrollsInsteadOfSquashingItems() {
        showBar(appDestinations.map { it.key })
        appDestinations.forEach { destination ->
            compose.onNodeWithTag("bar:${destination.key}").assertExists()
        }
        compose.onNodeWithTag("bar:dashboard").assertIsDisplayed()
        val width = widthOf("bar:dashboard")
        assertTrue("bar item was ${width}dp wide", width >= 72f)
    }

    @Test
    fun barKeepsOnlyTheChosenDestinations() {
        showBar(listOf("ledger", "expenses"))
        compose.onNodeWithTag("bar:ledger").assertIsDisplayed()
        compose.onNodeWithTag("bar:expenses").assertIsDisplayed()
        compose.onNodeWithTag("bar:dashboard").assertDoesNotExist()
        compose.onNodeWithTag("bar:more").assertIsDisplayed()
    }
}
