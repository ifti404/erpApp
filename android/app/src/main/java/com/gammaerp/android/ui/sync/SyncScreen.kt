package com.gammaerp.android.ui.sync

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gammaerp.android.ui.components.InlineWarning
import com.gammaerp.android.ui.components.ScreenScaffold
import com.gammaerp.android.ui.components.SectionCard

/**
 * Optional online sharing for one shop between two phones. The app never needs
 * this screen: it can stay empty and every number still works offline.
 */
@Composable
fun SyncScreen(
    onBack: () -> Unit,
    viewModel: SyncViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(state.notice, state.error) {
        val message = state.notice ?: state.error ?: return@LaunchedEffect
        snackbar.showSnackbar(message)
        viewModel.clearMessages()
    }

    var url by rememberSaveable(state.settings.url) { mutableStateOf(state.settings.url) }
    var anonKey by rememberSaveable(state.settings.anonKey) { mutableStateOf(state.settings.anonKey) }
    // The key is hidden by default: the screen can be looked at over a shoulder,
    // and the key is the one thing here that lets someone else talk to the project.
    var revealKey by remember { mutableStateOf(false) }
    var email by rememberSaveable(state.settings.email) { mutableStateOf(state.settings.email) }
    // Never saved in instance state: a password has no business in a saved bundle.
    var password by remember { mutableStateOf("") }
    var shopName by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }

    ScreenScaffold(title = "Shared shop", onBack = onBack, snackbarHostState = snackbar) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionCard(title = "How this works") {
                Text(
                    "Everything is saved on this phone first and keeps working with no internet. " +
                        "When you connect, this phone sends its changes and receives the other phone's. " +
                        "The newest edit wins, and this shop's data is the only thing stored on the server.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (state.settings.configured && state.settings.joined) {
                SectionCard(title = "Connected") {
                    Text(
                        "Signed in as ${state.settings.email}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (state.settings.isOwner) {
                            "This phone created the shop. Share the code below with the other phone."
                        } else {
                            "This phone joined the shop. Everything is shared both ways."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("Shop code", style = MaterialTheme.typography.labelMedium)
                    Text(state.settings.shopId, style = MaterialTheme.typography.bodySmall)
                    TextButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("GammaERP shop code", state.settings.shopId))
                        },
                    ) { Text("Copy code") }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Waiting to send: ${state.pending} ${if (state.pending == 1) "change" else "changes"}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        if (state.settings.lastSyncAt.isBlank()) {
                            "Never synced on this phone yet."
                        } else {
                            "Last sync: ${state.settings.lastSyncAt.replace('T', ' ').removeSuffix("Z").take(19)} UTC"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = viewModel::syncNow,
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (state.busy) "Syncing…" else "Sync now") }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = viewModel::signOut,
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Sign out") }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Signing out keeps every record on this phone. Changes made after that stay here " +
                            "and are sent the next time you sign in.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // Both phones changed the same row: nothing is thrown away until
                // the owner says which version the shop should keep.
                if (state.conflicts.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    SectionCard(title = "Needs your decision (${state.conflicts.size})") {
                        Text(
                            "Both phones changed the same record. Pick the version the shop should keep; " +
                                "the other phone receives the choice on the next sync.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        state.conflicts.take(10).forEach { conflict ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                Text(
                                    conflict.table.replace('_', ' ').replaceFirstChar { it.uppercase() } +
                                        " · ${conflict.rowId}",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    "This phone: ${conflict.localAt.replace('T', ' ').take(19)}" +
                                        " · other phone: ${conflict.remoteAt.replace('T', ' ').take(19)}" +
                                        if (conflict.remoteDeleted) " (deleted there)" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { viewModel.resolveConflict(conflict.id, useServer = false) },
                                        enabled = !state.busy,
                                    ) { Text("Keep this phone") }
                                    OutlinedButton(
                                        onClick = { viewModel.resolveConflict(conflict.id, useServer = true) },
                                        enabled = !state.busy,
                                    ) { Text("Use the other phone") }
                                }
                            }
                        }
                    }
                }
                return@Column
            }

            SectionCard(title = "Server") {
                Text(
                    "Create a free Supabase project, run the setup SQL once, then paste its Project URL " +
                        "and public anon key here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Project URL") },
                    placeholder = { Text("https://xxxx.supabase.co") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = anonKey,
                    onValueChange = { anonKey = it },
                    label = { Text("Public anon key") },
                    singleLine = true,
                    visualTransformation = if (revealKey) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    trailingIcon = {
                        TextButton(onClick = { revealKey = !revealKey }) {
                            Text(if (revealKey) "Hide" else "Show")
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { viewModel.saveConnection(url, anonKey) },
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Save server") }
            }

            if (state.settings.configured && !state.settings.signedIn) {
                SectionCard(title = "Your account") {
                    Text(
                        "Both phones sign in with their own email and password, and both see the same shop.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, keyboardType = KeyboardType.Email),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { viewModel.signIn(email, password, createAccount = false) },
                        enabled = !state.busy && email.isNotBlank() && password.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Sign in") }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { viewModel.signIn(email, password, createAccount = true) },
                        enabled = !state.busy && email.isNotBlank() && password.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Create this account") }
                }
            }

            if (state.settings.signedIn && !state.settings.joined) {
                SectionCard(title = "Link a shop") {
                    Text(
                        "If this is the first phone, create the shared shop. If the other phone already has " +
                            "one, paste its code instead.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = shopName,
                        onValueChange = { shopName = it },
                        label = { Text("Shop name for the server") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { viewModel.createShop(shopName) },
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Create shared shop") }
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it },
                        label = { Text("Shop code from the other phone") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { viewModel.joinShop(code) },
                        enabled = !state.busy && code.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Join that shop") }
                    Spacer(Modifier.height(8.dp))
                    InlineWarning(
                        text = "Joining a shop replaces nothing on this phone, but the shop's records land " +
                            "next to whatever is already here. Link a fresh install for a clean start.",
                    )
                }
            }

            SectionCard(title = "What syncs") {
                Text(
                    "Products and stock, product photos, customers, suppliers, orders, payments, purchases " +
                        "and their payment proofs, expenses, other payments, courier payouts, accounts, " +
                        "transfers, delivery methods and the shop details.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Photos and proofs are compressed here first, then uploaded. The other phone downloads " +
                        "them on its next sync.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "The activity log stays on the phone that recorded it. Stock is counted here and each " +
                        "movement from the other phone is added once, so the count cannot be overwritten.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Orders share one shop-wide number, so the second phone continues the same series " +
                        "instead of starting over.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(8.dp))
            Text(
                "Once signed in, this phone syncs by itself a few seconds after every change. " +
                    "The button above is for a manual pass.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}
