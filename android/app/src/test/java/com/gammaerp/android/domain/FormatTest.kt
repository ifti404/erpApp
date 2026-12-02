package com.gammaerp.android.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatTest {

    @Test
    fun `money hides decimals for whole taka`() {
        assertEquals("৳1,250", money(125_000))
        assertEquals("৳0", money(0))
    }

    @Test
    fun `money keeps poisha when present`() {
        assertEquals("৳1,250.50", money(125_050))
        assertEquals("৳1,250.50", moneyExact(125_050))
        assertEquals("৳1,250.00", moneyExact(125_000))
    }

    @Test
    fun `parse amount accepts separators and decimals`() {
        assertEquals(125_050L, parseAmount("1,250.50"))
        assertEquals(125_000L, parseAmount("1250"))
        assertEquals(50L, parseAmount("0.50"))
        assertNull(parseAmount(""))
        assertNull(parseAmount("."))
    }

    @Test
    fun `plain amount keeps poisha for edit fields`() {
        assertEquals("1250.50", plainAmount(125_050))
        assertEquals("1250", plainAmount(125_000))
        assertEquals("0.05", plainAmount(5))
        assertEquals("0.50", plainAmount(50))
        assertEquals("1250.50", plainAmount(parseAmount("1250.50")!!))
        assertEquals("-1250.50", plainAmount(-125_050))
    }

    @Test
    fun `initials handle one and two word names`() {
        assertEquals("RU", initials("Rahim Uddin"))
        assertEquals("AB", initials("Abdul Karim Bhuiyan"))
        assertEquals("RA", initials("Rahim"))
        assertEquals("•", initials("  "))
    }

    @Test
    fun `whatsapp link normalises bangladeshi numbers`() {
        val local = whatsappLink("01711111111", "Hi")
        assertTrue(local!!.startsWith("https://wa.me/8801711111111"))
        assertEquals(local, whatsappLink("+880 1711-111111", "Hi"))
        assertEquals(local, whatsappLink("8801711111111", "Hi"))
        assertNull(whatsappLink("", "Hi"))
        assertNull(whatsappLink("123", "Hi"))
    }

    @Test
    fun `whatsapp message is url encoded`() {
        val link = whatsappLink("01711111111", "Order ORD-01 · ৳500")!!
        assertTrue(link.contains("text="))
        assertTrue(!link.substringAfter("text=").contains(" "))
    }

    @Test
    fun `quantity label pluralises`() {
        assertEquals("1 order", quantityLabel(1, "order"))
        assertEquals("3 orders", quantityLabel(3, "order"))
        assertEquals("2 entries", quantityLabel(2, "entry", "entries"))
    }
}
