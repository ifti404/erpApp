package com.gammaerp.android.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gammaerp.android.ui.components.ProfileMenuButton
import com.gammaerp.android.ui.theme.GammaErpTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ProfileMenuTest {

    @get:Rule
    val compose = createComposeRule()

    private var profileOpened = false
    private var settingsOpened = false

    @Test
    fun profileButton_showsOwnerInitials() {
        compose.setContent {
            GammaErpTheme(darkTheme = false) {
                ProfileMenuButton(
                    chrome = AppChrome(userName = "Ayesha Rahman", shopName = "Gamma Store"),
                )
            }
        }
        compose.onNodeWithText("AR").assertIsDisplayed()
    }

    @Test
    fun profileButton_opensProfileOnly() {
        compose.setContent {
            GammaErpTheme(darkTheme = false) {
                ProfileMenuButton(
                    chrome = AppChrome(
                        userName = "Ayesha Rahman",
                        onOpenProfile = { profileOpened = true },
                        onOpenSettings = { settingsOpened = true },
                    ),
                )
            }
        }
        compose.onNodeWithContentDescription("Profile").performClick()
        assertTrue(profileOpened)
        // Settings and theme moved out of the avatar; the More menu owns them now.
        assertTrue(!settingsOpened)
    }
}
