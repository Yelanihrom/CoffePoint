package ru.coffeepoint

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import ru.coffeepoint.shared.component.AppNumberStepper
import ru.coffeepoint.ui.theme.CoffeePointTheme

class AppNumberStepperTest {
    @get:Rule val compose = createComposeRule()

    @Test fun reusesManualInputButtonsAndSignedMode() {
        compose.setContent {
            var input by remember { mutableStateOf("0") }
            CoffeePointTheme {
                AppNumberStepper(input, { input = it },
                    onMinus = { input = "-1" }, onPlus = { input = "1" },
                    canDecrease = true, canIncrease = true, allowSigned = true)
            }
        }
        compose.onNodeWithText("-").performClick()
        compose.onNode(hasSetTextAction()).assertTextEquals("-1")
        compose.onNodeWithText("+").performClick()
        compose.onNode(hasSetTextAction()).assertTextEquals("1")
        compose.onNode(hasSetTextAction()).performTextReplacement("-25")
        compose.onNode(hasSetTextAction()).assertTextEquals("-25")
    }

    @Test fun disabledStateBlocksAllControls() {
        compose.setContent { CoffeePointTheme {
            AppNumberStepper("0", {}, {}, {}, true, true, enabled = false)
        } }
        compose.onNodeWithText("-").assertIsNotEnabled()
        compose.onNodeWithText("+").assertIsNotEnabled()
        compose.onNodeWithText("0").assertIsNotEnabled()
    }
}
