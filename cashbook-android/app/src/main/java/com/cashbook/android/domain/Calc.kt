package com.cashbook.android.domain

/** Current balance of every pot. Debts hold how much has been paid. */
fun balances(pots: List<Pot>, entries: List<Entry>): Map<String, Long> {
    val map = pots.associate { it.id to it.openingMinor }.toMutableMap()
    for (e in entries) {
        when (e.type) {
            TxnType.IN -> e.toPotId?.let { id -> map[id] = (map[id] ?: 0L) + e.amountMinor }
            TxnType.OUT -> e.fromPotId?.let { id -> map[id] = (map[id] ?: 0L) - e.amountMinor }
            TxnType.MOVE -> {
                e.fromPotId?.let { id -> map[id] = (map[id] ?: 0L) - e.amountMinor }
                e.toPotId?.let { id -> map[id] = (map[id] ?: 0L) + e.amountMinor }
            }
        }
    }
    return map
}

/** Money you actually have. Debts are not money. */
fun totalMoney(pots: List<Pot>, balances: Map<String, Long>): Long =
    pots.filter { it.role != PotRole.DEBT }.sumOf { balances[it.id] ?: 0L }

fun ledgerMoney(pots: List<Pot>, balances: Map<String, Long>, ledger: Ledger): Long =
    pots.filter { it.role != PotRole.DEBT && it.ledger == ledger }.sumOf { balances[it.id] ?: 0L }

fun debtPaid(balance: Long): Long = balance.coerceAtLeast(0L)

fun debtLeft(target: Long, balance: Long): Long = (target - balance).coerceAtLeast(0L)

fun fraction(part: Long, whole: Long): Float =
    if (whole <= 0L) 0f else (part.toDouble() / whole).toFloat().coerceIn(0f, 1f)

fun sortEntries(entries: List<Entry>): List<Entry> =
    entries.sortedWith(compareByDescending<Entry> { it.date }.thenByDescending { it.createdAt })

fun entryTouchesLedger(entry: Entry, pots: List<Pot>, ledger: Ledger): Boolean {
    val from = pots.firstOrNull { it.id == entry.fromPotId }
    val to = pots.firstOrNull { it.id == entry.toPotId }
    return from?.ledger == ledger || to?.ledger == ledger
}

fun potOf(pots: List<Pot>, id: String?): Pot? = pots.firstOrNull { it.id == id }
