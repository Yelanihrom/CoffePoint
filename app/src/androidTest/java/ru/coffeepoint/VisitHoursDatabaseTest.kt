package ru.coffeepoint

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import ru.coffeepoint.core.data.local.AppDatabase
import ru.coffeepoint.core.data.local.DatabaseProvider
import ru.coffeepoint.core.data.local.entity.CoffeeStationEntity
import java.util.UUID

class VisitHoursDatabaseTest {
    @Test fun migrationKeepsScheduleAndPendingChanges(): Unit = runBlocking {
        for (version in 42..43) checkMigration(version)
    }

    private suspend fun checkMigration(version: Int) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "visit-hours-${UUID.randomUUID()}.db"
        try {
            val original = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
            val station = CoffeeStationEntity(id = 7, name = "Station", terminalId = null, address = "",
                lastServiceDate = "", salesAfterService = 0, rentPaidUntil = "",
                excludeFromSupplyPlanning = false, excludeFromOperatorEarnings = false,
                machinePhotoPath = null, overviewPhotoPath = null, visitDays = "1,6",
                visitTimeFrom = "08:00", visitTimeTo = "17:00", isSynced = false,
                pendingFullStationSync = true, syncError = true, syncErrorType = "CONNECTION")
            try { original.coffeeStationDao().insert(station) } finally { original.close() }
            SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use {
                if (version == 42) it.execSQL("ALTER TABLE coffee_station DROP COLUMN visitTimeOverrides")
                it.execSQL("ALTER TABLE coffee_station DROP COLUMN comment")
                it.version = version
            }
            val migrated = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(DatabaseProvider.MIGRATION_42_43, DatabaseProvider.MIGRATION_43_44).build()
            try {
                migrated.openHelper.readableDatabase.query("SELECT * FROM coffee_station WHERE id=7").use {
                    assertTrue(it.moveToFirst())
                    assertEquals("1,6", it.getString(it.getColumnIndexOrThrow("visitDays")))
                    assertEquals("08:00", it.getString(it.getColumnIndexOrThrow("visitTimeFrom")))
                    assertEquals("17:00", it.getString(it.getColumnIndexOrThrow("visitTimeTo")))
                    assertEquals("{}", it.getString(it.getColumnIndexOrThrow("visitTimeOverrides")))
                    assertEquals("", it.getString(it.getColumnIndexOrThrow("comment")))
                    assertEquals(0, it.getInt(it.getColumnIndexOrThrow("isSynced")))
                    assertEquals(1, it.getInt(it.getColumnIndexOrThrow("pendingFullStationSync")))
                    assertEquals("CONNECTION", it.getString(it.getColumnIndexOrThrow("syncErrorType")))
                }
            } finally { migrated.close() }
        } finally { context.deleteDatabase(name) }
    }
}
