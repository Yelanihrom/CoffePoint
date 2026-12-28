package ru.coffeepoint

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import ru.coffeepoint.feature.dashboard.component.StationCard
import ru.coffeepoint.feature.dashboard.model.DashboardMode
import ru.coffeepoint.feature.station.component.StationCommentDialog
import ru.coffeepoint.feature.station.model.*
import ru.coffeepoint.ui.theme.CoffeePointTheme

class StationCommentTest {
    @get:Rule val compose = createComposeRule()
    private fun detail(comment: String) = StationDetail(
        CoffeeStation(7, "Station", lastServiceDate = "", salesAfterService = 0, comment = comment),
        StationInventory(0, 0, 0, 0, 0, 0, 0, 0),
        StationSettings(cupsMax = 10, lidsMax = 0, coffeeMax = 0, milkMax = 0, chocolateMax = 0, toppingMax = 0))

    @Test fun supplierSeesCommentBelowSupplyAndHasNoEditAction() {
        compose.setContent { CoffeePointTheme { StationCard(detail("Ключ у охраны"), DashboardMode.SUPPLY, false, false, false) } }
        compose.onNodeWithText("Ключ у охраны").assertIsDisplayed()
        compose.onNodeWithContentDescription("Редактировать заметку").assertDoesNotExist()
        val heading = compose.onNodeWithText("Нужно поставить", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val comment = compose.onNodeWithText("Ключ у охраны", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(comment.top > heading.bottom)
        val noteHeading = compose.onNodeWithText("Заметка", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(noteHeading.top > heading.bottom)
        assertTrue(comment.top >= noteHeading.bottom)
    }

    @Test fun managerCommentIconDoesNotOpenStation() {
        var edited = 0
        var opened = 0
        compose.setContent { CoffeePointTheme {
            StationCard(detail(""), DashboardMode.SUPPLY, false, false, false,
                onEditComment = { edited++ }, onClick = { opened++ })
        } }
        compose.onNodeWithContentDescription("Редактировать заметку").performClick()
        compose.runOnIdle { assertEquals(1, edited); assertEquals(0, opened) }
    }

    @Test fun operatorViewDoesNotShowSupplierComment() {
        compose.setContent { CoffeePointTheme { StationCard(detail("Ключ у охраны"), DashboardMode.ALL_STATIONS, false, false, false) } }
        compose.onNodeWithText("Ключ у охраны").assertDoesNotExist()
        compose.onNodeWithContentDescription("Редактировать заметку").assertDoesNotExist()
        compose.onNodeWithText("Заметка").assertDoesNotExist()
    }

    @Test fun editorSavesMultilineAndAllowsClearing() {
        var saved: String? = null
        compose.setContent { CoffeePointTheme {
            StationCommentDialog(7, "Старый текст", onDismiss = {}, onSave = { saved = it })
        } }
        val input = compose.onNodeWithTag("station-comment-input")
        compose.onAllNodesWithText("Заметка для снабженца").assertCountEquals(2)
        input.assertTextContains("Старый текст")
        input.performTextReplacement("Первая строка\nВторая строка")
        compose.onNodeWithText("СОХРАНИТЬ").performClick()
        compose.runOnIdle { assertEquals("Первая строка\nВторая строка", saved) }
        input.performTextReplacement("")
        compose.onNodeWithText("СОХРАНИТЬ").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals("", saved) }
    }

    @Test fun cancelDoesNotSaveDraft() {
        var saved = false
        var dismissed = false
        compose.setContent { CoffeePointTheme {
            StationCommentDialog(7, "", onDismiss = { dismissed = true }, onSave = { saved = true })
        } }
        compose.onNodeWithTag("station-comment-input").performTextReplacement("Черновик")
        compose.onNodeWithText("ОТМЕНИТЬ").performClick()
        compose.runOnIdle { assertTrue(dismissed); assertFalse(saved) }
    }
}
