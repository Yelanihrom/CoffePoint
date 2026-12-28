package ru.coffeepoint

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import androidx.compose.ui.graphics.asAndroidBitmap
import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import ru.coffeepoint.feature.service.supply.ui.AdditionalWarehouseWriteOffDialog
import ru.coffeepoint.ui.theme.CoffeePointTheme

class AdditionalWarehouseWriteOffDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test fun itemsUseTwoColumnsAndCompactInputs() {
        compose.setContent { CoffeePointTheme {
            AdditionalWarehouseWriteOffDialog(emptyMap(), mapOf("cups" to 120, "lids" to 100), mapOf("cups" to 8), {}, {})
        } }
        val cups = compose.onNodeWithTag("additional-cups").fetchSemanticsNode().boundsInRoot
        val lids = compose.onNodeWithTag("additional-lids").fetchSemanticsNode().boundsInRoot
        assertEquals(cups.top, lids.top, 1f)
        assertEquals(cups.width, lids.width, 1f)
        assertTrue(cups.right < lids.left)
        val input = compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("additional-cups")))
            .fetchSemanticsNode().boundsInRoot
        assertTrue(input.width < cups.width * 0.65f)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bitmap = compose.onNode(isDialog()).captureToImage().asAndroidBitmap()
        File(context.getExternalFilesDir(null), "additional-write-off-grid.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun combinesWithStationRefillBlocksShortageAndExcludesSugar() {
        var applied: Map<String, Int>? = null
        compose.setContent { CoffeePointTheme {
            AdditionalWarehouseWriteOffDialog(emptyMap(), mapOf("cups" to 10), mapOf("cups" to 8),
                onDismiss = {}, onApply = { applied = it })
        } }
        compose.onNodeWithTag("additional-sugar").assertDoesNotExist()
        compose.onNodeWithText("В станцию:", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Склад: 10").assertIsDisplayed()
        val cups = hasSetTextAction() and hasAnyAncestor(hasTestTag("additional-cups"))
        compose.onNode(cups).performTextReplacement("3")
        compose.onNodeWithText("ПРИМЕНИТЬ").assertIsNotEnabled()
        compose.onNode(cups).performTextReplacement("2")
        compose.onNodeWithText("ПРИМЕНИТЬ").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(mapOf("cups" to 2), applied) }
    }

    @Test fun cancelAndInvalidInputNeverApplyDraft() {
        var applied = false
        var cancelled = false
        compose.setContent { CoffeePointTheme {
            AdditionalWarehouseWriteOffDialog(emptyMap(), mapOf("cups" to 20), emptyMap(),
                onDismiss = { cancelled = true }, onApply = { applied = true })
        } }
        val cups = hasSetTextAction() and hasAnyAncestor(hasTestTag("additional-cups"))
        for (input in listOf("", "999999999999999999999")) {
            compose.onNode(cups).performTextReplacement(input)
            compose.onNodeWithText("ПРИМЕНИТЬ").assertIsNotEnabled()
        }
        compose.onNodeWithText("ОТМЕНИТЬ").performClick()
        compose.runOnIdle { assertTrue(cancelled); assertFalse(applied) }
    }
}
