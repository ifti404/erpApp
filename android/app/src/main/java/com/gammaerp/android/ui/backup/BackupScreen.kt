package com.gammaerp.android.ui.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gammaerp.android.domain.formatDateTime
import com.gammaerp.android.domain.money
import com.gammaerp.android.ui.components.ConfirmDialog
import com.gammaerp.android.ui.components.DropdownField
import com.gammaerp.android.ui.components.KeyValueRow
import com.gammaerp.android.ui.components.ScreenScaffold
import com.gammaerp.android.ui.components.SectionCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackupScreen(
    onBack: () -> Unit,
    viewModel: BackupViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var pendingExport by remember { mutableStateOf<ExportFile?>(null) }
    var importTable by remember { mutableStateOf("products") }

    val createFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val file = pendingExport
        if (uri != null && file != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            stream.write(file.content.toByteArray())
                        } ?: error("The file could not be opened.")
                    }
                }
                snackbar.showSnackbar(
                    result.fold(
                        onSuccess = { "Saved ${file.name}" },
                        onFailure = { it.message ?: "Could not save the file." },
                    ),
                )
            }
        }
        pendingExport = null
        viewModel.consumeExport()
    }

    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                }
                if (text == null) {
                    snackbar.showSnackbar("That file could not be read.")
                } else {
                    viewModel.pickRestore(text)
                }
            }
        }
    }
    val openCsv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
            }
            if (text == null) snackbar.showSnackbar("Could not read that spreadsheet.")
            else viewModel.importCsv(importTable, text)
        }
    }

    LaunchedEffect(state.export) {
        val file = state.export ?: return@LaunchedEffect
        pendingExport = file
        createFile.launch(file.name)
    }

    LaunchedEffect(state.notice, state.error) {
        val message = state.notice ?: state.error ?: return@LaunchedEffect
        snackbar.showSnackbar(message)
        viewModel.clearMessages()
    }

    ScreenScaffold(
        title = "Import & export",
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
            SectionCard(title = "Export") {
                Button(
                    onClick = viewModel::exportJson,
                    enabled = state.busy == null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (state.busy == "json") "Preparing…" else "Download backup (.json)")
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    viewModel.csvTables.forEach { (key, label) ->
                        OutlinedButton(
                            onClick = { viewModel.exportCsv(key, label) },
                            enabled = state.busy == null,
                        ) {
                            Text(if (state.busy == key) "Preparing…" else "$label CSV")
                        }
                    }
                }
            }

            SectionCard(title = "Import") {
                Text(
                    "One CSV per module.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { openFile.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    enabled = !state.restoring,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Choose backup file")
                }
                Spacer(Modifier.height(10.dp))
                DropdownField(
                    label = "CSV module",
                    options = viewModel.csvTables,
                    selected = viewModel.csvTables.firstOrNull { it.first == importTable },
                    optionLabel = { it.second },
                    onSelect = { importTable = it.first },
                    placeholder = "Choose module",
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { openCsv.launch(arrayOf("text/csv", "text/comma-separated-values", "application/vnd.ms-excel", "text/*")) },
                    enabled = state.busy == null,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (state.busy == "csv-import") "Importing…" else "Choose CSV file") }
                Text("Use this app's own export so links stay intact.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            state.pendingRestore?.let { file ->
                SectionCard(title = "Ready to restore") {
                    KeyValueRow("Backup from", formatDateTime(file.createdAt))
                    KeyValueRow("Shop", file.shopName.ifBlank { "—" })
                    KeyValueRow("Rows in file", file.rowCount.toString(), emphasize = true)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "This replaces what is on the phone. Export a backup first if unsure.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    state.pendingRestore?.let { file ->
        ConfirmDialog(
            title = "Restore this backup?",
            message = "Replaces this phone's data with ${file.rowCount} rows from ${file.shopName.ifBlank { "another shop" }}. This cannot be undone.",
            confirmLabel = if (state.restoring) "Restoring…" else "Restore",
            destructive = true,
            onConfirm = viewModel::restore,
            onDismiss = viewModel::cancelRestore,
        )
    }
}
