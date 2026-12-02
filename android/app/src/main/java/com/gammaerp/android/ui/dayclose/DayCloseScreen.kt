package com.gammaerp.android.ui.dayclose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.gammaerp.android.data.DayClose
import com.gammaerp.android.data.DaySummary
import com.gammaerp.android.data.WalletData
import com.gammaerp.android.data.local.LocalStore
import com.gammaerp.android.domain.formatDateTime
import com.gammaerp.android.domain.money
import com.gammaerp.android.domain.parseAmount
import com.gammaerp.android.ui.components.AmountField
import com.gammaerp.android.ui.components.DropdownField
import com.gammaerp.android.ui.components.EmptyState
import com.gammaerp.android.ui.components.KeyValueRow
import com.gammaerp.android.ui.components.LoadingState
import com.gammaerp.android.ui.components.ScreenScaffold
import com.gammaerp.android.ui.components.SectionCard
import com.gammaerp.android.ui.components.StatGrid
import com.gammaerp.android.ui.components.StatItem
import com.gammaerp.android.ui.components.StatusChip
import com.gammaerp.android.ui.components.Tone

data class DayCloseUiState(
    val summary: DaySummary = DaySummary(),
    val wallets: WalletData = WalletData(),
    val accountId: Int? = null,
    val counted: String = "",
    val note: String = "",
    val closes: List<DayClose> = emptyList(),
    val loading: Boolean = true,
    val busy: Boolean = false,
    val notice: String? = null,
    val error: String? = null,
)

@HiltViewModel
class DayCloseViewModel @Inject constructor(
    private val store: LocalStore,
) : ViewModel() {

    private val _state = MutableStateFlow(DayCloseUiState())
    val state: StateFlow<DayCloseUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val summary = store.daySummary()
                val wallets = store.wallets()
                val closes = store.dayCloses()
                _state.update {
                    it.copy(
                        summary = summary,
                        wallets = wallets,
                        accountId = it.accountId ?: wallets.accounts.firstOrNull()?.id,
                        closes = closes,
                        loading = false,
                    )
                }
            } catch (caught: Exception) {
                _state.update { it.copy(loading = false, error = caught.message ?: "Could not load the day.") }
            }
        }
    }

    fun onAccount(id: Int?) = _state.update { it.copy(accountId = id) }

    fun onCounted(value: String) = _state.update { it.copy(counted = value) }

    fun onNote(value: String) = _state.update { it.copy(note = value) }

    fun save() {
        val current = _state.value
        val counted = parseAmount(current.counted)
        if (counted == null) {
            _state.update { it.copy(error = "Enter the cash you counted.") }
            return
        }
        val account = current.wallets.account(current.accountId)
        if (account == null) {
            _state.update { it.copy(error = "Add a money account in Settings first.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null, notice = null) }
            try {
                store.saveDayClose(
                    dayKey = current.summary.dayKey,
                    accountName = account.name,
                    expectedCents = account.balanceCents,
                    countedCents = counted,
                    note = current.note,
                )
                _state.update { it.copy(busy = false, notice = "Day close saved", counted = "", note = "") }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, error = caught.message ?: "Could not save the day close.") }
            }
        }
    }

    fun clearMessages() = _state.update { it.copy(notice = null, error = null) }
}

@Composable
fun DayCloseScreen(
    onBack: () -> Unit,
    viewModel: DayCloseViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val summary = state.summary
    val account = state.wallets.account(state.accountId)
    val counted = parseAmount(state.counted)

    LaunchedEffect(state.notice, state.error) {
        val message = state.notice ?: state.error ?: return@LaunchedEffect
        snackbar.showSnackbar(message)
        viewModel.clearMessages()
    }

    ScreenScaffold(title = "Day close", onBack = onBack, snackbarHostState = snackbar) { padding ->
        if (state.loading) {
            LoadingState()
            return@ScreenScaffold
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Today · ${summary.dayKey}",
                style = MaterialTheme.typography.titleMedium,
            )

            StatGrid(
                items = listOf(
                    StatItem("Orders", summary.salesCount.toString(), "recorded today"),
                    StatItem("Sales", money(summary.salesTotalCents), "before reversals"),
                    StatItem("Cash in", money(summary.cashInCents), "all accounts", Tone.SUCCESS),
                    StatItem("Cash out", money(summary.cashOutCents), "all accounts", Tone.WARNING),
                ),
            )

            SectionCard(title = "Courier COD") {
                if (summary.courier.isEmpty()) {
                    EmptyState("No COD orders or payouts today.")
                } else {
                    summary.courier.forEach { line ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(line.method, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "COD ${money(line.codCents)} · received ${money(line.paidCents)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            StatusChip(
                                text = when {
                                    line.differenceCents == 0L -> "Settled"
                                    line.differenceCents > 0 -> "Extra ${money(line.differenceCents)}"
                                    else -> "Due ${money(-line.differenceCents)}"
                                },
                                tone = when {
                                    line.differenceCents == 0L -> Tone.SUCCESS
                                    line.differenceCents > 0 -> Tone.WARNING
                                    else -> Tone.DANGER
                                },
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                    Spacer(Modifier.height(6.dp))
                    KeyValueRow("COD given to couriers", money(summary.courierCodCents))
                    KeyValueRow("Payouts received", money(summary.courierPaidCents), emphasize = true)
                }
            }

            SectionCard(title = "Cash count") {
                DropdownField(
                    label = "Account",
                    options = state.wallets.accounts,
                    selected = account,
                    optionLabel = { it.name },
                    onSelect = { viewModel.onAccount(it.id) },
                    placeholder = "Choose an account",
                )
                Spacer(Modifier.height(10.dp))
                KeyValueRow("Expected balance", money(account?.balanceCents ?: 0), emphasize = true)
                Spacer(Modifier.height(8.dp))
                AmountField(
                    label = "Cash counted",
                    value = state.counted,
                    onValueChange = viewModel::onCounted,
                    hint = "What is actually in the drawer right now",
                )
                if (counted != null && account != null) {
                    KeyValueRow(
                        label = when {
                            counted == account.balanceCents -> "Matches exactly"
                            counted > account.balanceCents -> "Over"
                            else -> "Short"
                        },
                        value = money(if (counted >= account.balanceCents) counted - account.balanceCents else account.balanceCents - counted),
                        valueColor = if (counted == account.balanceCents) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = state.note,
                    onValueChange = viewModel::onNote,
                    label = { Text("Note") },
                    placeholder = { Text("Optional") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = viewModel::save,
                    enabled = !state.busy && counted != null && account != null,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Save day close") }
            }

            SectionCard(title = "Past closes") {
                if (state.closes.isEmpty()) {
                    EmptyState("No day closes saved yet.")
                } else {
                    state.closes.forEach { close ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(close.closedOn, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "${close.accountName.ifBlank { "Cash" }} · counted ${money(close.countedCents)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    formatDateTime(close.createdAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            StatusChip(
                                text = when {
                                    close.differenceCents == 0L -> "Exact"
                                    close.differenceCents > 0 -> "Over ${money(close.differenceCents)}"
                                    else -> "Short ${money(-close.differenceCents)}"
                                },
                                tone = when {
                                    close.differenceCents == 0L -> Tone.SUCCESS
                                    close.differenceCents > 0 -> Tone.WARNING
                                    else -> Tone.DANGER
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
