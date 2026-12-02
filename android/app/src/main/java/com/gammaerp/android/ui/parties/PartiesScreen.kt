package com.gammaerp.android.ui.parties

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gammaerp.android.data.NewParty
import com.gammaerp.android.domain.initials
import com.gammaerp.android.domain.money
import com.gammaerp.android.domain.quantityLabel
import com.gammaerp.android.ui.components.EmptyState
import com.gammaerp.android.ui.components.ErrorState
import com.gammaerp.android.ui.components.FormSheet
import com.gammaerp.android.ui.components.LoadingState
import com.gammaerp.android.ui.components.PrimaryFab
import com.gammaerp.android.ui.components.pressScale
import com.gammaerp.android.ui.components.ScreenScaffold
import com.gammaerp.android.ui.components.StatusChip
import com.gammaerp.android.ui.components.Tone
import com.gammaerp.android.ui.navigation.Routes

@Composable
fun PartiesScreen(
    onNavigate: (String) -> Unit,
    viewModel: PartiesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        snackbar.showSnackbar(notice)
        viewModel.clearNotice()
    }

    ScreenScaffold(
        title = "Parties",
        snackbarHostState = snackbar,
        floatingActionButton = { PrimaryFab("New party") { viewModel.openCreate() } },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "search") {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = viewModel::onQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Search name or phone") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                )
            }

            item(key = "filters") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PartyFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = state.filter == filter,
                            onClick = { viewModel.setFilter(filter) },
                            label = { Text(filter.label) },
                        )
                    }
                }
            }

            item(key = "summary") {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        quantityLabel(state.rows.size, "party", "parties"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "${money(state.totalReceivableCents)} in · ${money(state.totalPayableCents)} out",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (state.error != null) {
                item(key = "error") { ErrorState(state.error ?: "", viewModel::load) }
            }

            if (state.loading && state.rows.isEmpty()) {
                item(key = "loading") { LoadingState() }
            }

            if (!state.loading && state.rows.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        title = "No parties yet",
                        body = "Add a customer or supplier with the + button.",
                    )
                }
            }

            items(state.rows, key = { "${it.kind}-${it.id}" }) { party ->
                PartyCard(
                    party = party,
                    onClick = {
                        onNavigate(
                            if (party.kind == PartyKind.CUSTOMER) Routes.customer(party.id) else Routes.supplier(party.id),
                        )
                    },
                )
            }
        }
    }

    if (state.createOpen) {
        CreatePartySheet(
            kind = state.createKind,
            busy = state.busy,
            formError = state.formError,
            onKindChange = viewModel::setCreateKind,
            onDismiss = viewModel::closeCreate,
            onCreate = viewModel::create,
        )
    }
}

@Composable
private fun PartyCard(party: PartyRow, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth().pressScale(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = CircleShape,
                color = if (party.kind == PartyKind.CUSTOMER) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
                modifier = Modifier.size(40.dp),
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        initials(party.name),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (party.kind == PartyKind.CUSTOMER) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    party.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusChip(
                        party.kind.label,
                        if (party.kind == PartyKind.CUSTOMER) Tone.INFO else Tone.NEUTRAL,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        party.phone.ifBlank { party.detail },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                if (party.balanceCents > 0) {
                    Text(money(party.balanceCents), style = MaterialTheme.typography.titleSmall)
                    if (party.overdueCents > 0) {
                        StatusChip("${money(party.overdueCents)} overdue", Tone.DANGER)
                    }
                } else {
                    Text(
                        "Settled",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun CreatePartySheet(
    kind: PartyKind,
    busy: Boolean,
    formError: String?,
    onKindChange: (PartyKind) -> Unit,
    onDismiss: () -> Unit,
    onCreate: (NewParty) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    FormSheet(
        title = "New party",
        onDismiss = onDismiss,
        primaryLabel = "Save ${kind.label.lowercase()}",
        onPrimary = { onCreate(NewParty(name.trim(), phone.trim(), address.trim(), note.trim())) },
        primaryEnabled = name.isNotBlank(),
        busy = busy,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PartyKind.entries.forEach { option ->
                FilterChip(
                    selected = kind == option,
                    onClick = { onKindChange(option) },
                    label = { Text(option.label) },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = phone,
            onValueChange = { phone = it },
            label = { Text("Phone") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = address,
            onValueChange = { address = it },
            label = { Text("Address") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("Note") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (formError != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                formError,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}
