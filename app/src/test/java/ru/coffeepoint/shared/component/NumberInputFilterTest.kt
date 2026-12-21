package ru.coffeepoint.shared.component

import org.junit.Assert.assertEquals
import org.junit.Test

class NumberInputFilterTest {
    @Test fun `unsigned input preserves digit only behavior`() {
        assertEquals("123", filterNumberInput("-1+2a3", false))
    }

    @Test fun `signed input permits only leading sign`() {
        assertEquals("-123", filterNumberInput("-1+2a3", true))
        assertEquals("+12", filterNumberInput("+12", true))
        assertEquals("", filterNumberInput("", true))
        assertEquals("-", filterNumberInput("-", true))
    }
}
