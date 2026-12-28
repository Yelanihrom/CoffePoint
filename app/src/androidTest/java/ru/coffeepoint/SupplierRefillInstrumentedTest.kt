package ru.coffeepoint

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import androidx.work.WorkManager
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import ru.coffeepoint.core.auth.UserRole
import ru.coffeepoint.core.data.local.AppDatabase
import ru.coffeepoint.core.data.local.DatabaseProvider
import ru.coffeepoint.core.data.local.entity.WarehouseStockEntity
import ru.coffeepoint.core.data.mapper.*
import ru.coffeepoint.core.data.repository.SupplierRefillRepository
import ru.coffeepoint.core.data.repository.SupplierRefillSaveResult
import ru.coffeepoint.feature.service.supply.ui.SupplyStockScreen
import ru.coffeepoint.feature.service.refill.ui.RefillStockScreen
import ru.coffeepoint.feature.station.model.*
import ru.coffeepoint.feature.warehouse.model.WarehouseItemType
import ru.coffeepoint.ui.theme.CoffeePointTheme
import java.io.File

class SupplierRefillInstrumentedTest {
    @Test fun extraWriteOffAndStationRefillCommitTogetherAndShortageWritesNothing(): Unit = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            seed(db, 20)
            val total = checkNotNull(ru.coffeepoint.feature.service.supply.model.combineWarehouseWriteOff(
                mapOf("cups" to 8), mapOf("cups" to 5)))
            val repository = SupplierRefillRepository(db)
            val original = db.stationInventoryDao().getByStationId(908070)!!
            assertTrue(repository.saveLocally(detail(), detail().inventory.copy(cups = 12),
                mapOf("cups" to 21)) is SupplierRefillSaveResult.Shortage)
            assertEquals(original, db.stationInventoryDao().getByStationId(908070))
            assertEquals(20, db.warehouseStockDao().getAll().single { it.itemType == "cups" }.quantity)
            assertEquals(SupplierRefillSaveResult.Saved,
                repository.saveLocally(detail(), detail().inventory.copy(cups = 12), total))
            assertEquals(12, db.stationInventoryDao().getByStationId(908070)!!.cups)
            assertEquals(7, db.warehouseStockDao().getAll().single { it.itemType == "cups" }.quantity)
        } finally { db.close() }
    }

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun detail() = StationDetail(
        CoffeeStation(id = 908070, name = "Тест пополнения", lastServiceDate = "", salesAfterService = 0),
        StationInventory(4, 0, 0, 0, 0, 0, 0, 0, garbageBags = 0),
        StationSettings(cupsMax = 12, lidsMax = 0, coffeeMax = 0, milkMax = 0, chocolateMax = 0, toppingMax = 0,
            sugarMax = 0, stirrersMax = 0, garbageBagsMax = 0)
    )
    private suspend fun seed(db: AppDatabase, cups: Int) {
        val detail = detail()
        db.coffeeStationDao().insert(detail.toStationEntity())
        db.stationInventoryDao().insert(detail.toInventoryEntity())
        db.stationSettingsDao().insert(detail.toSettingsEntity())
        WarehouseItemType.entries.forEach { type ->
            db.warehouseStockDao().insert(WarehouseStockEntity(type.code, if (type == WarehouseItemType.Cups) cups else 100))
        }
    }

    @Test fun shortageDoesNotWriteStationAndWarehouseTogether(): Unit = runBlocking {
        assumeTrue(BuildConfig.IS_TEST_ENVIRONMENT)
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            seed(db, 7)
            val result = SupplierRefillRepository(db).saveLocally(detail(), detail().inventory.copy(cups = 11), mapOf("cups" to 8))
            assertTrue(result is SupplierRefillSaveResult.Shortage)
            assertEquals(4, db.stationInventoryDao().getByStationId(908070)!!.cups)
            assertEquals(7, db.warehouseStockDao().getAll().single { it.itemType == "cups" }.quantity)
            assertTrue(db.stationInventoryDao().getByStationId(908070)!!.isSynced)
        } finally { db.close() }
    }

    @Test fun actualElevenAndAddedEightAreSavedIndependently(): Unit = runBlocking {
        assumeTrue(BuildConfig.IS_TEST_ENVIRONMENT)
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            seed(db, 20)
            val result = SupplierRefillRepository(db).saveLocally(detail(), detail().inventory.copy(cups = 11), mapOf("cups" to 8))
            assertEquals(SupplierRefillSaveResult.Saved, result)
            val inventory = db.stationInventoryDao().getByStationId(908070)!!
            val stock = db.warehouseStockDao().getAll().single { it.itemType == "cups" }
            assertEquals(11, inventory.cups)
            assertEquals(12, stock.quantity)
            assertFalse(inventory.isSynced)
            assertFalse(stock.isSynced)
            assertEquals(inventory.updatedAt, stock.updatedAt)
            assertTrue(inventory.updatedAt.matches(Regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z")))
            assertTrue(db.coffeeStationDao().getById(908070)!!.isSynced)
        } finally { db.close() }
    }

    @Test fun externalPurchaseDoesNotChangeWarehouse(): Unit = runBlocking {
        assumeTrue(BuildConfig.IS_TEST_ENVIRONMENT)
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            seed(db, 0)
            db.stationInventoryDao().insert(detail().toInventoryEntity().copy(sugar = 1))
            SupplierRefillRepository(db).saveLocally(detail(), detail().inventory.copy(cups = 11, sugar = 9), emptyMap())
            val stock = db.warehouseStockDao().getAll().single { it.itemType == "cups" }
            assertEquals(0, stock.quantity)
            assertTrue(stock.isSynced)
            assertEquals(11, db.stationInventoryDao().getByStationId(908070)!!.cups)
            assertEquals(1, db.stationInventoryDao().getByStationId(908070)!!.sugar)
        } finally { db.close() }
    }

    @Test fun supplierVerifiesBeforeRefillAndRetryDoesNotWriteOffTwice(): Unit = runBlocking {
        assumeTrue(BuildConfig.IS_TEST_ENVIRONMENT && context.packageName.endsWith(".ci"))
        assumeTrue(BuildConfig.TEST_SHEETS_WEB_APP_URL.isBlank())
        val db = DatabaseProvider.getDatabase(context)
        check(db.coffeeStationDao().getById(908070) == null) { "Test station already exists" }
        val oldStock = db.warehouseStockDao().getAll()
        var nextSteps = 0
        try {
            seed(db, 20)
            compose.setContent {
                CoffeePointTheme {
                    SupplyStockScreen(908070, onBack = {}, onNext = { nextSteps++ })
                }
            }
            compose.waitUntil(10000) { compose.onAllNodesWithText("Шаг 1 из 4 · Проверка остатков").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Склад").assertDoesNotExist()
            compose.onNodeWithText("Проверить и указать фактические остатки до пополнения").assertIsDisplayed()
            compose.onNode(hasText("4") and hasAnyAncestor(hasTestTag("stock-cups"))).assertIsDisplayed()
            compose.onNodeWithTag("stock-lids").assertExists()
            compose.onNodeWithTag("stock-sugar").assertDoesNotExist()
            compose.onNode(hasText("-") and hasAnyAncestor(hasTestTag("stock-cups"))).performClick()
            compose.onNodeWithText("Корректировка: -1").assertIsDisplayed()
            assertEquals(4, db.stationInventoryDao().getByStationId(908070)!!.cups)
            screenshot("supplier-refill-verification.png")
            compose.onNodeWithText("ДАЛЕЕ").performClick()
            compose.onNodeWithText("Шаг 2 из 4 · Пополнение").assertIsDisplayed()
            compose.onNodeWithText("Сколько добавили?").assertIsDisplayed()
            compose.onNodeWithTag("stock-sugar").assertDoesNotExist()
            compose.onNodeWithText("Склад").assertIsDisplayed()
            compose.onNode(hasText("9") and hasAnyAncestor(hasTestTag("stock-cups"))).assertIsDisplayed()
            compose.onNode(hasText("-") and hasAnyAncestor(hasTestTag("stock-cups"))).performClick()
            compose.onNodeWithText("После пополнения: 11").assertIsDisplayed()
            compose.onNodeWithText("8 / 20").assertDoesNotExist()
            screenshot("supplier-refill-added.png")
            compose.onNodeWithContentDescription("Назад").performClick()
            compose.onNodeWithText("Шаг 1 из 4 · Проверка остатков").assertIsDisplayed()
            compose.onNode(hasText("3") and hasAnyAncestor(hasTestTag("stock-cups"))).assertIsDisplayed()
            compose.onNodeWithText("ДАЛЕЕ").performClick()
            compose.onNode(hasText("8") and hasAnyAncestor(hasTestTag("stock-cups"))).assertIsDisplayed()
            compose.onNodeWithText("8 / 20").assertDoesNotExist()
            assertEquals(4, db.stationInventoryDao().getByStationId(908070)!!.cups)
            assertEquals(20, db.warehouseStockDao().getAll().single { it.itemType == "cups" }.quantity)
            compose.onNodeWithText("Дополнительно списать со склада").performScrollTo().performClick()
            compose.onNodeWithTag("additional-sugar").assertDoesNotExist()
            compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("additional-cups")))
                .performTextReplacement("3")
            compose.onNodeWithText("ПРИМЕНИТЬ").performClick()
            assertEquals(20, db.warehouseStockDao().getAll().single { it.itemType == "cups" }.quantity)
            compose.onNodeWithText("ДАЛЕЕ").performClick()
            compose.waitUntil(15000) {
                compose.onAllNodesWithText("Изменения сохранены на устройстве").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("ПРОДОЛЖИТЬ").assertIsDisplayed()
            compose.onNodeWithText("ГОТОВО").assertDoesNotExist()
            assertEquals(11, db.stationInventoryDao().getByStationId(908070)!!.cups)
            assertEquals(9, db.warehouseStockDao().getAll().single { it.itemType == "cups" }.quantity)
            compose.onNodeWithText("ПОВТОРИТЬ").performClick()
            compose.waitUntil(15000) {
                compose.onAllNodesWithText("Изменения сохранены на устройстве").fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(9, db.warehouseStockDao().getAll().single { it.itemType == "cups" }.quantity)
            compose.onNodeWithText("ПРОДОЛЖИТЬ").performClick()
            compose.runOnIdle { assertEquals(1, nextSteps) }
        } finally {
            WorkManager.getInstance(context).cancelAllWork().result.get()
            db.stationInventoryDao().deleteByStationId(908070)
            db.stationSettingsDao().deleteByStationId(908070)
            db.coffeeStationDao().deleteById(908070)
            // This test runs only in the isolated CI package and never launches background sync.
            db.openHelper.writableDatabase.execSQL("DELETE FROM warehouse_stock")
            db.warehouseStockDao().insertAll(oldStock)
        }
    }

    @Test fun verificationIsAllowedWithShortageAndExternalPurchaseUnblocksRefill(): Unit = runBlocking {
        assumeTrue(BuildConfig.IS_TEST_ENVIRONMENT && BuildConfig.TEST_SHEETS_WEB_APP_URL.isBlank())
        val db = DatabaseProvider.getDatabase(context)
        check(db.coffeeStationDao().getById(908070) == null)
        val oldStock = db.warehouseStockDao().getAll()
        try {
            seed(db, 7)
            compose.setContent { CoffeePointTheme { SupplyStockScreen(908070, {}, {}) } }
            compose.waitUntil(10000) { compose.onAllNodesWithText("Шаг 1 из 4 · Проверка остатков").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Не хватает остатков на складе").assertDoesNotExist()
            compose.onNodeWithText("ДАЛЕЕ").assertIsEnabled().performClick()
            compose.onNodeWithText("Шаг 2 из 4 · Пополнение").assertIsDisplayed()
            compose.onNodeWithText("Не хватает остатков на складе").assertIsDisplayed()
            compose.onNodeWithText("ДАЛЕЕ").assertIsNotEnabled()
            compose.onNodeWithText("Склад").performClick()
            compose.onNodeWithText("Сторонняя закупка").performClick()
            compose.onNodeWithText("ДАЛЕЕ").assertIsEnabled()
            compose.onNodeWithText("Не хватает остатков на складе").assertDoesNotExist()
            assertEquals(4, db.stationInventoryDao().getByStationId(908070)!!.cups)
            assertEquals(7, db.warehouseStockDao().getAll().single { it.itemType == "cups" }.quantity)
        } finally {
            WorkManager.getInstance(context).cancelAllWork().result.get()
            db.stationInventoryDao().deleteByStationId(908070)
            db.stationSettingsDao().deleteByStationId(908070)
            db.coffeeStationDao().deleteById(908070)
            db.openHelper.writableDatabase.execSQL("DELETE FROM warehouse_stock")
            db.warehouseStockDao().insertAll(oldStock)
        }
    }

    @Test fun operatorRefillKeepsOwnTwoStepFlowAndDoesNotWriteOffWarehouse(): Unit = runBlocking {
        assumeTrue(BuildConfig.IS_TEST_ENVIRONMENT && BuildConfig.TEST_SHEETS_WEB_APP_URL.isBlank())
        val db = DatabaseProvider.getDatabase(context)
        check(db.coffeeStationDao().getById(908070) == null)
        val oldStock = db.warehouseStockDao().getAll()
        var nextSteps = 0
        try {
            seed(db, 20)
            compose.setContent {
                CoffeePointTheme { RefillStockScreen(908070, UserRole.OPERATOR, {}, { nextSteps++ }) }
            }
            compose.waitUntil(10000) { compose.onAllNodesWithText("Шаг 1 из 2").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Источник списания").assertDoesNotExist()
            repeat(10) { compose.onNode(hasText("+") and hasAnyAncestor(hasTestTag("stock-cups"))).performClick() }
            compose.onNode(hasText("12") and hasAnyAncestor(hasTestTag("stock-cups"))).assertIsDisplayed()
            compose.onNodeWithText("ДАЛЕЕ").performClick()
            compose.waitUntil(10000) { nextSteps == 1 }
            assertEquals(12, db.stationInventoryDao().getByStationId(908070)!!.cups)
            assertEquals(20, db.warehouseStockDao().getAll().single { it.itemType == "cups" }.quantity)
            assertEquals("", db.coffeeStationDao().getById(908070)!!.lastServiceDate)
        } finally {
            WorkManager.getInstance(context).cancelAllWork().result.get()
            db.stationInventoryDao().deleteByStationId(908070)
            db.stationSettingsDao().deleteByStationId(908070)
            db.coffeeStationDao().deleteById(908070)
            db.openHelper.writableDatabase.execSQL("DELETE FROM warehouse_stock")
            db.warehouseStockDao().insertAll(oldStock)
        }
    }

    private fun screenshot(name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(context.getExternalFilesDir(null), name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
