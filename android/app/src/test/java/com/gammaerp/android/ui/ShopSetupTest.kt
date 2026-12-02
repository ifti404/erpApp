package com.gammaerp.android.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gammaerp.android.ui.auth.ShopSetupScreen
import com.gammaerp.android.ui.theme.GammaErpTheme
import org.junit.Assert.assertEquals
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

    private var shop = ""
    private var owner = ""
    private var submitted = false

    @Test
    fun setupExplainsOfflineUseAndNeedsAShopName() {
        compose.setContent {
            GammaErpTheme(darkTheme = false) {
                ShopSetupScreen(
                    busy = false,
                    error = null,
                    onCreate = { name, ownerName ->
                        shop = name
                        owner = ownerName
                        submitted = true
                    },
                )
            }
        }

        compose.onNodeWithText("Set up your shop").assertIsDisplayed()
        compose.onNodeWithText("On this phone only. No account, no internet.").assertIsDisplayed()
        compose.onNodeWithTag("setup-start").assertIsNotEnabled()

        compose.onNodeWithTag("setup-shop").performTextInput("Gamma Store")
        compose.onNodeWithTag("setup-owner").performTextInput("Ayesha")
        compose.onNodeWithTag("setup-start").assertIsEnabled().performClick()

        assertTrue(submitted)
        assertEquals("Gamma Store", shop)
        assertEquals("Ayesha", owner)
    }

    @Test
    fun setupShowsTheValidationMessage() {
        compose.setContent {
            GammaErpTheme(darkTheme = false) {
                ShopSetupScreen(busy = false, error = "Give the shop a name.", onCreate = { _, _ -> })
            }
        }
        compose.onNodeWithText("Give the shop a name.").assertIsDisplayed()
    }
}
