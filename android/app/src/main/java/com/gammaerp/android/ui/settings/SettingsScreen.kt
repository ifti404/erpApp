package com.gammaerp.android.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gammaerp.android.data.ColorPalette
import com.gammaerp.android.data.DELIVERY_GROUPS
import com.gammaerp.android.data.ThemeMode
import com.gammaerp.android.domain.money
import com.gammaerp.android.ui.LocalAppChrome
import com.gammaerp.android.ui.components.AmountField
import com.gammaerp.android.ui.components.ConfirmDialog
import com.gammaerp.android.ui.components.FieldLabel
import com.gammaerp.android.ui.components.FormSheet
import com.gammaerp.android.ui.components.InlineWarning
import com.gammaerp.android.ui.components.ScreenScaffold
import com.gammaerp.android.ui.components.SectionCard
import com.gammaerp.android.ui.components.daysAgoLabel
import com.gammaerp.android.ui.components.rowPressScale
import com.gammaerp.android.ui.navigation.appDestinations

/** Settings is a list of short groups, like the phone's own settings app. */
private enum class SettingsPage(val title: String) {
    HOME("Settings"),
    SHOP("Shop details"),
    APPEARANCE("Appearance"),
    MONEY("Money accounts"),
    DELIVERY("Delivery methods"),
    CATEGORIES("Expense categories"),
    BOTTOM_BAR("Bottom bar"),
}

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenProfile: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val chrome = LocalAppChrome.current
    val snackbar = remember { SnackbarHostState() }
    var page by rememberSaveable { mutableStateOf(SettingsPage.HOME) }

    LaunchedEffect(state.notice, state.error) {
        val message = state.notice ?: state.error ?: return@LaunchedEffect
        snackbar.showSnackbar(message)
        viewModel.clearMessages()
    }

    ScreenScaffold(
        title = page.title,
        onBack = { if (page == SettingsPage.HOME) onBack() else page = SettingsPage.HOME },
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
            when (page) {
                SettingsPage.HOME -> HomePage(
                    state = state,
                    onShop = { page = SettingsPage.SHOP },
                    onProfile = onOpenProfile,
                    onAppearance = { page = SettingsPage.APPEARANCE },
                    onMoney = { page = SettingsPage.MONEY },
                    onDelivery = { page = SettingsPage.DELIVERY },
                    onCategories = { page = SettingsPage.CATEGORIES },
                    onBottomBar = { page = SettingsPage.BOTTOM_BAR },
                    onBackup = onOpenBackup,
                    onSync = onOpenSync,
                    viewModel = viewModel,
                )
                SettingsPage.SHOP -> ShopPage(viewModel = viewModel)
                SettingsPage.APPEARANCE -> AppearancePage()
                SettingsPage.MONEY -> MoneyPage(state = state, viewModel = viewModel)
                SettingsPage.DELIVERY -> DeliveryPage(state = state, viewModel = viewModel)
                SettingsPage.CATEGORIES -> CategoriesPage(state = state, viewModel = viewModel)
                SettingsPage.BOTTOM_BAR -> BottomBarPage()
            }

            if (chrome.dataWarning != null) {
                InlineWarning(text = chrome.dataWarning.orEmpty())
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
        MethodSheet(
            draft = draft,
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

/* --------------------------------------------------------------------- home */

@Composable
private fun HomePage(
    state: SettingsUiState,
    onShop: () -> Unit,
    onProfile: () -> Unit,
    onAppearance: () -> Unit,
    onMoney: () -> Unit,
    onDelivery: () -> Unit,
    onCategories: () -> Unit,
    onBottomBar: () -> Unit,
    onBackup: () -> Unit,
    onSync: () -> Unit,
    viewModel: SettingsViewModel,
) {
    val chrome = LocalAppChrome.current
    val categories = state.categories.size
    val methods = state.deliveryMethods.size
    val accounts = state.wallets.accounts.size
    val barCount = if (chrome.bottomBarKeys.isEmpty()) 4 else chrome.bottomBarKeys.size

    SectionCard(title = "Shop") {
        SettingsRow(
            icon = Icons.Filled.Settings,
            title = "Shop details",
            subtitle = chrome.shopName.ifBlank { "Name on every order and receipt" },
            onClick = onShop,
        )
        SettingsRow(
            icon = Icons.Filled.People,
            title = "Your profile",
            subtitle = chrome.userName.ifBlank { "Photo and name" },
            onClick = onProfile,
        )
    }

    SectionCard(title = "General") {
        SettingsRow(
            icon = Icons.Filled.BrightnessAuto,
            title = "Appearance",
            subtitle = "${chrome.themeMode.label} · ${chrome.colorPalette.label}",
            onClick = onAppearance,
        )
        SettingsRow(
            icon = Icons.Filled.MoreHoriz,
            title = "Bottom bar",
            subtitle = "$barCount items on the bar, the rest under More",
            onClick = onBottomBar,
        )
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("Vibration", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "A short buzz on every button and row.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = chrome.vibrationEnabled, onCheckedChange = chrome.onVibrationEnabled)
        }
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("App lock", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Asks for this phone's PIN, pattern or fingerprint when the app opens.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = state.lockEnabled, onCheckedChange = viewModel::setLock)
        }
    }

    SectionCard(title = "Business") {
        SettingsRow(
            icon = Icons.Filled.AccountBalanceWallet,
            title = "Money accounts",
            subtitle = if (accounts == 0) "Add cash, bKash, bank" else "$accounts accounts",
            onClick = onMoney,
        )
        SettingsRow(
            icon = Icons.Filled.LocalShipping,
            title = "Delivery methods",
            subtitle = if (methods == 0) "Courier, pickup, home delivery" else "$methods methods",
            onClick = onDelivery,
        )
        SettingsRow(
            icon = Icons.Filled.ReceiptLong,
            title = "Expense categories",
            subtitle = if (categories == 0) "Add rent, transport, packaging" else "$categories categories",
            onClick = onCategories,
        )
    }

    SectionCard(title = "Data") {
        SettingsRow(
            icon = Icons.Filled.FileDownload,
            title = "Backup and restore",
            subtitle = "Last automatic backup: ${daysAgoLabel(chrome.lastBackupAt)}",
            onClick = onBackup,
        )
        SettingsRow(
            icon = Icons.Filled.Refresh,
            title = "Shared shop",
            subtitle = if (chrome.syncJoined) "Linked to a second phone" else "Send this shop to a second phone",
            onClick = onSync,
        )
    }

    SectionCard(title = "About") {
        Text("GammaERP 1.10.0", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            "Works completely offline. Nothing leaves this phone unless you export a backup or link the shared shop.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        if (state.sharedMember) {
            Text(
                "This phone joined another phone's shop, so clearing or restoring happens on the phone that created the shop.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                "Clear everything deletes every product, order, customer, payment, expense and account from this phone. Export a backup first.",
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
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .rowPressScale()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/* ------------------------------------------------------------------- pages */

@Composable
private fun ShopPage(viewModel: SettingsViewModel) {
    val chrome = LocalAppChrome.current
    var shopName by rememberSaveable(chrome.shopName) { mutableStateOf(chrome.shopName) }
    var ownerName by rememberSaveable(chrome.userName) { mutableStateOf(chrome.userName) }

    SectionCard(title = "Names") {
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
        OutlinedButton(
            onClick = { viewModel.saveShop(shopName, ownerName) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Save shop details") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearancePage() {
    val chrome = LocalAppChrome.current
    SectionCard(title = "Theme") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeMode.entries.forEach { mode ->
                FilterChip(
                    selected = chrome.themeMode == mode,
                    onClick = { chrome.onThemeMode(mode) },
                    label = { Text(mode.label) },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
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
        Spacer(Modifier.height(8.dp))
        Text(
            "System follows your phone's dark mode. AMOLED uses pure black so dark pixels are switched off on OLED screens.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoneyPage(state: SettingsUiState, viewModel: SettingsViewModel) {
    SectionCard(
        title = "Accounts",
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
                "Add each place your money lives — cash drawer, bKash, bank. Every sale, payment, purchase and expense then asks which account was used.",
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
}

@Composable
private fun DeliveryPage(state: SettingsUiState, viewModel: SettingsViewModel) {
    SectionCard(
        title = "Methods",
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
                "Add every way an order reaches a customer: couriers, self pickup, home delivery.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            state.deliveryMethods.forEach { method ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            method.name,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (method.isCourier) "${method.group} · waits for a payout" else method.group,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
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
            "Courier methods appear on the courier screen and settle through a payout. " +
                "Pickup and home delivery are paid into the account chosen on the sale.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CategoriesPage(state: SettingsUiState, viewModel: SettingsViewModel) {
    var newName by remember { mutableStateOf("") }

    SectionCard(title = "Expense categories") {
        Text(
            "The expense form picks from this list. Add rent, transport, packaging, salary and so on.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        if (state.categories.isEmpty()) {
            Text(
                "No categories yet. Type one below.",
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            state.categories.forEach { name ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = { viewModel.deleteCategory(name) }) {
                        Icon(
                            Icons.Filled.DeleteOutline,
                            contentDescription = "Delete $name",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = newName,
            onValueChange = { newName = it },
            label = { Text("New category") },
            placeholder = { Text("Rent, transport, packaging…") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = {
                viewModel.addCategory(newName)
                newName = ""
            },
            enabled = newName.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Add category")
        }
    }
}

@Composable
private fun BottomBarPage() {
    val chrome = LocalAppChrome.current
    val keys = if (chrome.bottomBarKeys.isEmpty()) {
        appDestinations.take(4).map { it.key }
    } else {
        chrome.bottomBarKeys
    }
    SectionCard(title = "Bottom bar") {
        Text(
            "Tick what stays on the bar. Everything else moves under the three-dot More button. The bar scrolls sideways when it holds many items.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        appDestinations.forEach { destination ->
            val checked = destination.key in keys
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        val next = if (checked) keys - destination.key else keys + destination.key
                        // The bar always keeps at least one item.
                        if (next.isNotEmpty()) chrome.onBottomBarChange(next)
                    }
                    .rowPressScale()
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = { on ->
                        val next = if (on) keys + destination.key else keys - destination.key
                        if (next.isNotEmpty()) chrome.onBottomBarChange(next)
                    },
                )
                Text(destination.label, style = MaterialTheme.typography.bodyLarge)
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "At least one item must stay on the bar. Order follows this list.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/* ------------------------------------------------------------------- sheets */

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MethodSheet(
    draft: MethodDraft,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var name by remember(draft) { mutableStateOf(draft.name) }
    var group by remember(draft) { mutableStateOf(draft.group) }

    FormSheet(
        title = if (draft.id == 0) "New delivery method" else "Edit delivery method",
        onDismiss = onDismiss,
        primaryLabel = "Save method",
        onPrimary = { onSave(name.trim(), group) },
        primaryEnabled = name.isNotBlank(),
        busy = busy,
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Name") },
            placeholder = { Text("Steadfast, Pathao, Self pickup…") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        FieldLabel("Group")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DELIVERY_GROUPS.forEach { option ->
                FilterChip(
                    selected = group == option,
                    onClick = { group = option },
                    label = { Text(option) },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "A Courier method waits for a courier payout and appears on the courier screen. " +
                "Pickup, home delivery and other groups are paid straight into the account chosen on the sale.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
