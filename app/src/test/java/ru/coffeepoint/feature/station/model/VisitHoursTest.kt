package ru.coffeepoint.feature.station.model

import org.junit.Assert.*
import org.junit.Test

class VisitHoursTest {
    private fun station() = CoffeeStation(7, "Station", lastServiceDate = "", salesAfterService = 0,
        visitDays = "1,2,3,4,5,6")

    @Test fun `default applies to all days and custom day survives default changes`() {
        val custom = encodeVisitTimeOverrides(mapOf(6 to VisitTimeWindow("10:00", "14:00")))
        val station = station().copy(visitTimeOverrides = custom)
        assertEquals("Пн. - Пт. 09:00-18:00\nСб. 10:00-14:00", station.visitScheduleText())
        assertEquals("Пн. - Пт. 08:00-17:00\nСб. 10:00-14:00",
            station.copy(visitTimeFrom = "08:00", visitTimeTo = "17:00").visitScheduleText())
        assertEquals("Пн. - Сб. 09:00-18:00", station.copy(visitTimeOverrides = "{}").visitScheduleText())
    }

    @Test fun `off days do not appear even with custom hours`() {
        assertEquals("Посещение недоступно", station().copy(visitDays = "").visitScheduleText())
        val station = station().copy(visitDays = "1", visitTimeOverrides =
            encodeVisitTimeOverrides(mapOf(6 to VisitTimeWindow("10:00", "14:00"))))
        assertEquals("Пн. 09:00-18:00", station.visitScheduleText())
    }

    @Test fun `json survives round trip and malformed data does not crash display`() {
        val days = mapOf(1 to VisitTimeWindow("00:00", "23:59"), 7 to VisitTimeWindow("08:00", "12:00"))
        assertEquals(days, decodeVisitTimeOverrides(encodeVisitTimeOverrides(days)))
        for (bad in listOf("", "bad", "[]", "null", "{\"8\":{\"from\":\"09:00\",\"to\":\"10:00\"}}")) {
            assertTrue(decodeVisitTimeOverrides(bad).isEmpty())
        }
    }
}
