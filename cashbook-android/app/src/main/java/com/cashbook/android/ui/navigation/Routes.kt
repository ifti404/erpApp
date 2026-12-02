package com.cashbook.android.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Savings
import androidx.compose.ui.graphics.vector.ImageVector

enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Home", Icons.Filled.Home),
    SAVINGS("savings", "Savings", Icons.Filled.Savings),
    LEDGER("ledger", "Ledger", Icons.AutoMirrored.Filled.ReceiptLong),
}
