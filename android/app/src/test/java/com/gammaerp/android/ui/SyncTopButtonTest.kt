package com.gammaerp.android.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gammaerp.android.ui.components.SyncTopButton
import com.gammaerp.android.ui.theme.GammaErpTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SyncTopButtonTest {

    @get:Rule
    val compose = createComposeRule()

    private var setupOpened = false
    private var synced = false

    private fun show(chrome: AppChrome) {
        compose.setContent {
            CompositionLocalProvider(LocalAppChrome provides chrome) {
                GammaErpTheme(darkTheme = false) { SyncTopButton() }
            }
        }
    }

    @Test
    fun unlinkedPhoneOpensSetupInsteadOfSyncing() {
        show(AppChrome(syncJoined = false, onOpenSync = { setupOpened = true }, onSyncNow = { synced = true }))
        compose.onNodeWithContentDescription("Set up sync").performClick()
        assertTrue(setupOpened)
        assertFalse(synced)
    }

    @Test
    fun linkedPhoneSyncsInOneTap() {
        show(AppChrome(syncJoined = true, onOpenSync = { setupOpened = true }, onSyncNow = { synced = true }))
        compose.onNodeWithContentDescription("Sync now").performClick()
        assertTrue(synced)
        assertFalse(setupOpened)
    }
}
