package com.gammaerp.android.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.gammaerp.android.data.local.ProofFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Attach a PNG or a PDF as payment proof. Only the stored file name is handed
 * back, so the caller saves it with the purchase or expense.
 */
@Composable
fun ProofField(
    label: String = "Payment proof",
    value: String,
    onPicked: (String) -> Unit,
    onCleared: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var attaching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        attaching = true
        error = null
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { ProofFiles.import(context, uri) } }
            attaching = false
            result
                .onSuccess { name ->
                    if (value.isNotBlank()) ProofFiles.delete(context, value)
                    onPicked(name)
                }
                .onFailure { error = it.message ?: "Could not attach that file." }
        }
    }

    Column(Modifier.fillMaxWidth()) {
        FieldLabel(label)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    attaching -> "Attaching…"
                    value.isBlank() -> "No proof attached"
                    else -> "Proof attached"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (value.isNotBlank() && !attaching) {
                TextButton(onClick = {
                    error = if (ProofFiles.open(context, value)) null else "No app on this phone can open that file."
                }) { Text("View") }
                TextButton(onClick = {
                    ProofFiles.delete(context, value)
                    onCleared()
                }) { Text("Remove") }
            }
            TextButton(
                onClick = { picker.launch(arrayOf("image/*", "application/pdf")) },
                enabled = !attaching,
            ) {
                Text(if (value.isBlank()) "Attach" else "Replace")
            }
        }
        Text(
            "PNG or PDF, up to 8 MB.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (error != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                error ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}
