package com.gammaerp.android.ui.parties

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.gammaerp.android.data.NewParty
import com.gammaerp.android.ui.components.FormSheet

/** Edit an existing customer or supplier in place. */
@Composable
fun PartyEditSheet(
    title: String,
    initial: NewParty,
    busy: Boolean,
    formError: String?,
    onDismiss: () -> Unit,
    onSave: (NewParty) -> Unit,
) {
    var name by remember(initial) { mutableStateOf(initial.name) }
    var phone by remember(initial) { mutableStateOf(initial.phone) }
    var address by remember(initial) { mutableStateOf(initial.address) }
    var note by remember(initial) { mutableStateOf(initial.note) }

    FormSheet(
        title = title,
        onDismiss = onDismiss,
        primaryLabel = "Save changes",
        onPrimary = { onSave(NewParty(name.trim(), phone.trim(), address.trim(), note.trim())) },
        primaryEnabled = name.isNotBlank(),
        busy = busy,
    ) {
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
        Spacer(Modifier.height(10.dp))
        Text(
            "Records already recorded keep their own copy of the name and phone, so old orders do not change.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (formError != null) {
            Spacer(Modifier.height(8.dp))
            Text(formError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}
