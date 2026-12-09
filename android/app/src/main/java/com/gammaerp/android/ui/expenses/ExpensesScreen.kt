package com.gammaerp.android.ui.expenses

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider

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
import com.gammaerp.android.data.Expense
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
import com.gammaerp.android.ui.components.ReloadOnResume
import com.gammaerp.android.ui.components.KeyValueRow
import com.gammaerp.android.ui.components.LoadingState
import com.gammaerp.android.ui.components.pressScale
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
    // A category added in Settings, or on this sheet, shows as soon as we return.
    ReloadOnResume(viewModel::load)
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
                    onClick = { viewModel.openDetail(expense) },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth().pressScale(),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                expense.id,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            CopyIconButton(expense.id, "Expense ID")
                            Spacer(Modifier.weight(1f))
                            Text(
                                formatDateTime(expense.createdAt),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    expense.category,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                )
                                if (expense.note.isNotBlank()) {
                                    Text(
                                        expense.note,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(money(expense.netCents), style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Spacer(Modifier.height(8.dp))
                        FlowPills(
                            accountName = expense.accountName.ifBlank { "Account not recorded" },
                            channelName = expense.channelName,
                            chargeCents = expense.chargeCents,
                        )
                        val proofNames = ProofFiles.names(expense.proofPath)
                        if (proofNames.isNotEmpty()) {
                            TextButton(onClick = {
                                if (!ProofFiles.openFirst(context, expense.proofPath)) {
                                    Toast.makeText(context, "No app on this phone can open that proof.", Toast.LENGTH_SHORT).show()
                                }
                            }) {
                                Text(ProofFiles.summary(expense.proofPath))
                            }
                        }
                    }
                }
            }
        }
    }

    state.detail?.let { expense ->
        ExpenseDetailSheet(
            expense = expense,
            onEdit = { viewModel.openEdit(expense) },
            onDismiss = viewModel::closeDetail,
        )
    }

    if (state.sheetOpen) {
        ExpenseSheet(
            editing = state.editing,
            wallets = state.wallets,
            categories = state.categories,
            busy = state.busy,
            formError = state.formError,
            onDismiss = viewModel::closeCreate,
            onAddCategory = viewModel::addCategory,
            onSave = { category, amount, note, discount, charge, accountId, channelId, createdAt, proof ->
                if (state.editing == null) {
                    viewModel.create(category, amount, note, discount, charge, accountId, channelId, createdAt, proof)
                } else {
                    viewModel.update(category, amount, note, discount, charge, accountId, channelId, createdAt, proof)
                }
            },
        )
    }
}

@Composable
private fun ExpenseDetailSheet(
    expense: Expense,
    onEdit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    FormSheet(
        title = expense.category,
        onDismiss = onDismiss,
        primaryLabel = "Edit expense",
        onPrimary = onEdit,
    ) {
        Text(formatDateTime(expense.createdAt), style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(10.dp))
        HorizontalDivider()
        Spacer(Modifier.height(10.dp))
        KeyValueRow("Expense ID", expense.id)
        KeyValueRow("Amount", money(expense.amountCents))
        if (expense.discountCents > 0) KeyValueRow("Discount", "− ${money(expense.discountCents)}")
        if (expense.chargeCents > 0) KeyValueRow("Extra charge", "+ ${money(expense.chargeCents)}")
        KeyValueRow("Net cost", money(expense.netCents), emphasize = true)
        KeyValueRow("Paid from", expense.accountName.ifBlank { "Not selected" })
        if (expense.channelName.isNotBlank()) KeyValueRow("Channel", expense.channelName)
        if (expense.note.isNotBlank()) KeyValueRow("Note", expense.note)
        if (expense.proofPath.isNotBlank()) {
            TextButton(onClick = {
                if (!ProofFiles.openFirst(context, expense.proofPath)) {
                    Toast.makeText(context, "No app on this phone can open that proof.", Toast.LENGTH_SHORT).show()
                }
            }) { Text(ProofFiles.summary(expense.proofPath)) }
        }
    }
}

@Composable
private fun ExpenseSheet(
    editing: Expense?,
    wallets: WalletData,
    categories: List<String>,
    busy: Boolean,
    formError: String?,
    onDismiss: () -> Unit,
    onAddCategory: (String) -> Unit,
    onSave: (String, Long, String, Long, Long, Int?, Int?, String, String) -> Unit,
) {
    var category by remember(editing) {
        mutableStateOf(editing?.category ?: categories.firstOrNull().orEmpty())
    }
    var newCategory by remember { mutableStateOf("") }
    // The list can arrive after the sheet opens; pick the first saved category then.
    LaunchedEffect(categories) {
        if (category.isBlank()) category = categories.firstOrNull().orEmpty()
    }
    var amount by remember(editing) {
        mutableStateOf(editing?.let { com.gammaerp.android.domain.plainAmount(it.amountCents) }.orEmpty())
    }
    var note by remember(editing) { mutableStateOf(editing?.note.orEmpty()) }
    var discount by remember(editing) {
        mutableStateOf(editing?.let { if (it.discountCents > 0) com.gammaerp.android.domain.plainAmount(it.discountCents) else "" }.orEmpty())
    }
    var charge by remember(editing) {
        mutableStateOf(editing?.let { if (it.chargeCents > 0) com.gammaerp.android.domain.plainAmount(it.chargeCents) else "" }.orEmpty())
    }
    var createdAt by remember(editing) { mutableStateOf(editing?.createdAt ?: java.time.Instant.now().toString()) }
    var accountId by remember(editing, wallets) {
        mutableStateOf(
            editing?.let { saved -> wallets.accounts.firstOrNull { it.name == saved.accountName }?.id }
                ?: wallets.accounts.firstOrNull()?.id,
        )
    }
    var channelId by remember(editing, wallets) {
        mutableStateOf(
            editing?.let { saved ->
                val account = wallets.accounts.firstOrNull { it.name == saved.accountName }
                wallets.channelsFor(account?.id).firstOrNull { it.name == saved.channelName }?.id
            },
        )
    }
    var proof by remember(editing) { mutableStateOf(editing?.proofPath.orEmpty()) }
    val amountCents = parseAmount(amount) ?: 0L
    val discountCents = (parseAmount(discount) ?: 0L).coerceIn(0L, amountCents)
    val chargeCents = parseAmount(charge) ?: 0L

    FormSheet(
        title = if (editing == null) "New expense" else "Edit ${editing.id}",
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
                "No expense categories yet. Open Settings → Expense categories and add one first.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(12.dp))
        DropdownField(
            label = "Category",
            options = categories,
            selected = category.takeIf { it.isNotBlank() },
            optionLabel = { it },
            onSelect = { category = it },
        )
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = newCategory,
                onValueChange = { newCategory = it },
                label = { Text("New category") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = {
                    val name = newCategory.trim()
                    if (name.isNotBlank()) {
                        onAddCategory(name)
                        category = name
                        newCategory = ""
                    }
                },
                enabled = newCategory.isNotBlank(),
            ) { Text("Add") }
        }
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
