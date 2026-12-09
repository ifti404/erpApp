package com.gammaerp.android.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gammaerp.android.ui.auth.SetupDraft
import com.gammaerp.android.ui.auth.ShopSetupWizard
import com.gammaerp.android.ui.theme.GammaErpTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ShopSetupTest {

    @get:Rule
    val compose = createComposeRule()

    private var draft: SetupDraft? = null

    private fun showWizard() {
        compose.setContent {
            GammaErpTheme(darkTheme = false) {
                ShopSetupWizard(
                    busy = false,
                    error = null,
                    onFinish = { draft = it },
                )
            }
        }
    }

    @Test
    fun setupExplainsOfflineUseAndNeedsAShopName() {
        showWizard()

        compose.onNodeWithText("Set up your shop").assertIsDisplayed()
        compose.onNodeWithText("Works with no internet. Link a second phone at the end if you want them shared.")
            .assertIsDisplayed()
        compose.onNodeWithText("Step 1 of 7 · Shop").assertIsDisplayed()
        compose.onNodeWithTag("setup-next").assertIsNotEnabled()

        compose.onNodeWithTag("setup-shop").performTextInput("Gamma Store")
        compose.onNodeWithTag("setup-owner").performTextInput("Ayesha")
        compose.onNodeWithTag("setup-next").assertIsEnabled().performClick()

        compose.onNodeWithText("Step 2 of 7 · Money").assertIsDisplayed()
    }

    @Test
    fun wizardCollectsTheWholeShopBeforeFinishing() {
        showWizard()

        compose.onNodeWithTag("setup-shop").performTextInput("Gamma Store")
        compose.onNodeWithTag("setup-owner").performTextInput("Ayesha")
        compose.onNodeWithTag("setup-next").performScrollTo().performClick()
        compose.onNodeWithText("Step 2 of 7 · Money").assertExists()

        compose.onNodeWithTag("setup-account").performScrollTo().performTextInput("Shop cash")
        compose.onNodeWithTag("setup-opening").performScrollTo().performTextInput("5000")
        compose.onNodeWithTag("setup-next").performScrollTo().performClick()
        compose.onNodeWithText("Step 3 of 7 · Delivery methods").assertExists()

        compose.onNodeWithTag("setup-partner").performScrollTo().performTextInput("Steadfast")
        compose.onNodeWithTag("setup-add-partner").performScrollTo().performClick()
        // The pickup list already holds Self Pickup; add one more non-courier way.
        compose.onNodeWithTag("setup-pickup").performScrollTo().performTextClearance()
        compose.onNodeWithTag("setup-pickup").performTextInput("Home delivery")
        compose.onNodeWithTag("setup-add-pickup").performScrollTo().performClick()
        compose.onNodeWithTag("setup-next").performScrollTo().performClick()
        compose.onNodeWithText("Step 4 of 7 · Expense categories").assertExists()

        compose.onNodeWithTag("setup-category").performScrollTo().performTextInput("Rent")
        compose.onNodeWithTag("setup-add-category").performScrollTo().performClick()
        compose.onNodeWithTag("setup-next").performScrollTo().performClick()
        compose.onNodeWithText("Step 5 of 7 · App lock").assertExists()

        compose.onNodeWithTag("setup-lock").performScrollTo().performClick()
        compose.onNodeWithTag("setup-next").performScrollTo().performClick()
        compose.onNodeWithText("Step 6 of 7 · Order prefix").assertExists()

        compose.onNodeWithTag("setup-prefix").performScrollTo().performTextClearance()
        compose.onNodeWithTag("setup-prefix").performTextInput("GS")
        compose.onNodeWithTag("setup-next").performScrollTo().performClick()
        compose.onNodeWithText("Step 7 of 7 · How it runs").assertExists()
        compose.onNodeWithTag("setup-start").performScrollTo().performClick()

        val finished = draft
        assertNotNull(finished)
        assertEquals("Gamma Store", finished!!.shopName)
        assertEquals("Ayesha", finished.ownerName)
        assertEquals("Shop cash", finished.accountName)
        // Typed as taka; stored as cents.
        assertEquals(500_000L, finished.openingCents)
        assertEquals(listOf("Steadfast"), finished.deliveryPartners)
        assertEquals(listOf("Rent"), finished.expenseCategories)
        assertTrue(finished.lockEnabled)
        assertEquals("GS", finished.orderPrefix)
        assertEquals(listOf("Self Pickup", "Home delivery"), finished.pickupNames)
        assertFalse(finished.online)
    }
}
