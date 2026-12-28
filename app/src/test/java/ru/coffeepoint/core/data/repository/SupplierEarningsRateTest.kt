package ru.coffeepoint.core.data.repository

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class SupplierEarningsRateTest {
    @Test fun rateChangesAtMoscowMidnightOnJanuaryFirst() {
        for ((timestamp, expected) in listOf(
            "2026-12-26T12:00:00Z" to 2000,
            "2026-12-31T20:59:59.999Z" to 2000,
            "2026-12-31T21:00:00Z" to 2500,
            "2027-01-01T12:00:00Z" to 2500
        )) {
            assertEquals(timestamp, expected,
                SupplierServiceCompletionRepository.earningsForVisit(Instant.parse(timestamp)))
        }
    }
}
