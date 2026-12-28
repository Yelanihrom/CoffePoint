package ru.coffeepoint.feature.station.model

import com.google.gson.Gson
import com.google.gson.JsonParser

data class VisitTimeWindow(val from: String, val to: String)

private val visitTimePattern = Regex("(?:[01]\\d|2[0-3]):[0-5]\\d")

fun decodeVisitTimeOverrides(json: String): Map<Int, VisitTimeWindow> = runCatching {
    if (json.isBlank()) return@runCatching emptyMap()
    JsonParser.parseString(json).asJsonObject.entrySet().associate { (key, value) ->
        val day = key.toInt()
        require(day in 1..7)
        val row = value.asJsonObject
        val window = VisitTimeWindow(row.get("from").asString, row.get("to").asString)
        require(visitTimePattern.matches(window.from) && visitTimePattern.matches(window.to))
        day to window
    }
}.getOrDefault(emptyMap())

fun encodeVisitTimeOverrides(overrides: Map<Int, VisitTimeWindow>): String {
    require(overrides.all { (day, window) -> day in 1..7 &&
        visitTimePattern.matches(window.from) && visitTimePattern.matches(window.to) })
    return Gson().toJson(overrides.toSortedMap())
}

fun visitDayNumbers(days: String): List<Int> = days.split(",")
    .mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }.distinct().sorted()
