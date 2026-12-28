package ru.coffeepoint.core.data.repository

import androidx.room.withTransaction
import ru.coffeepoint.BuildConfig
import ru.coffeepoint.core.auth.UserRole
import ru.coffeepoint.core.data.local.AppDatabase
import ru.coffeepoint.core.data.local.entity.StationServiceVisitEntity
import ru.coffeepoint.core.data.local.entity.EmployeeTransactionEntity
import ru.coffeepoint.core.data.local.entity.StationMaintenanceEntity
import ru.coffeepoint.feature.station.model.TechServiceNode
import java.time.Instant
import java.time.ZoneId
import java.time.LocalDate

class SupplierServiceCompletionRepository(
    private val db: AppDatabase,
    private val recordVisits: Boolean = true,
    private val allowLocalSupplier: Boolean = BuildConfig.IS_TEST_ENVIRONMENT
) {
    suspend fun completeLocally(
        completionId: String,
        stationId: Int,
        role: UserRole,
        completedAt: Instant = Instant.now()
    ): StationServiceVisitEntity? = db.withTransaction {
        require(completionId.isNotBlank())
        require(role == UserRole.SUPPLY_OPERATOR || role == UserRole.MANAGER)
        val shouldRecord = recordVisits && role == UserRole.SUPPLY_OPERATOR
        if (shouldRecord) {
            db.stationServiceVisitDao().getById(completionId)?.let { existing ->
                require(existing.stationId == stationId) { "Visit belongs to another station" }
                return@withTransaction existing
            }
        }
        val station = checkNotNull(db.coffeeStationDao().getById(stationId)) { "Station not found" }
        val supplier = if (shouldRecord) {
            db.employeeDao().getActiveByRole("SUPPLY_OPERATOR")
                .singleOrNull()?.takeIf { allowLocalSupplier || !it.isLocalOnly }
                ?: throw LocalSupplierUnavailableException()
        } else null
        val serviceDate = completedAt.truncatedTo(java.time.temporal.ChronoUnit.MILLIS).toString()
        val inventoryDao = db.stationInventoryDao()
        val inventory = checkNotNull(inventoryDao.getByStationId(stationId)) { "Station inventory missing" }
        if (inventory.sugar != SUGAR_AFTER_SERVICE) {
            inventoryDao.insert(inventory.copy(sugar = SUGAR_AFTER_SERVICE, updatedAt = serviceDate,
                isSynced = false, syncError = false, syncErrorType = ""))
        }
        db.coffeeStationDao().insert(station.copy(
            isSynced = false,
            syncError = false,
            syncErrorType = "",
            pendingFullStationSync = station.pendingFullStationSync ||
                (!station.isSynced && !station.pendingServiceOnly && !station.pendingSupplyServiceOnly),
            pendingSupplyServiceOnly = true,
            pendingMixersServiceDate = true
        ))
        val maintenanceDao = db.stationMaintenanceDao()
        val mixer = maintenanceDao.get(stationId, TechServiceNode.MIXERS.name)
            ?: StationMaintenanceEntity(stationId, TechServiceNode.MIXERS.name)
        maintenanceDao.upsert(mixer.copy(
            lastServiceDate = serviceDate, salesAfterService = 0L,
            salesUpdatedAt = serviceDate, updatedAt = serviceDate,
            isSynced = false, syncError = false, syncErrorType = "", pendingResetSales = true
        ))
        supplier?.let {
            val timestamp = completedAt.truncatedTo(java.time.temporal.ChronoUnit.MILLIS).toString()
            val visit = StationServiceVisitEntity(
                id = completionId, employeeId = it.id, stationId = stationId,
                completedAt = timestamp, updatedAt = timestamp
            )
            db.stationServiceVisitDao().insertIfAbsent(visit)
            db.employeeTransactionDao().insertLocalEarning(EmployeeTransactionEntity(
                id = java.util.UUID.randomUUID().toString(),
                employeeId = it.id,
                type = "EARNING",
                operationDate = timestamp,
                periodFrom = null, periodTo = null, salesCount = null,
                amount = earningsForVisit(completedAt),
                comment = "",
                createdAt = timestamp, updatedAt = timestamp,
                isSynced = false, isLocalOnly = true,
                sourceType = "SUPPLY_SERVICE", sourceId = completionId
            ))
            visit
        }
    }

    companion object {
        const val EARNINGS_PER_VISIT = 2500
        const val PREVIOUS_EARNINGS_PER_VISIT = 2000
        private val rateFrom = LocalDate.of(2027, 1, 1)
        private val rateZone = ZoneId.of("Europe/Moscow")

        fun earningsForVisit(completedAt: Instant): Int =
            if (completedAt.atZone(rateZone).toLocalDate() >= rateFrom) EARNINGS_PER_VISIT
            else PREVIOUS_EARNINGS_PER_VISIT

        const val SUGAR_AFTER_SERVICE = 2
    }
}

class LocalSupplierUnavailableException : IllegalStateException("No unique active local supplier")
