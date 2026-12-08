package com.gammaerp.android.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gammaerp.android.data.ThemeMode
import com.gammaerp.android.data.ColorPalette
import com.gammaerp.android.domain.money
import com.gammaerp.android.ui.LocalAppChrome
import androidx.compose.foundation.clickable
import com.gammaerp.android.ui.components.AmountField
import com.gammaerp.android.ui.components.ConfirmDialog
import com.gammaerp.android.ui.components.daysAgoLabel
import com.gammaerp.android.ui.components.FieldLabel
import com.gammaerp.android.ui.components.FormSheet
import com.gammaerp.android.ui.components.InlineWarning
import com.gammaerp.android.ui.components.ScreenScaffold
import com.gammaerp.android.ui.components.SectionCard
import com.gammaerp.android.ui.components.rowPressScale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenSync: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val chrome = LocalAppChrome.current
    val snackbar = remember { SnackbarHostState() }

    var shopName by rememberSaveable(chrome.shopName) { mutableStateOf(chrome.shopName) }
    var ownerName by rememberSaveable(chrome.userName) { mutableStateOf(chrome.userName) }

    LaunchedEffect(state.notice, state.error) {
        val message = state.notice ?: state.error ?: return@LaunchedEffect
        snackbar.showSnackbar(message)
        viewModel.clearMessages()
    }

    ScreenScaffold(
        title = "Settings",
        onBack = onBack,
        snackbarHostState = snackbar,
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionCard(title = "Shop") {
                OutlinedTextField(
                    value = shopName,
                    onValueChange = { shopName = it },
                    label = { Text("Shop name") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = ownerName,
                    onValueChange = { ownerName = it },
                    label = { Text("Your name") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { viewModel.saveShop(shopName, ownerName) },
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Save shop details") }
            }

            SectionCard(title = "Feedback") {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Vibration feedback", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "A subtle tap when you press buttons and rows.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = chrome.vibrationEnabled, onCheckedChange = chrome.onVibrationEnabled)
                }
            }

            SectionCard(title = "App lock") {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Lock with phone screen lock", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Asks for this phone's PIN, pattern or fingerprint when the app opens.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = state.lockEnabled, onCheckedChange = viewModel::setLock)
                }
            }

            if (chrome.dataWarning != null) {
                InlineWarning(text = chrome.dataWarning.orEmpty())
            }

            SectionCard(title = "Appearance") {
                FieldLabel("Theme")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = chrome.themeMode == mode,
                            onClick = { chrome.onThemeMode(mode) },
                            label = { Text(mode.label) },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                FieldLabel("Color palette")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ColorPalette.entries.forEach { palette ->
                        FilterChip(
                            selected = chrome.colorPalette == palette,
                            onClick = { chrome.onColorPalette(palette) },
                            label = { Text(palette.label) },
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "System follows your phone's dark mode. AMOLED uses pure black so dark pixels are switched off on OLED screens.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard(
                title = "Money accounts",
                action = {
                    TextButton(onClick = { viewModel.openAccount() }) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add")
                    }
                },
            ) {
                if (state.wallets.accounts.isEmpty()) {
                    Text(
                        "Add each place your money lives — cash drawer, bKash, bank — then add the channels you use with it, like bKash or Nagad. Every sale, payment, purchase and expense then asks which account and channel was used.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        "Total across accounts · ${money(state.wallets.totalBalanceCents)}",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Spacer(Modifier.height(8.dp))
                    state.wallets.accounts.forEachIndexed { index, account ->
                        if (index > 0) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                // Tapping the row edits it; the pencil was the only target.
                                .clickable { viewModel.openAccount(account.id) }
                                .rowPressScale()
                                .padding(top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    account.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "Opening ${money(account.openingCents)} · balance ${money(account.balanceCents)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { viewModel.openAccount(account.id) }) {
                                Icon(Icons.Filled.Edit, contentDescription = "Edit ${account.name}")
                            }
                            IconButton(onClick = { viewModel.deleteAccount(account.id) }) {
                                Icon(
                                    Icons.Filled.DeleteOutline,
                                    contentDescription = "Delete ${account.name}",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        val channels = state.wallets.channelsFor(account.id)
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            channels.forEach { channel ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        channel.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    IconButton(
                                        onClick = { viewModel.openChannel(account.id, channel.id) },
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(
                                            Icons.Filled.Edit,
                                            contentDescription = "Edit channel ${channel.name}",
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.deleteChannel(channel.id) },
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(
                                            Icons.Filled.DeleteOutline,
                                            contentDescription = "Delete channel ${channel.name}",
                                            modifier = Modifier.size(14.dp),
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            }
                            TextButton(onClick = { viewModel.openChannel(account.id) }) {
                                Text("+ Channel")
                            }
                        }
                    }
                }
            }

            SectionCard(
                title = "Delivery methods",
                action = {
                    TextButton(onClick = { viewModel.openMethod() }) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add")
                    }
                },
            ) {
                if (state.deliveryMethods.isEmpty()) {
                    Text(
                        "Add the couriers you deliver with so they can be picked when recording a sale.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    state.deliveryMethods.forEach { method ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                method.name,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            IconButton(onClick = { viewModel.openMethod(method.id) }) {
                                Icon(Icons.Filled.Edit, contentDescription = "Edit ${method.name}")
                            }
                            IconButton(onClick = { viewModel.deleteMethod(method.id) }) {
                                Icon(
                                    Icons.Filled.DeleteOutline,
                                    contentDescription = "Delete ${method.name}",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Renaming a method also renames it on the orders that already used it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard(title = "Data") {
                Text(
                    "Every product, order and payment is stored on this phone. Export a copy regularly, or restore one into an empty shop.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Last automatic backup: ${daysAgoLabel(chrome.lastBackupAt)}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onOpenBackup, modifier = Modifier.fillMaxWidth()) {
                    Text("Import & export")
                }
            }

            SectionCard(title = "Shared shop") {
                Text(
                    "Optionally send this shop's records to a second phone. Everything stays on this phone " +
                        "first and keeps working with no internet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onOpenSync, modifier = Modifier.fillMaxWidth()) {
                    Text("Set up sharing")
                }
            }

            if (state.sharedMember) {
                SectionCard(title = "Danger zone") {
                    Text(
                        "This phone joined another phone's shop, so clearing or restoring would wipe the other " +
                            "phone too. Do that on the phone that created the shop.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                SectionCard(title = "Danger zone") {
                    Text(
                        "Clear everything deletes every product, order, customer, payment, expense, account and the shop name from this phone. Export a backup first if you might need the data.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = viewModel::askClear,
                        enabled = !state.clearing,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (state.clearing) "Clearing…" else "Clear everything") }
                }
            }

            SectionCard(title = "About") {
                Text("GammaERP 1.8.3", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Works completely offline. No account, no server, and no data leaves this phone unless you export it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    state.accountDraft?.let { draft ->
        AccountSheet(
            draft = draft,
            busy = state.busy,
            onDismiss = viewModel::closeAccount,
            onSave = viewModel::saveAccount,
        )
    }

    state.channelDraft?.let { draft ->
        TextSheet(
            title = if (draft.id == 0) "New channel for ${draft.accountName}" else "Edit channel",
            label = "Channel name",
            placeholder = "bKash, Nagad, card…",
            initial = draft.name,
            helper = "A channel is how the money actually moves for this account.",
            busy = state.busy,
            onDismiss = viewModel::closeChannel,
            onSave = viewModel::saveChannel,
        )
    }

    state.methodDraft?.let { draft ->
        TextSheet(
            title = if (draft.id == 0) "New delivery method" else "Edit delivery method",
            label = "Courier name",
            placeholder = "Steadfast, Pathao…",
            initial = draft.name,
            helper = null,
            busy = state.busy,
            onDismiss = viewModel::closeMethod,
            onSave = viewModel::saveMethod,
        )
    }

    if (state.clearOpen) {
        ConfirmDialog(
            title = "Clear everything?",
            message = "This permanently deletes all shop data on this phone and returns the app to the setup screen. It cannot be undone.",
            confirmLabel = "Delete everything",
            destructive = true,
            onConfirm = viewModel::clearEverything,
            onDismiss = viewModel::cancelClear,
        )
    }
}

@Composable
private fun AccountSheet(
    draft: AccountDraft,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var name by remember(draft) { mutableStateOf(draft.name) }
    var opening by remember(draft) { mutableStateOf(draft.opening) }

    FormSheet(
        title = if (draft.id == 0) "New money account" else "Edit account",
        onDismiss = onDismiss,
        primaryLabel = "Save account",
        onPrimary = { onSave(name, opening) },
        primaryEnabled = name.isNotBlank(),
        busy = busy,
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Account name") },
            placeholder = { Text("Cash drawer, bKash, Bank") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        AmountField(
            label = "Opening balance",
            value = opening,
            onValueChange = { opening = it },
            hint = "What the account holds right now, before new records.",
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Add the channels for this account from the settings list, then pick both when money moves.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TextSheet(
    title: String,
    label: String,
    placeholder: String,
    initial: String,
    helper: String?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var value by remember(initial) { mutableStateOf(initial) }

    FormSheet(
        title = title,
        onDismiss = onDismiss,
        primaryLabel = "Save",
        onPrimary = { onSave(value) },
        primaryEnabled = value.isNotBlank(),
        busy = busy,
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = { value = it },
            label = { Text(label) },
            placeholder = { Text(placeholder) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (helper != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                helper,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
