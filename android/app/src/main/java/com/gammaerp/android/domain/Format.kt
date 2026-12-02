package com.gammaerp.android.domain

import com.gammaerp.android.data.Sale
import java.text.NumberFormat
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong

/** The shop runs on Dhaka time; every date shown uses it regardless of device zone. */
val SHOP_ZONE: ZoneId = ZoneId.of("Asia/Dhaka")

private val dateTimeFormatter = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", Locale.ENGLISH)
private val dateFormatter = DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH)

/** ৳1,250 — decimals only when the amount actually has poisha. */
fun money(cents: Long): String {
    val value = cents / 100.0
    val decimals = if (cents % 100L == 0L) 0 else 2
    val format = NumberFormat.getNumberInstance(Locale.US).apply {
        minimumFractionDigits = decimals
        maximumFractionDigits = decimals
    }
    return "৳" + format.format(value)
}

/** ৳1,250.00 */
fun moneyExact(cents: Long): String {
    val format = NumberFormat.getNumberInstance(Locale.US).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }
    return "৳" + format.format(cents / 100.0)
}

/**
 * "1250.50", "1250" — plain text for an edit field. Unlike `cents / 100` this keeps
 * the poisha, so re-saving a price never rounds the stored amount down.
 */
fun plainAmount(cents: Long): String {
    val sign = if (cents < 0) "-" else ""
    val absolute = kotlin.math.abs(cents)
    val whole = absolute / 100
    val poisha = (absolute % 100).toInt()
    return if (poisha == 0) "$sign$whole" else "$sign$whole." + poisha.toString().padStart(2, '0')
}

/** Parses "1250.50" or "1,250" into integer poisha. */
fun parseAmount(value: String): Long? {
    val cleaned = value.filter { it.isDigit() || it == '.' }
    if (cleaned.isEmpty() || cleaned == ".") return null
    val dot = cleaned.indexOf('.')
    val normalized = if (dot >= 0) cleaned.substring(0, dot + 1) + cleaned.substring(dot + 1).replace(".", "") else cleaned
    val parsed = normalized.toDoubleOrNull() ?: return null
    return (parsed * 100).roundToLong()
}

fun parseInstant(iso: String): Instant? {
    if (iso.isBlank()) return null
    return runCatching { Instant.parse(iso) }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(iso).toInstant() }.getOrNull()
}

fun formatDateTime(iso: String): String =
    parseInstant(iso)?.atZone(SHOP_ZONE)?.format(dateTimeFormatter) ?: "—"

fun formatDate(iso: String): String =
    parseInstant(iso)?.atZone(SHOP_ZONE)?.format(dateFormatter) ?: "—"

fun relativeDays(iso: String): String {
    val instant = parseInstant(iso) ?: return "—"
    val days = ((System.currentTimeMillis() - instant.toEpochMilli()) / 86_400_000L).toInt()
    return when {
        days <= 0 -> "today"
        days == 1 -> "yesterday"
        else -> "$days days ago"
    }
}

fun paymentLabel(method: String): String = when (method) {
    "cash" -> "Paid up front"
    "transfer" -> "Transfer"
    "credit" -> "Balance due"
    "cod" -> "Cash on delivery"
    else -> method.replaceFirstChar { it.uppercase() }.ifBlank { "Paid" }
}

fun initials(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    if (parts.isEmpty()) return "•"
    if (parts.size == 1) return parts[0].take(2).uppercase()
    return (parts.first().first().toString() + parts.last().first()).uppercase()
}

fun localDigits(value: String): String = value.filter { it.isDigit() }

/**
 * A wa.me link for a Bangladeshi number, or null when the number cannot be
 * turned into one. Accepts 017…, 017-…, +88017… and 88017….
 */
fun whatsappLink(phone: String, message: String): String? {
    var digits = localDigits(phone)
    if (digits.startsWith("00")) digits = digits.drop(2)
    if (!digits.startsWith("880")) {
        digits = when {
            digits.startsWith("0") -> "880" + digits.drop(1)
            digits.length == 10 -> "880$digits"
            else -> digits
        }
    }
    if (digits.length < 11 || digits.length > 15) return null
    return "https://wa.me/$digits?text=" + java.net.URLEncoder.encode(message, "UTF-8")
}

fun receiptMessage(sale: Sale): String = buildList {
    add("Receipt ${sale.orderLabel}")
    sale.items.forEach { add("${it.name} × ${it.qty} — ${money(it.lineTotalCents)}") }
    add("Total: ${money(sale.totalCents)}")
    if (sale.discountCents > 0) add("Discount: −${money(sale.discountCents)}")
    if (sale.advanceCents > 0) add("Paid: ${money(sale.advanceCents)}")
    if (sale.codCents > 0) add("Cash on delivery: ${money(sale.codCents)}")
    if (sale.dueCents > 0) add("Due: ${money(sale.dueCents)}")
    add("Thank you.")
}.filter { it.isNotBlank() }.joinToString("\n")

fun reminderMessage(customerName: String, balanceCents: Long, shopName: String): String = buildList {
    add("Hello ${customerName.ifBlank { "there" }},")
    add("This is a friendly reminder from ${shopName.ifBlank { "our shop" }} that ${money(balanceCents)} is still due on your account.")
    add("Thank you.")
}.joinToString("\n")

fun quantityLabel(count: Int, singular: String, plural: String = "${singular}s"): String =
    "$count ${if (count == 1) singular else plural}"
