package com.gammaerp.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gammaerp.android.data.ThemeMode
import com.gammaerp.android.data.WalletData
import com.gammaerp.android.domain.initials
import com.gammaerp.android.domain.money
import com.gammaerp.android.domain.SHOP_ZONE
import com.gammaerp.android.domain.formatDateTime
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import com.gammaerp.android.ui.AppChrome
import com.gammaerp.android.ui.LocalAppChrome
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast

enum class Tone { NEUTRAL, SUCCESS, WARNING, DANGER, INFO }

/** "today", "yesterday", "3 days ago" — used by the backup line and its nudge. */
fun daysAgoLabel(at: Long, now: Long = System.currentTimeMillis()): String {
    if (at <= 0) return "never"
    val days = ((now - at) / 86_400_000L).toInt()
    return when {
        days <= 0 -> "today"
        days == 1 -> "yesterday"
        else -> "$days days ago"
    }
}

@Composable
fun toneColors(tone: Tone): Pair<Color, Color> {
    val colors = MaterialTheme.colorScheme
    return when (tone) {
        Tone.NEUTRAL -> colors.surfaceContainerHighest to colors.onSurfaceVariant
        Tone.SUCCESS -> colors.primaryContainer to colors.onPrimaryContainer
        Tone.WARNING -> colors.tertiaryContainer to colors.onTertiaryContainer
        Tone.DANGER -> colors.errorContainer to colors.onErrorContainer
        Tone.INFO -> colors.secondaryContainer to colors.onSecondaryContainer
    }
}

/* -------------------------------------------------------------- scaffolding */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenScaffold(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    floatingActionButton: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
                title = {
                    // Four actions sit beside the title now; titleMedium keeps it
                    // readable on a 320 dp screen instead of ellipsizing it away.
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                            )
                        }
                    }
                },
                actions = {
                    SyncTopButton()
                    BalanceTopButton()
                    actions()
                    com.gammaerp.android.ui.search.SearchActionButton()
                    ProfileMenuButton()
                },
            )
        },
        floatingActionButton = floatingActionButton,
        content = content,
    )
}

/**
 * Tapping the avatar opens the profile, and nothing else: settings, backup
 * and theme already live in the menu and Settings screen.
 */
@Composable
fun ProfileMenuButton(chrome: AppChrome = LocalAppChrome.current) {
    IconButton(
        onClick = chrome.onOpenProfile,
        modifier = Modifier.semantics { contentDescription = "Profile" },
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(32.dp),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                val photo by produceState<ImageBitmap?>(null, chrome.profilePhoto) {
                    value = withContext(Dispatchers.IO) {
                        runCatching {
                            chrome.profilePhoto.takeIf { it.isNotBlank() }
                                ?.let { android.graphics.BitmapFactory.decodeFile(it)?.asImageBitmap() }
                        }.getOrNull()
                    }
                }
                val image = photo
                if (image != null) {
                    Image(
                        bitmap = image,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(CircleShape),
                    )
                } else {
                    Text(
                        text = initials(chrome.userName.ifBlank { chrome.shopName }),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }
    }
}

/* --------------------------------------------------------------- money flow */

/** The single "+" every list screen puts in the bottom-right corner. */
@Composable
fun PrimaryFab(text: String, onClick: () -> Unit) {
    ExtendedFloatingActionButton(
        onClick = onClick,
        icon = { Icon(Icons.Filled.Add, contentDescription = null) },
        text = { Text(text) },
    )
}

/**
 * Picks the wallet and that wallet's channel for a money movement. The channel
 * list follows the account, and choosing a new account clears the channel.
 */
@Composable
fun AccountChannelFields(
    wallets: WalletData?,
    accountId: Int?,
    channelId: Int?,
    onAccount: (Int?) -> Unit,
    onChannel: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    accountLabel: String = "Money account",
) {
    val accounts = wallets?.accounts.orEmpty()
    val channels = wallets?.channelsFor(accountId).orEmpty()
    Column(modifier.fillMaxWidth()) {
        if (accounts.isEmpty()) {
            Text(
                "No money accounts yet. Add one in Settings → Money accounts so every taka can be traced.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            DropdownField(
                label = accountLabel,
                options = accounts,
                selected = accounts.firstOrNull { it.id == accountId },
                optionLabel = { it.name },
                onSelect = { picked ->
                    onAccount(picked.id)
                    onChannel(null)
                },
                placeholder = "Choose account",
            )
            if (channels.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                DropdownField(
                    label = "Channel used",
                    options = channels,
                    selected = channels.firstOrNull { it.id == channelId },
                    optionLabel = { it.name },
                    onSelect = { onChannel(it.id) },
                    placeholder = "Choose channel",
                )
            }
        }
    }
}

/** Small pills that show which account and channel handled a record. */
@Composable
fun FlowPills(
    accountName: String,
    channelName: String,
    chargeCents: Long = 0,
    modifier: Modifier = Modifier,
) {
    if (accountName.isBlank() && channelName.isBlank() && chargeCents <= 0) return
    Row(
        modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (accountName.isNotBlank()) StatusChip(accountName, Tone.INFO)
        if (channelName.isNotBlank()) StatusChip("via $channelName", Tone.NEUTRAL)
        if (chargeCents > 0) StatusChip("fee ${money(chargeCents)}", Tone.WARNING)
    }
}

@Composable
private fun ThemeMenuItem(
    label: String,
    mode: ThemeMode,
    icon: ImageVector,
    chrome: AppChrome,
    onDone: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        trailingIcon = {
            if (chrome.themeMode == mode) Icon(Icons.Filled.Check, contentDescription = "Selected")
        },
        onClick = {
            chrome.onThemeMode(mode)
            onDone()
        },
    )
}

/**
 * Re-runs [load] whenever the screen comes back to the foreground, so lists
 * reflect a sale or payment recorded on another screen without a manual refresh.
 */
@Composable
fun ReloadOnResume(load: () -> Unit) {
    // A sync, or a record saved on another screen, bumps the revision: reload
    // in place instead of waiting for the next resume.
    val revision = LocalAppChrome.current.dataRevision
    LaunchedEffect(revision) {
        if (revision > 0) load()
    }
    // Opening and closing a sheet bounces the host through ON_RESUME; reload at
    // most twice a second so lists do not thrash while you work.
    var lastRunAt by remember { mutableStateOf(0L) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val now = System.currentTimeMillis()
        if (now - lastRunAt > 600) {
            lastRunAt = now
            load()
        }
    }
}

/* ------------------------------------------------------------------- cards */

@Composable
fun SectionCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(22.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.padding(contentPadding)) {
            if (title != null) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (action != null) {
                        Spacer(Modifier.width(8.dp))
                        action()
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            content()
        }
    }
}

@Composable
fun StatusChip(text: String, tone: Tone = Tone.NEUTRAL, icon: ImageVector? = null) {
    val (container, content) = toneColors(tone)
    Surface(shape = CircleShape, color = container) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(13.dp))
            }
            Text(
                text,
                style = MaterialTheme.typography.labelSmall,
                color = content,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun MoneyText(
    cents: Long,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleMedium,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    Text(money(cents), modifier = modifier, style = style, color = color, maxLines = 1)
}

@Composable
fun KeyValueRow(
    label: String,
    value: String,
    emphasize: Boolean = false,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = if (emphasize) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            color = valueColor,
            maxLines = 1,
        )
    }
}

/* ------------------------------------------------------------------ states */

@Composable
fun LoadingState(message: String = "Loading…") {
    Box(Modifier.fillMaxWidth().heightIn(min = 160.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.5.dp)
            Spacer(Modifier.height(10.dp))
            Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ErrorState(message: String, onRetry: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Filled.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (onRetry != null) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onRetry) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Try again")
            }
        }
    }
}

@Composable
fun EmptyState(title: String, body: String? = null, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!body.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                body,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            )
        }
    }
}

@Composable
fun InlineWarning(text: String, modifier: Modifier = Modifier) {
    val (container, content) = toneColors(Tone.WARNING)
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small, color = container) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, color = content)
        }
    }
}

/* ----------------------------------------------------------------- dialogs */

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    confirmLabel,
                    color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/* ------------------------------------------------------------------ sheets */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormSheet(
    title: String,
    onDismiss: () -> Unit,
    primaryLabel: String? = null,
    onPrimary: (() -> Unit)? = null,
    primaryEnabled: Boolean = true,
    busy: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    // A downward drag no longer closes the sheet: a long form was easy to lose
    // by accident. Back, the scrim and the buttons still dismiss it.
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden },
    )
    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding(),
        ) {
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(14.dp))
                content()
                Spacer(Modifier.height(8.dp))
            }
            if (primaryLabel != null && onPrimary != null) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        onClick = onPrimary,
                        enabled = primaryEnabled && !busy,
                        modifier = Modifier.weight(1f),
                    ) {
                        if (busy) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text(primaryLabel)
                        }
                    }
                }
            }
        }
    }
}

/* ------------------------------------------------------------------ fields */

@Composable
fun AmountField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    enabled: Boolean = true,
    placeholder: String = "0",
) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw -> onValueChange(raw.filter { it.isDigit() || it == '.' }) },
        label = { Text(label) },
        prefix = { Text("৳") },
        singleLine = true,
        enabled = enabled,
        placeholder = { Text(placeholder) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        supportingText = hint?.let { { Text(it) } },
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun CountField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw -> onValueChange(raw.filter { it.isDigit() }) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        supportingText = hint?.let { { Text(it) } },
        modifier = modifier.fillMaxWidth(),
    )
}

/**
 * A compact read-only selector rendered as a bordered field with a dropdown.
 * Used instead of an exposed menu so long option lists scroll reliably in a
 * bottom sheet and the menu is never clipped by the text field.
 */
@Composable
fun <T> DropdownField(
    label: String,
    options: List<T>,
    selected: T?,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Choose",
    enabled: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth()) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        Box {
            Surface(
                onClick = { if (enabled) expanded = true },
                enabled = enabled,
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    1.dp,
                    if (enabled) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = selected?.let(optionLabel) ?: placeholder,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (selected == null) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        Icons.Filled.ExpandMore,
                        contentDescription = "Show options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.heightIn(max = 320.dp),
            ) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(optionLabel(option), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        onClick = {
                            expanded = false
                            onSelect(option)
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(bottom = 4.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionDateTimeField(value: String, onChange: (String) -> Unit) {
    val context = LocalContext.current
    val dateTime = remember(value) {
        runCatching { Instant.parse(value).atZone(SHOP_ZONE).toLocalDateTime() }
            .getOrDefault(LocalDateTime.now(SHOP_ZONE))
    }
    var dateOpen by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { dateOpen = true }, modifier = Modifier.weight(1f)) {
            Text(formatDateTime(value), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        OutlinedButton(onClick = {
            android.app.TimePickerDialog(context, { _, hour, minute ->
                onChange(dateTime.withHour(hour).withMinute(minute).atZone(SHOP_ZONE).toInstant().toString())
            }, dateTime.hour, dateTime.minute, false).show()
        }) { Text("Time") }
    }
    if (dateOpen) {
        val picker = rememberDatePickerState(initialSelectedDateMillis = dateTime.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { dateOpen = false },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let { millis ->
                        val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        onChange(date.atTime(dateTime.toLocalTime()).atZone(SHOP_ZONE).toInstant().toString())
                    }
                    dateOpen = false
                }) { Text("Set date") }
            },
            dismissButton = { TextButton(onClick = { dateOpen = false }) { Text("Cancel") } },
        ) { DatePicker(state = picker) }
    }
}

@Composable
fun CopyIconButton(text: String, label: String = "Text") {
    val context = LocalContext.current
    Box(Modifier.size(26.dp).clickable {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
    }, contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.ContentCopy, contentDescription = "Copy $label", modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
