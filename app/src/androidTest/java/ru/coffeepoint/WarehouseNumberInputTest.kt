package ru.coffeepoint

import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import ru.coffeepoint.shared.component.AppNumberInput
import ru.coffeepoint.ui.theme.CoffeePointTheme

class WarehouseNumberInputTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun signedChangesCanBeEnteredAndCleared() {
        var draft = "0"
        compose.setContent {
            var value by remember { mutableStateOf("0") }
            CoffeePointTheme {
                AppNumberInput(value, { value = it; draft = it }, allowSigned = true)
            }
        }
        compose.onNode(hasSetTextAction()).performTextReplacement("-10")
        compose.runOnIdle { assertEquals("-10", draft) }
        compose.onNode(hasSetTextAction()).performTextReplacement("+25")
        compose.runOnIdle { assertEquals("+25", draft) }
        compose.onNode(hasSetTextAction()).performTextClearance()
        compose.runOnIdle { assertEquals("", draft) }
    }
}
