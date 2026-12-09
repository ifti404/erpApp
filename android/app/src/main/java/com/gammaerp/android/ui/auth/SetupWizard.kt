package com.gammaerp.android.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.gammaerp.android.domain.parseAmount

/** Everything the wizard collected, handed over in one call. */
data class SetupDraft(
    val shopName: String = "",
    val ownerName: String = "",
    val accountName: String = "",
    val openingCents: Long = 0,
    val deliveryPartners: List<String> = emptyList(),
    /** Pickup, home delivery and any other way that is not a courier. */
    val pickupNames: List<String> = emptyList(),
    val expenseCategories: List<String> = emptyList(),
    val lockEnabled: Boolean = false,
    val orderPrefix: String = "ORD",
    /** True when this phone is linked to the shared online shop during setup. */
    val online: Boolean = false,
    val serverUrl: String = "",
    val anonKey: String = "",
    val email: String = "",
    val password: String = "",
    /** The first phone creates the shop; the second joins with a code. */
    val createOnlineShop: Boolean = false,
    val shopCode: String = "",
)

private val BASE_STEPS = listOf(
    "Shop",
    "Money",
    "Delivery methods",
    "Expense categories",
    "App lock",
    "Order prefix",
    "How it runs",
)

/**
 * First run only, for a shop with no records yet. Six short steps so the app has
 * a name, an account, real partners and real categories before the first sale.
 * Nothing is prefilled with invented shop data.
 */
@Composable
fun ShopSetupWizard(
    busy: Boolean,
    error: String?,
    onFinish: (SetupDraft) -> Unit,
) {
    var step by rememberSaveable { mutableStateOf(0) }
    var shopName by rememberSaveable { mutableStateOf("") }
    var ownerName by rememberSaveable { mutableStateOf("") }
    var accountName by rememberSaveable { mutableStateOf("") }
    var opening by rememberSaveable { mutableStateOf("") }
    var partnerDraft by rememberSaveable { mutableStateOf("") }
    var partners by remember { mutableStateOf(listOf<String>()) }
    var categoryDraft by rememberSaveable { mutableStateOf("") }
    var categories by remember { mutableStateOf(listOf<String>()) }
    var lockEnabled by rememberSaveable { mutableStateOf(false) }
    var prefix by rememberSaveable { mutableStateOf("ORD") }
    var pickupDraft by rememberSaveable { mutableStateOf("") }
    var pickups by remember { mutableStateOf(listOf("Self Pickup")) }
    var online by rememberSaveable { mutableStateOf(false) }
    var serverUrl by rememberSaveable { mutableStateOf("") }
    var anonKey by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var firstPhone by rememberSaveable { mutableStateOf(true) }
    var shopCode by rememberSaveable { mutableStateOf("") }

    val steps = remember(online) {
        if (online) BASE_STEPS + "Online shop" else BASE_STEPS
    }
    val onlineStep = BASE_STEPS.lastIndex + 1
    val canContinue = when (step) {
        0 -> shopName.isNotBlank()
        onlineStep -> serverUrl.startsWith("https://") && anonKey.trim().length >= 20 &&
            email.contains("@") && password.length >= 6 && (firstPhone || shopCode.isNotBlank())
        else -> true
    }
    val last = step == steps.lastIndex

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
        ) {
            Column(
                modifier = Modifier.widthIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "GammaERP",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text("Set up your shop", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Works with no internet. Link a second phone at the end if you want them shared.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Step ${step + 1} of ${steps.size} · ${steps[step]}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))

                when (step) {
                    0 -> {
                        OutlinedTextField(
                            value = shopName,
                            onValueChange = { shopName = it },
                            label = { Text("Shop name") },
                            placeholder = { Text("e.g. Gamma Store") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            modifier = Modifier.fillMaxWidth().testTag("setup-shop"),
                        )
                        OutlinedTextField(
                            value = ownerName,
                            onValueChange = { ownerName = it },
                            label = { Text("Your name") },
                            placeholder = { Text("Shown in the profile menu") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            modifier = Modifier.fillMaxWidth().testTag("setup-owner"),
                        )
                    }
                    1 -> {
                        Text(
                            "The cash or bank balance the shop starts with. You can add more later.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = accountName,
                            onValueChange = { accountName = it },
                            label = { Text("First money account") },
                            placeholder = { Text("e.g. Shop cash") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("setup-account"),
                        )
                        OutlinedTextField(
                            value = opening,
                            onValueChange = { opening = it.filter { c -> c.isDigit() || c == '.' } },
                            label = { Text("Opening balance") },
                            prefix = { Text("৳") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth().testTag("setup-opening"),
                        )
                        if (accountName.isBlank()) {
                            Text(
                                "Leave both blank if the shop keeps no account.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    2 -> {
                        Text(
                            "Couriers and pickup options you actually use. Empty is allowed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = partnerDraft,
                                onValueChange = { partnerDraft = it },
                                label = { Text("Add a partner") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("setup-partner"),
                            )
                            Spacer(Modifier.width(8.dp))
                            TextButton(
                                onClick = {
                                    val clean = partnerDraft.trim()
                                    if (clean.isNotEmpty() && partners.none { it.equals(clean, true) }) {
                                        partners = partners + clean
                                    }
                                    partnerDraft = ""
                                },
                                modifier = Modifier.testTag("setup-add-partner"),
                            ) { Text("Add") }
                        }
                        partners.forEach { partner ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(partner, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = { partners = partners - partner }) { Text("Remove") }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Self pickup, home delivery, anything that is not a courier. " +
                                "A sale under these asks which account the money came into.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = pickupDraft,
                                onValueChange = { pickupDraft = it },
                                label = { Text("Add a pickup or own delivery") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("setup-pickup"),
                            )
                            Spacer(Modifier.width(8.dp))
                            TextButton(
                                onClick = {
                                    val clean = pickupDraft.trim()
                                    if (clean.isNotEmpty() && pickups.none { it.equals(clean, true) }) {
                                        pickups = pickups + clean
                                    }
                                    pickupDraft = ""
                                },
                                modifier = Modifier.testTag("setup-add-pickup"),
                            ) { Text("Add") }
                        }
                        pickups.forEach { name ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = { pickups = pickups - name }) { Text("Remove") }
                            }
                        }
                    }
                    3 -> {
                        Text(
                            "The categories you file spending under. Empty is allowed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = categoryDraft,
                                onValueChange = { categoryDraft = it },
                                label = { Text("Add a category") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("setup-category"),
                            )
                            Spacer(Modifier.width(8.dp))
                            TextButton(
                                onClick = {
                                    val clean = categoryDraft.trim()
                                    if (clean.isNotEmpty() && categories.none { it.equals(clean, true) }) {
                                        categories = categories + clean
                                    }
                                    categoryDraft = ""
                                },
                                modifier = Modifier.testTag("setup-add-category"),
                            ) { Text("Add") }
                        }
                        categories.forEach { category ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(category, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = { categories = categories - category }) { Text("Remove") }
                            }
                        }
                    }
                    4 -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Lock the app", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "Asks for this phone's screen lock when the app opens.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = lockEnabled,
                                onCheckedChange = { lockEnabled = it },
                                modifier = Modifier.testTag("setup-lock"),
                            )
                        }
                    }
                    5 -> {
                        Text(
                            "New orders are numbered with this prefix.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = prefix,
                            onValueChange = { prefix = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(6) },
                            label = { Text("Order prefix") },
                            placeholder = { Text("ORD") },
                            singleLine = true,
                            supportingText = {
                                Text(
                                    if (prefix.isBlank()) "Blank falls back to ORD." else "e.g. $prefix-01",
                                )
                            },
                            modifier = Modifier.fillMaxWidth().testTag("setup-prefix"),
                        )
                    }
                    6 -> {
                        Text(
                            "A shared shop keeps both phones on the same records and syncs them by itself. " +
                                "Offline works exactly the same, and sharing can be turned on later.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        listOf(true to "Online first", false to "This phone only").forEach { (value, label) ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (online == value) MaterialTheme.colorScheme.secondaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainerHighest,
                                    )
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(label, style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        if (value) "Sign in now; both phones share everything"
                                        else "No account; no data leaves this phone",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(onClick = { online = value }) { Text(if (online == value) "Chosen" else "Choose") }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    onlineStep -> {
                        Text(
                            "Use the Project URL and public anon key of your shop's Supabase project.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = serverUrl,
                            onValueChange = { serverUrl = it.trim() },
                            label = { Text("Project URL") },
                            placeholder = { Text("https://xxxx.supabase.co") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            modifier = Modifier.fillMaxWidth().testTag("setup-server"),
                        )
                        OutlinedTextField(
                            value = anonKey,
                            onValueChange = { anonKey = it.trim() },
                            label = { Text("Public anon key") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("setup-anon-key"),
                        )
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it.trim() },
                            label = { Text("Email") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier.fillMaxWidth().testTag("setup-email"),
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth().testTag("setup-password"),
                        )
                        Text(
                            "Six characters or more. An account that does not exist yet is created.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("This is the first phone", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "It creates the shared shop. The second phone joins with its code.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(checked = firstPhone, onCheckedChange = { firstPhone = it })
                        }
                        if (!firstPhone) {
                            OutlinedTextField(
                                value = shopCode,
                                onValueChange = { shopCode = it.trim() },
                                label = { Text("Shop code from the first phone") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("setup-shop-code"),
                            )
                        }
                    }
                }

                if (!error.isNullOrBlank()) {
                    Text(
                        error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (step > 0) {
                        OutlinedButton(
                            onClick = { step -= 1 },
                            modifier = Modifier.weight(1f).testTag("setup-back"),
                        ) { Text("Back") }
                    }
                    Button(
                        onClick = {
                            if (!last) {
                                step += 1
                            } else {
                                onFinish(
                                    SetupDraft(
                                        shopName = shopName.trim(),
                                        ownerName = ownerName.trim(),
                                        accountName = accountName.trim(),
                                        openingCents = parseAmount(opening) ?: 0L,
                                        deliveryPartners = partners,
                                        pickupNames = pickups,
                                        expenseCategories = categories,
                                        lockEnabled = lockEnabled,
                                        orderPrefix = prefix.ifBlank { "ORD" },
                                        online = online,
                                        serverUrl = serverUrl.trim(),
                                        anonKey = anonKey.trim(),
                                        email = email.trim(),
                                        password = password,
                                        createOnlineShop = firstPhone,
                                        shopCode = shopCode.trim(),
                                    ),
                                )
                            }
                        },
                        enabled = !busy && canContinue,
                        modifier = Modifier.weight(1f).testTag(if (last) "setup-start" else "setup-next"),
                    ) {
                        if (busy) {
                            CircularProgressIndicator(modifier = Modifier.height(18.dp).width(18.dp))
                        } else {
                            Text(if (last) "Create shop" else "Continue")
                        }
                    }
                }

                if (step == 0) {
                    Spacer(
                        Modifier
                            .height(3.dp)
                            .width(48.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }
    }
}
