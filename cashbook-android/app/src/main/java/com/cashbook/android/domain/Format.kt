package com.cashbook.android.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

private val takaGrouping: NumberFormat = NumberFormat.getIntegerInstance(Locale("en", "IN"))

private fun split(minor: Long): Triple<Boolean, Long, Long> {
    val negative = minor < 0
    val abs = kotlin.math.abs(minor)
    return Triple(negative, abs / 100, abs % 100)
}

/** ৳12,500 and ৳1.50 when paisa exist. */
fun money(minor: Long): String {
    val (negative, taka, paisa) = split(minor)
    val grouped = takaGrouping.format(taka)
    val body = if (paisa == 0L) grouped else "$grouped.${paisa.toString().padStart(2, '0')}"
    return (if (negative) "−" else "") + "৳" + body
}

/** Plain number for editing: 1250 or 12.50 */
fun plainAmount(minor: Long): String {
    val (_, taka, paisa) = split(minor)
    return if (paisa == 0L) taka.toString() else "$taka.${paisa.toString().padStart(2, '0')}"
}

/** Exact taka string to paisa. No Double rounding: 19.99 stays 1999. */
fun parseAmount(input: String): Long? {
    val text = input.trim()
    if (text.isEmpty() || text == ".") return null
    if (!Regex("^\\d{0,9}(\\.\\d{0,2})?$").matches(text)) return null
    val clean = if (text.endsWith(".")) text.dropLast(1) else text
    if (clean.isEmpty()) return null
    return try {
        BigDecimal(clean).movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()
    } catch (_: NumberFormatException) {
        null
    }
}

fun todayIso(): String {
    val c = Calendar.getInstance()
    return String.format(
        Locale.US,
        "%04d-%02d-%02d",
        c.get(Calendar.YEAR),
        c.get(Calendar.MONTH) + 1,
        c.get(Calendar.DAY_OF_MONTH),
    )
}

fun isoFromMillis(millis: Long): String {
    val c = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = millis }
    return String.format(
        Locale.US,
        "%04d-%02d-%02d",
        c.get(Calendar.YEAR),
        c.get(Calendar.MONTH) + 1,
        c.get(Calendar.DAY_OF_MONTH),
    )
}

fun millisFromIso(iso: String): Long? {
    val parts = iso.split("-")
    val y = parts.getOrNull(0)?.toIntOrNull() ?: return null
    val m = parts.getOrNull(1)?.toIntOrNull() ?: return null
    val d = parts.getOrNull(2)?.toIntOrNull() ?: return null
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        set(y, m - 1, d, 12, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

fun monthOf(iso: String): String = if (iso.length >= 7) iso.substring(0, 7) else iso

fun monthLabel(key: String): String {
    val parts = key.split("-")
    val y = parts.getOrNull(0)?.toIntOrNull() ?: return key
    val m = parts.getOrNull(1)?.toIntOrNull() ?: return key
    val cal = Calendar.getInstance().apply {
        set(Calendar.YEAR, y)
        set(Calendar.MONTH, m - 1)
        set(Calendar.DAY_OF_MONTH, 1)
    }
    return SimpleDateFormat("MMMM yyyy", Locale.ENGLISH).format(cal.time)
}

fun shiftMonth(key: String, delta: Int): String {
    val parts = key.split("-")
    val y = parts.getOrNull(0)?.toIntOrNull() ?: return key
    val m = parts.getOrNull(1)?.toIntOrNull() ?: return key
    val c = Calendar.getInstance().apply {
        set(y, m - 1, 1)
        add(Calendar.MONTH, delta)
    }
    return String.format(Locale.US, "%04d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1)
}

fun dateLabel(iso: String): String {
    val today = todayIso()
    if (iso == today) return "Today"
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, -1) }
    val y = String.format(
        Locale.US,
        "%04d-%02d-%02d",
        yesterday.get(Calendar.YEAR),
        yesterday.get(Calendar.MONTH) + 1,
        yesterday.get(Calendar.DAY_OF_MONTH),
    )
    if (iso == y) return "Yesterday"
    val date = runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso) }.getOrNull() ?: return iso
    val sameYear = iso.take(4) == today.take(4)
    val fmt = if (sameYear) "EEE, d MMM" else "EEE, d MMM yyyy"
    return SimpleDateFormat(fmt, Locale.ENGLISH).format(date)
}
