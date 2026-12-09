package com.gammaerp.android.ui

import com.gammaerp.android.ui.navigation.appDestinations
import com.gammaerp.android.ui.navigation.bottomBarDestinations
import com.gammaerp.android.ui.navigation.moreDestinations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The owner picks the bottom bar, so these tests pin the default choice and the
 * rule that every other screen stays reachable from More.
 */
class AppNavigationTest {

    @Test
    fun defaultBarHoldsTheFourMainTabs() {
        val bar = bottomBarDestinations(emptyList()).map { it.label }
        assertEquals(listOf("Dashboard", "Sales", "Products", "Ledger"), bar)
    }

    @Test
    fun chosenKeysDriveTheBarInCatalogOrder() {
        val bar = bottomBarDestinations(listOf("expenses", "ledger")).map { it.label }
        assertEquals(listOf("Ledger", "Expenses"), bar)
    }

    @Test
    fun unknownKeysAreIgnored() {
        val bar = bottomBarDestinations(listOf("ledger", "gone")).map { it.label }
        assertEquals(listOf("Ledger"), bar)
    }

    @Test
    fun everyOtherScreenStaysUnderMore() {
        val more = moreDestinations(emptyList()).map { it.label }
        listOf(
            "Purchases",
            "Expenses",
            "Customers & suppliers",
            "Courier payouts",
            "Activity log",
            "Settings",
        ).forEach { label ->
            assertTrue("$label must stay reachable from More", more.contains(label))
        }
        assertFalse(more.contains("Dashboard"))
    }

    @Test
    fun moneyAndTransferScreensLiveInTheLedger() {
        val labels = appDestinations.map { it.label }
        assertFalse("Money in and out now live in the Ledger", labels.contains("Other payments"))
        assertFalse("Transfers now live in the Ledger", labels.contains("Transfers"))
        assertTrue(labels.contains("Ledger"))
    }
}
