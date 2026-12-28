package ru.coffeepoint

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import ru.coffeepoint.feature.station.component.VisitHoursEditor
import ru.coffeepoint.feature.station.model.VisitTimeWindow
import ru.coffeepoint.ui.theme.CoffeePointTheme

class VisitHoursEditorTest {
    @get:Rule val compose = createComposeRule()

    @Test fun normalWidthKeepsDayAndTimeOnOneCompactRow() {
        compose.setContent {
            CoffeePointTheme {
                Column(Modifier.width(340.dp)) {
                    VisitHoursEditor("1,2,3,4,5", "09:00", "18:00", emptyMap(), {}, {}, {}, { _, _, _ -> }, {})
                }
            }
        }
        val first = compose.onNodeWithTag("visit-day-1").fetchSemanticsNode().boundsInRoot
        val second = compose.onNodeWithTag("visit-day-2").fetchSemanticsNode().boundsInRoot
        val input = compose.onNodeWithTag("visit-day-1-0").fetchSemanticsNode().boundsInRoot
        assertTrue(input.top >= first.top)
        assertTrue(input.bottom <= first.bottom)
        assertTrue(first.height < input.height * 1.5f)
        assertTrue(second.top >= first.bottom)
        compose.onNodeWithContentDescription("Пн С 09:00").assertIsDisplayed()
    }

    @Test fun resetRestoresDefaultAndOffDayHidesFields() {
        compose.setContent {
            var overrides by remember { mutableStateOf(mapOf(1 to VisitTimeWindow("10:00", "14:00"))) }
            var active by remember { mutableStateOf(true) }
            CoffeePointTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    VisitHoursEditor(if (active) "1" else "", "09:00", "18:00", overrides,
                        onDayToggled = { active = !active }, onTimeFromChanged = {}, onTimeToChanged = {},
                        onDayTimeChanged = { day, from, to -> overrides = overrides + (day to VisitTimeWindow(from, to)) },
                        onResetDayTime = { overrides = overrides - it })
                }
            }
        }
        compose.onNodeWithTag("visit-day-1-0").assertTextContains("10:00")
        compose.onNodeWithContentDescription("Общее время: Пн").performClick()
        compose.onNodeWithTag("visit-day-1-0").assertTextContains("09:00")
        compose.onAllNodes(isToggleable()).onFirst().performClick()
        compose.onNodeWithTag("visit-day-1-0").assertDoesNotExist()
    }

    @Test fun savingDisablesTimeButtons() {
        compose.setContent {
            CoffeePointTheme {
                VisitHoursEditor("1", "09:00", "18:00", emptyMap(), {}, {}, {}, { _, _, _ -> }, {}, enabled = false)
            }
        }
        compose.onNodeWithTag("visit-default-0").assertIsNotEnabled()
        compose.onNodeWithTag("visit-day-1-0").assertIsNotEnabled()
    }
}
