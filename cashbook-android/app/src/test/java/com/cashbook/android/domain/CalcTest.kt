package com.cashbook.android.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalcTest {
    private val cash = Pot(
        id = "cash",
        name = "Cash",
        role = PotRole.WALLET,
        ledger = Ledger.PERSONAL,
        openingMinor = 100_00L,
    )
    private val goal = Pot(
        id = "goal",
        name = "Phone",
        role = PotRole.GOAL,
        ledger = Ledger.PERSONAL,
        targetMinor = 500_00L,
    )
    private val debt = Pot(
        id = "debt",
        name = "Loan",
        role = PotRole.DEBT,
        ledger = Ledger.BUSINESS,
        targetMinor = 200_00L,
    )
    private val business = Pot(
        id = "biz",
        name = "Business cash",
        role = PotRole.WALLET,
        ledger = Ledger.BUSINESS,
    )

    @Test
    fun balances_applyInOutAndMove() {
        val entries = listOf(
            Entry(date = "2026-11-01", type = TxnType.IN, amountMinor = 50_00L, toPotId = "cash"),
            Entry(date = "2026-11-02", type = TxnType.OUT, amountMinor = 20_00L, fromPotId = "cash"),
            Entry(date = "2026-11-03", type = TxnType.MOVE, amountMinor = 30_00L, fromPotId = "cash", toPotId = "goal"),
        )
        val result = balances(listOf(cash, goal), entries)
        assertEquals(100_00L, result["cash"])
        assertEquals(30_00L, result["goal"])
    }

    @Test
    fun totalMoney_excludesDebts() {
        val entries = listOf(
            Entry(date = "2026-11-01", type = TxnType.OUT, amountMinor = 10_00L, fromPotId = "cash"),
            Entry(date = "2026-11-02", type = TxnType.MOVE, amountMinor = 40_00L, fromPotId = "cash", toPotId = "goal"),
            Entry(date = "2026-11-03", type = TxnType.MOVE, amountMinor = 25_00L, fromPotId = "cash", toPotId = "debt"),
        )
        val result = balances(listOf(cash, goal, debt), entries)
        // cash 100 - 10 - 40 - 25 = 25, goal 40; the debt payment is not money.
        assertEquals(65_00L, totalMoney(listOf(cash, goal, debt), result))
        assertEquals(40_00L, result["goal"])
        assertEquals(25_00L, result["debt"])
    }

    @Test
    fun ledgerMoney_keepsBusinessAndPersonalApart() {
        val entries = listOf(
            Entry(date = "2026-11-01", type = TxnType.IN, amountMinor = 10_00L, toPotId = "biz"),
        )
        val result = balances(listOf(cash, goal, business), entries)
        assertEquals(100_00L, ledgerMoney(listOf(cash, goal, business), result, Ledger.PERSONAL))
        assertEquals(10_00L, ledgerMoney(listOf(cash, goal, business), result, Ledger.BUSINESS))
    }

    @Test
    fun debtLeft_isOwedMinusPaidAndNeverNegative() {
        assertEquals(175_00L, debtLeft(200_00L, 25_00L))
        assertEquals(0L, debtLeft(200_00L, 250_00L))
    }

    @Test
    fun parseAmount_keepsExactPaisa() {
        // The bug this guards: Double maths made 19.99 become 1998.
        assertEquals(1999L, parseAmount("19.99")!!)
        assertEquals(29L, parseAmount("0.29")!!)
        assertEquals(125000L, parseAmount("1250")!!)
        assertEquals(150L, parseAmount("1.5")!!)
        assertEquals(1200L, parseAmount("12.")!!)
        assertNull(parseAmount(""))
        assertNull(parseAmount("12.345"))
        assertNull(parseAmount("abc"))
        assertNull(parseAmount("-5"))
    }

    @Test
    fun money_usesPaisaOnlyWhenNeeded() {
        assertEquals("৳12,500", money(1_250_000L))
        assertEquals("৳19.99", money(1999L))
        assertEquals("−৳1.50", money(-150L))
        assertEquals("৳0", money(0L))
    }
}
