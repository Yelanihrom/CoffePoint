package ru.coffeepoint

import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import ru.coffeepoint.core.data.local.DatabaseProvider
import ru.coffeepoint.core.data.mapper.*
import ru.coffeepoint.core.data.repository.StationRepository
import ru.coffeepoint.feature.station.model.*
import kotlin.random.Random

class StationCommentRepositoryTest {
    @Test fun offlineCommentSavePreservesStationInventoryAndNodesAndRetryKeepsVersion(): Unit = runBlocking {
        assumeTrue(BuildConfig.IS_TEST_ENVIRONMENT && BuildConfig.TEST_SHEETS_WEB_APP_URL.isBlank())
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = DatabaseProvider.getDatabase(context)
        val id = Random.nextInt(1_000_000, Int.MAX_VALUE)
        val detail = StationDetail(CoffeeStation(id, "Comment test", lastServiceDate = "01.11.2026 10:00",
            salesAfterService = 42, mixersServiceDate = "01.10.2026"),
            StationInventory(4, 2, 1, 1, 1, 1, 1, 1),
            StationSettings(cupsMax = 12, lidsMax = 6, coffeeMax = 6, milkMax = 10, chocolateMax = 10, toppingMax = 10))
        try {
            db.coffeeStationDao().insert(detail.toStationEntity())
            db.stationInventoryDao().insert(detail.toInventoryEntity())
            db.stationSettingsDao().insert(detail.toSettingsEntity())
            db.stationMaintenanceDao().upsertAll(detail.station.toMaintenanceEntities())
            val inventory = db.stationInventoryDao().getByStationId(id)
            val nodes = db.stationMaintenanceDao().getByStationId(id)
            val repository = StationRepository(context)
            assertFalse(repository.updateComment(id, "Ключ у охраны\nПривезти крышки"))
            val saved = db.coffeeStationDao().getById(id)!!
            assertEquals("Ключ у охраны\nПривезти крышки", saved.comment)
            assertEquals(42, saved.salesAfterService)
            assertEquals(detail.station.lastServiceDate, saved.lastServiceDate)
            assertFalse(saved.isSynced)
            assertTrue(saved.pendingFullStationSync)
            assertEquals(inventory, db.stationInventoryDao().getByStationId(id))
            assertEquals(nodes, db.stationMaintenanceDao().getByStationId(id))
            assertFalse(repository.syncStationNow(id))
            assertEquals(saved.updatedAt, db.coffeeStationDao().getById(id)!!.updatedAt)
            assertEquals(saved.comment, db.coffeeStationDao().getById(id)!!.comment)
            assertFalse(repository.updateComment(id, ""))
            assertEquals("", db.coffeeStationDao().getById(id)!!.comment)
        } finally {
            WorkManager.getInstance(context).cancelUniqueWork("google_sheets_sync_now").result.get()
            db.stationInventoryDao().deleteByStationId(id)
            db.stationSettingsDao().deleteByStationId(id)
            db.coffeeStationDao().deleteById(id)
        }
    }
}
