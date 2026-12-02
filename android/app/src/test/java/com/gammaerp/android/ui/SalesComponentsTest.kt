package com.gammaerp.android.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gammaerp.android.data.KpiMode
import com.gammaerp.android.data.Sale
import com.gammaerp.android.ui.sales.KpiModeToggle
import com.gammaerp.android.ui.sales.SaleCard
import com.gammaerp.android.ui.theme.GammaErpTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SalesComponentsTest {

    @get:Rule
    val compose = createComposeRule()

    private val sale = Sale(
        id = "sale-1",
        orderLabel = "ORD-12",
        createdAt = "2026-11-26T10:15:00Z",
        customerName = "Rahim Uddin",
        customerPhone = "01711111111",
        customerAddress = "Mirpur 10, Dhaka",
        deliveryMethod = "Steadfast",
        totalCents = 125_000,
        dueCents = 0,
        codCents = 125_000,
        items = listOf(),
    )

    @Test
    fun saleCard_showsOrderCustomerAndTotal() {
        compose.setContent {
            GammaErpTheme(darkTheme = false) {
                SaleCard(sale = sale, onOpen = {}, onReverse = {})
            }
        }
        compose.onNodeWithText("ORD-12").assertIsDisplayed()
        compose.onNodeWithText("Rahim Uddin").assertIsDisplayed()
        compose.onNodeWithText("01711111111").assertIsDisplayed()
        compose.onNodeWithText("Steadfast").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("৳1,250").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun saleCard_overflowMenuOffersSupportedActions() {
        compose.setContent {
            GammaErpTheme(darkTheme = false) {
                SaleCard(sale = sale, onOpen = {}, onReverse = {})
            }
        }
        compose.onNodeWithContentDescription("Order actions for ORD-12").performClick()
        compose.onNodeWithText("View order").assertIsDisplayed()
        compose.onNodeWithText("Delete / cancel order").assertIsDisplayed()
    }

    @Test
    fun saleCard_reverseIsHiddenForSettledCodOrders() {
        val settled = sale.copy(payoutId = "payout-1")
        compose.setContent {
            GammaErpTheme(darkTheme = false) {
                SaleCard(sale = settled, onOpen = {}, onReverse = {})
            }
        }
        compose.onNodeWithContentDescription("Order actions for ORD-12").performClick()
        compose.onNodeWithText("View order").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("Delete / cancel order").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun kpiToggle_isAnEyeIconThatFlipsCountAndAmount() {
        var mode by mutableStateOf(KpiMode.COUNT)
        compose.setContent {
            GammaErpTheme(darkTheme = false) {
                KpiModeToggle(mode = mode, onChange = { mode = it })
            }
        }
        compose.onNodeWithContentDescription("Show amounts").assertIsDisplayed()
        compose.onNodeWithTag("kpi-mode-toggle")
            .assertHasClickAction()
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(KpiMode.AMOUNT, mode)
        compose.onNodeWithContentDescription("Show quantities").assertIsDisplayed()

        compose.onNodeWithTag("kpi-mode-toggle")
            .assertHasClickAction()
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(KpiMode.COUNT, mode)
        compose.onNodeWithContentDescription("Show amounts").assertIsDisplayed()
    }
}
