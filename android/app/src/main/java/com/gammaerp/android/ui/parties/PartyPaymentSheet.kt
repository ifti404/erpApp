package com.gammaerp.android.ui.parties

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.FilterChip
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
import com.gammaerp.android.data.WalletData
import com.gammaerp.android.domain.money
import com.gammaerp.android.domain.parseAmount
import com.gammaerp.android.domain.plainAmount
import com.gammaerp.android.ui.components.AccountChannelFields
import com.gammaerp.android.ui.components.AmountField
import com.gammaerp.android.ui.components.FieldLabel
import com.gammaerp.android.ui.components.FormSheet
import com.gammaerp.android.ui.components.KeyValueRow
import com.gammaerp.android.ui.components.TransactionDateTimeField

/** Everything a party payment needs, including which wallet moved the money. */
data class PaymentInput(
    val amountCents: Long,
    val chargeCents: Long,
    val accountId: Int?,
    val accountName: String,
    val channelId: Int?,
    val channelName: String,
    val method: String,
    val note: String,
    val createdAt: String,
)

@Composable
fun PartyPaymentSheet(
    title: String,
    owedCents: Long,
    wallets: WalletData,
    busy: Boolean,
    formError: String?,
    onDismiss: () -> Unit,
    onPay: (PaymentInput) -> Unit,
) {
    var amount by remember { mutableStateOf(if (owedCents > 0) plainAmount(owedCents) else "") }
    var method by remember { mutableStateOf("cash") }
    var note by remember { mutableStateOf("") }
    var charge by remember { mutableStateOf("") }
    var accountId by remember {
        mutableStateOf<Int?>(wallets.accounts.firstOrNull()?.id)
    }
    var channelId by remember { mutableStateOf<Int?>(null) }
    var createdAt by remember { mutableStateOf(java.time.Instant.now().toString()) }

    val amountCents = parseAmount(amount) ?: 0L
    val chargeCents = parseAmount(charge) ?: 0L
    val remaining = (owedCents - amountCents).coerceAtLeast(0)
    val advance = (amountCents - owedCents).coerceAtLeast(0)
    val channels = wallets.channelsFor(accountId)
    val needsAccount = wallets.accounts.isNotEmpty() && wallets.account(accountId) == null
    val needsChannel = channels.isNotEmpty() && channels.none { it.id == channelId }

    FormSheet(
        title = title,
        onDismiss = onDismiss,
        primaryLabel = "Save payment",
        onPrimary = {
            onPay(
                PaymentInput(
                    amountCents = amountCents,
                    chargeCents = chargeCents,
                    accountId = accountId,
                    accountName = wallets.account(accountId)?.name.orEmpty(),
                    channelId = channelId,
                    channelName = channels.firstOrNull { it.id == channelId }?.name.orEmpty(),
                    method = method,
                    note = note.trim(),
                    createdAt = createdAt,
                ),
            )
        },
        primaryEnabled = amountCents > 0 && !needsAccount && !needsChannel,
        busy = busy,
    ) {
        TransactionDateTimeField(createdAt, onChange = { createdAt = it })
        Spacer(Modifier.height(12.dp))
        Text(
            "Part payments are fine — whatever is left stays on the balance.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        AmountField(label = "Amount paid", value = amount, onValueChange = { amount = it })
        Spacer(Modifier.height(12.dp))
        FieldLabel("Paid by")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("cash" to "Cash", "transfer" to "Transfer").forEach { (value, label) ->
                FilterChip(
                    selected = method == value,
                    onClick = { method = value },
                    label = { Text(label) },
                )
            }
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
            accountLabel = "Money goes into",
        )
        Spacer(Modifier.height(12.dp))
        AmountField(
            label = "Channel charge",
            value = charge,
            onValueChange = { charge = it },
            hint = "Optional — a fee the account took out of this payment.",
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
        KeyValueRow("Outstanding", money(owedCents))
        KeyValueRow("Paying now", money(amountCents))
        if (chargeCents > 0) KeyValueRow("Lands in account", money(amountCents - chargeCents))
        KeyValueRow("Still outstanding", money(remaining), emphasize = true)
        if (advance > 0) KeyValueRow("Customer/supplier advance", money(advance), emphasize = true)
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
