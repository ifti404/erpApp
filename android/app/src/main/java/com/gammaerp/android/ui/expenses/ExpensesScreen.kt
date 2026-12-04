package com.gammaerp.android.ui.expenses

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gammaerp.android.data.WalletData
import com.gammaerp.android.data.local.ProofFiles
import com.gammaerp.android.domain.formatDateTime
import com.gammaerp.android.domain.money
import com.gammaerp.android.domain.parseAmount
import com.gammaerp.android.domain.quantityLabel
import com.gammaerp.android.ui.components.AccountChannelFields
import com.gammaerp.android.ui.components.AmountField
import com.gammaerp.android.ui.components.DropdownField
import com.gammaerp.android.ui.components.FlowPills
import com.gammaerp.android.ui.components.PrimaryFab
import com.gammaerp.android.ui.components.ProofField
import com.gammaerp.android.ui.components.EmptyState
import com.gammaerp.android.ui.components.ErrorState
import com.gammaerp.android.ui.components.FormSheet
import com.gammaerp.android.ui.components.CopyIconButton
import com.gammaerp.android.ui.components.LoadingState
import com.gammaerp.android.ui.components.ScreenScaffold
import com.gammaerp.android.ui.components.StatGrid
import com.gammaerp.android.ui.components.StatItem
import com.gammaerp.android.ui.components.TransactionDateTimeField

@Composable
fun ExpensesScreen(
    onBack: () -> Unit,
    viewModel: ExpensesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var categoryFilter by remember { mutableStateOf("All") }
    val categories = listOf("All") + state.page.expenses.map { it.category }.distinct().sorted()
    val shown = if (categoryFilter == "All") state.page.expenses else state.page.expenses.filter { it.category == categoryFilter }
    val shownNetCents = shown.sumOf { it.netCents }

    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        snackbar.showSnackbar(notice)
        viewModel.clearNotice()
    }

    ScreenScaffold(
        title = "Expenses",
        onBack = onBack,
        snackbarHostState = snackbar,
        floatingActionButton = { PrimaryFab("New expense", viewModel::openCreate) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.error != null) {
                item(key = "error") { ErrorState(state.error ?: "", viewModel::load) }
            }
            item(key = "stats") {
                StatGrid(
                    items = listOf(
                        StatItem("Expenses", money(state.page.totalCents), quantityLabel(state.page.count, "entry", "entries")),
                        StatItem("Shown", money(shownNetCents), quantityLabel(shown.size, "entry", "entries")),
                    ),
                )
            }
            item(key = "categories") {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    categories.forEach { category ->
                        FilterChip(
                            selected = categoryFilter == category,
                            onClick = { categoryFilter = category },
                            label = { Text(category) },
                        )
                    }
                }
            }
            if (state.loading && state.page.expenses.isEmpty()) {
                item(key = "loading") { LoadingState() }
            }
            if (!state.loading && state.page.expenses.isEmpty()) {
                item(key = "empty") {
                    EmptyState("No expenses yet", "Record rent, transport, packaging and more.")
                }
            }
            if (!state.loading && state.page.expenses.isNotEmpty() && shown.isEmpty()) {
                item(key = "empty-filter") {
                    EmptyState("Nothing in this category", "Pick another category or All.")
                }
            }
            items(shown, key = { it.id }) { expense ->
                val context = LocalContext.current
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(expense.category, style = MaterialTheme.typography.titleSmall)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${expense.id} · ${formatDateTime(expense.createdAt)}" +
                                        if (expense.note.isNotBlank()) " · ${expense.note}" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    modifier = Modifier.weight(1f),
                                )
                                CopyIconButton(expense.id, "Expense ID")
                            }
                            FlowPills(
                                accountName = expense.accountName,
                                channelName = expense.channelName,
                                chargeCents = expense.chargeCents,
                            )
                            if (expense.proofPath.isNotBlank()) {
                                TextButton(onClick = {
                                    if (!ProofFiles.open(context, expense.proofPath)) {
                                        Toast.makeText(context, "No app on this phone can open that proof.", Toast.LENGTH_SHORT).show()
                                    }
                                }) {
                                    Text("View payment proof")
                                }
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(money(expense.netCents), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }

    if (state.createOpen) {
        ExpenseSheet(
            wallets = state.wallets,
            categories = state.categories,
            busy = state.busy,
            formError = state.formError,
            onDismiss = viewModel::closeCreate,
            onSave = viewModel::create,
        )
    }
}

@Composable
private fun ExpenseSheet(
    wallets: WalletData,
    categories: List<String>,
    busy: Boolean,
    formError: String?,
    onDismiss: () -> Unit,
    onSave: (String, Long, String, Long, Long, Int?, Int?, String, String) -> Unit,
) {
    var category by remember(categories) { mutableStateOf(categories.firstOrNull().orEmpty()) }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var discount by remember { mutableStateOf("") }
    var charge by remember { mutableStateOf("") }
    var createdAt by remember { mutableStateOf(java.time.Instant.now().toString()) }
    var accountId by remember { mutableStateOf<Int?>(wallets.accounts.firstOrNull()?.id) }
    var channelId by remember { mutableStateOf<Int?>(null) }
    var proof by remember { mutableStateOf("") }
    val amountCents = parseAmount(amount) ?: 0L
    val discountCents = (parseAmount(discount) ?: 0L).coerceIn(0L, amountCents)
    val chargeCents = parseAmount(charge) ?: 0L

    FormSheet(
        title = "New expense",
        onDismiss = onDismiss,
        primaryLabel = "Save expense",
        onPrimary = {
            onSave(category, amountCents, note.trim(), discountCents, chargeCents, accountId, channelId, createdAt, proof)
        },
        primaryEnabled = amountCents > 0 && category.isNotBlank(),
        busy = busy,
    ) {
        TransactionDateTimeField(createdAt, onChange = { createdAt = it })
        if (categories.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                "No expense categories yet. Add them in Settings before recording an expense.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(12.dp))
        DropdownField(
            label = "Category",
            options = categories,
            selected = category,
            optionLabel = { it },
            onSelect = { category = it },
        )
        Spacer(Modifier.height(12.dp))
        AmountField(label = "Amount", value = amount, onValueChange = { amount = it })
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AmountField(
                label = "Discount",
                value = discount,
                onValueChange = { discount = it },
                modifier = Modifier.weight(1f),
            )
            AmountField(
                label = "Extra charge",
                value = charge,
                onValueChange = { charge = it },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(12.dp))
        AccountChannelFields(
            wallets = wallets,
            accountId = accountId,
            channelId = channelId,
            onAccount = {
                accountId = it
                channelId = null
            },
            onChannel = { channelId = it },
            accountLabel = "Paid from",
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Net cost ${money((amountCents - discountCents + chargeCents).coerceAtLeast(0))}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("Note") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        ProofField(value = proof, onPicked = { proof = it }, onCleared = { proof = "" })
        if (formError != null) {
            Spacer(Modifier.height(8.dp))
            Text(formError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}
