package com.cashbook.android.data

import com.cashbook.android.domain.AccountKind
import com.cashbook.android.domain.Entry
import com.cashbook.android.domain.Ledger
import com.cashbook.android.domain.Pot
import com.cashbook.android.domain.PotRole
import com.cashbook.android.domain.TxnType
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class GsonRoundTripTest {
    private val gson = Gson()

    @Test
    fun storedState_roundTripsPotsEntriesCategoriesAndLabels() {
        val pots = listOf(
            Pot(
                id = "wallet",
                name = "Cash",
                role = PotRole.WALLET,
                kind = AccountKind.CASH,
                ledger = Ledger.PERSONAL,
                openingMinor = 1234L,
            ),
            Pot(
                id = "goal",
                name = "New phone",
                role = PotRole.GOAL,
                ledger = Ledger.PERSONAL,
                targetMinor = 50000L,
            ),
            Pot(
                id = "debt",
                name = "Loan",
                role = PotRole.DEBT,
                ledger = Ledger.BUSINESS,
                targetMinor = 200000L,
            ),
        )
        val entries = listOf(
            Entry(
                id = "e1",
                date = "2026-11-27",
                type = TxnType.IN,
                amountMinor = 5000L,
                toPotId = "wallet",
                category = "Salary",
                label = "November",
                note = "salary",
            ),
            Entry(id = "e2", date = "2026-11-28", type = TxnType.OUT, amountMinor = 250L, fromPotId = "wallet", category = "Food"),
            Entry(id = "e3", date = "2026-11-29", type = TxnType.MOVE, amountMinor = 1000L, fromPotId = "wallet", toPotId = "goal"),
        )
        val original = StoredState(
            pots = pots,
            entries = entries,
            categories = listOf("Salary", "Food", "Transport"),
            labels = listOf("November", "Family"),
        )

        val json = gson.toJson(original)
        val type = object : TypeToken<StoredState>() {}.type
        val restored = gson.fromJson<StoredState>(json, type)

        assertNotNull(restored)
        assertEquals(original, restored)
        assertEquals(3, restored.version)
        assertEquals(3, restored.pots?.size)
        assertEquals(3, restored.entries?.size)
        assertEquals(PotRole.GOAL, restored.pots?.get(1)?.role)
        assertEquals(50000L, restored.pots?.get(1)?.targetMinor)
        assertEquals("Salary", restored.entries?.get(0)?.category)
        assertEquals("November", restored.entries?.get(0)?.label)
        assertEquals(listOf("Salary", "Food", "Transport"), restored.categories)
        assertEquals(listOf("November", "Family"), restored.labels)
        assertEquals(TxnType.MOVE, restored.entries?.get(2)?.type)
        assertEquals("goal", restored.entries?.get(2)?.toPotId)
        assertEquals(Ledger.BUSINESS, restored.pots?.get(2)?.ledger)
    }

    @Test
    fun oldStateWithoutCategoriesOrLabels_stillLoads() {
        val json = """{"version":2,"pots":[],"entries":[{"id":"e1","date":"2026-11-01","type":"OUT","amountMinor":500,"fromPotId":"w"}]}"""
        val type = object : TypeToken<StoredState>() {}.type
        val restored = gson.fromJson<StoredState>(json, type)

        assertNotNull(restored)
        assertEquals(1, restored.entries?.size)
        assertEquals(null, restored.categories)
        assertEquals(null, restored.labels)
    }
}
