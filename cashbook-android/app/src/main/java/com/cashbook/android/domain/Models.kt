package com.cashbook.android.domain

import java.util.UUID

enum class Ledger { BUSINESS, PERSONAL }
enum class AccountKind { CASH, BANK, MOBILE, CARD }
enum class PotRole { WALLET, GOAL, DEBT }
enum class TxnType { IN, OUT, MOVE }

/**
 * Everything money can sit in or be aimed at.
 * WALLET – real money (cash, bank, bKash, card).
 * GOAL   – savings pot with a target; its balance is still your money.
 * DEBT   – what you owe; its balance is how much you have paid.
 */
data class Pot(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val role: PotRole,
    val kind: AccountKind = AccountKind.CASH,
    val ledger: Ledger = Ledger.PERSONAL,
    val openingMinor: Long = 0L,
    val targetMinor: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
)

data class Entry(
    val id: String = UUID.randomUUID().toString(),
    val date: String, // yyyy-MM-dd
    val type: TxnType,
    val amountMinor: Long,
    val fromPotId: String? = null,
    val toPotId: String? = null,
    val category: String = "",
    val label: String = "",
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)
