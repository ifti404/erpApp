package com.gammaerp.android.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
 * Attach one or more PNGs or PDFs as proof. The stored value is the file names
 * joined with a comma, so a purchase, expense or payment can keep several
 * screenshots. Each name is handed back on removal so its file is deleted.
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
    val names = ProofFiles.names(value)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        attaching = true
        error = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { uris.map { ProofFiles.import(context, it) } }
            }
            attaching = false
            result
                .onSuccess { added -> onPicked((names + added).joinToString(",")) }
                .onFailure { error = it.message ?: "Could not attach that file." }
        }
    }

    Column(Modifier.fillMaxWidth()) {
        FieldLabel(label)
        if (names.isEmpty()) {
            Text(
                if (attaching) "Attaching…" else "No proof attached",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            names.forEach { name ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                ) {
                    Row(
                        Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.AttachFile,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            name,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            modifier = Modifier.weight(1f).padding(start = 8.dp),
                        )
                        TextButton(onClick = {
                            if (!ProofFiles.open(context, name)) {
                                error = "No app on this phone can open that file."
                            }
                        }) { Text("View") }
                        IconButton(onClick = {
                            ProofFiles.delete(context, name)
                            val left = names - name
                            if (left.isEmpty()) onCleared() else onPicked(left.joinToString(","))
                        }) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "Remove $name",
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "PNG, JPG or PDF, up to 8 MB each.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = { picker.launch(arrayOf("image/*", "application/pdf")) },
                enabled = !attaching,
            ) {
                Text(if (names.isEmpty()) "Attach" else "Add more")
            }
        }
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
