package com.gammaerp.android.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The bottom bar holds four tabs and the More sheet holds the rest. These names
 * moved twice in two releases, so they are pinned here.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AppNavigationTest {

    private val labels = extraDestinations.map { it.label }

    @Test
    fun moreSheetLeadsWithTheFourMoneySections() {
        val firstFour = labels.take(4)
        assertTrue(firstFour.containsAll(listOf("Purchases", "Expenses", "Courier payouts", "Transfers")))
    }

    @Test
    fun removedScreensAreGoneFromTheMenu() {
        assertFalse("Day close was removed in 1.8.2", labels.contains("Day close"))
        assertFalse(
            "Import & export lives in Settings only",
            labels.any { it.contains("Import", ignoreCase = true) },
        )
    }

    @Test
    fun everythingElseStaysReachable() {
        listOf("Customers & suppliers", "Other payments", "Settings", "Activity log").forEach { label ->
            assertTrue("$label must stay reachable from More", labels.contains(label))
        }
    }
}
