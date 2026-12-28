package ru.coffeepoint.core.data.local

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import ru.coffeepoint.BuildConfig

object DatabaseProvider {

    @Volatile
    private var INSTANCE: AppDatabase? = null

    fun getDatabase(context: Context): AppDatabase {

        return INSTANCE ?: synchronized(this) {

            INSTANCE ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "coffee_point.db"
            )
                .addMigrations(
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,
                    MIGRATION_10_11,
                    MIGRATION_11_12,
                    MIGRATION_12_13,
                    MIGRATION_13_14,
                    MIGRATION_14_15,
                    MIGRATION_15_16,
                    MIGRATION_16_17,
                    MIGRATION_17_18,
                    MIGRATION_18_19,
                    MIGRATION_19_20,
                    MIGRATION_20_21,
                    MIGRATION_21_22,
                    MIGRATION_22_23,
                    MIGRATION_23_24,
                    MIGRATION_24_25,
                    MIGRATION_25_26,
                    MIGRATION_26_27,
                    MIGRATION_27_28,
                    MIGRATION_28_29,
                    MIGRATION_29_30,
                    MIGRATION_30_31,
                    MIGRATION_31_32,
                    MIGRATION_32_33,
                    MIGRATION_33_34,
                    MIGRATION_34_35,
                    MIGRATION_35_36,
                    MIGRATION_36_37,
                    MIGRATION_37_38,
                    MIGRATION_38_39,
                    MIGRATION_39_40,
                    MIGRATION_40_41,
                    MIGRATION_41_42,
                    MIGRATION_42_43,
                    MIGRATION_43_44
                )
                .addCallback(object : RoomDatabase.Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        if (BuildConfig.IS_TEST_ENVIRONMENT) LocalTestEmployees.ensureSupplier(db)
                    }
                })
                .build()
                .also {
                    INSTANCE = it
                }

        }

    }

    internal val MIGRATION_43_44 = object : Migration(43, 44) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE coffee_station ADD COLUMN comment TEXT NOT NULL DEFAULT ''")
        }
    }

    internal val MIGRATION_42_43 = object : Migration(42, 43) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE coffee_station ADD COLUMN visitTimeOverrides TEXT NOT NULL DEFAULT '{}'")
        }
    }

    internal val MIGRATION_41_42 = object : Migration(41, 42) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE maintenance_settings ADD COLUMN updatedAt TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE maintenance_settings ADD COLUMN isSynced INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE maintenance_settings ADD COLUMN syncError INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE maintenance_settings ADD COLUMN syncErrorType TEXT NOT NULL DEFAULT ''")
            // Existing local-only rules must survive the first server import.
            db.execSQL("UPDATE maintenance_settings SET isSynced = 0, updatedAt = strftime('%Y-%m-%dT%H:%M:%fZ','now')")
        }
    }

    internal val MIGRATION_40_41 = object : Migration(40, 41) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""CREATE TABLE IF NOT EXISTS maintenance_settings (
                nodeType TEXT NOT NULL PRIMARY KEY, intervalDays INTEGER NOT NULL, salesLimit INTEGER NOT NULL
            )""")
        }
    }

    internal val MIGRATION_39_40 = object : Migration(39, 40) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE station_maintenance ADD COLUMN pendingResetSales INTEGER NOT NULL DEFAULT 0")
            db.execSQL("""UPDATE station_maintenance SET pendingResetSales = 1,
                lastServiceDate = salesUpdatedAt WHERE isSynced = 0 AND salesAfterService = 0 AND salesUpdatedAt <> ''""")
        }
    }

    internal val MIGRATION_38_39 = object : Migration(38, 39) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // Rebuild the parent without its six dates before creating foreign-key children.
            db.execSQL("""CREATE TABLE coffee_station_new (
                id INTEGER NOT NULL PRIMARY KEY, name TEXT NOT NULL, terminalId INTEGER,
                address TEXT NOT NULL, visitDays TEXT NOT NULL, visitTimeFrom TEXT NOT NULL,
                visitTimeTo TEXT NOT NULL, lastServiceDate TEXT NOT NULL, salesAfterService INTEGER NOT NULL,
                rentPaidUntil TEXT NOT NULL, excludeFromSupplyPlanning INTEGER NOT NULL,
                excludeFromOperatorEarnings INTEGER NOT NULL, machinePhotoPath TEXT, overviewPhotoPath TEXT,
                updatedAt TEXT NOT NULL, isSynced INTEGER NOT NULL, syncError INTEGER NOT NULL,
                syncErrorType TEXT NOT NULL, pendingServiceOnly INTEGER NOT NULL,
                pendingFullStationSync INTEGER NOT NULL, pendingSupplyServiceOnly INTEGER NOT NULL,
                pendingMixersServiceDate INTEGER NOT NULL, pendingLiquidWasteContainerServiceDate INTEGER NOT NULL
            )""")
            val columns = """id, name, terminalId, address, visitDays, visitTimeFrom, visitTimeTo,
                lastServiceDate, salesAfterService, rentPaidUntil, excludeFromSupplyPlanning,
                excludeFromOperatorEarnings, machinePhotoPath, overviewPhotoPath, updatedAt,
                isSynced, syncError, syncErrorType, pendingServiceOnly, pendingFullStationSync,
                pendingSupplyServiceOnly, pendingMixersServiceDate, pendingLiquidWasteContainerServiceDate"""
            db.execSQL("INSERT INTO coffee_station_new ($columns) SELECT $columns FROM coffee_station")
            db.execSQL("""CREATE TEMP TABLE maintenance_migration AS SELECT * FROM coffee_station""")
            db.execSQL("DROP TABLE coffee_station")
            db.execSQL("ALTER TABLE coffee_station_new RENAME TO coffee_station")
            db.execSQL("""CREATE TABLE station_maintenance (
                stationId INTEGER NOT NULL, nodeType TEXT NOT NULL, lastServiceDate TEXT NOT NULL,
                salesAfterService INTEGER, salesUpdatedAt TEXT NOT NULL, updatedAt TEXT NOT NULL,
                isSynced INTEGER NOT NULL, syncError INTEGER NOT NULL, syncErrorType TEXT NOT NULL,
                pendingFullStationSync INTEGER NOT NULL, PRIMARY KEY (stationId, nodeType),
                FOREIGN KEY (stationId) REFERENCES coffee_station (id) ON DELETE CASCADE
            )""")
            db.execSQL("CREATE INDEX index_station_maintenance_stationId ON station_maintenance (stationId)")
            val full = "(pendingFullStationSync = 1 OR (isSynced = 0 AND pendingServiceOnly = 0 AND pendingSupplyServiceOnly = 0))"
            val fields = listOf(
                Triple("MIXERS", "mixersServiceDate", "pendingMixersServiceDate = 1"),
                Triple("LIQUID_WASTE_CONTAINER", "liquidWasteContainerServiceDate", "pendingLiquidWasteContainerServiceDate = 1"),
                Triple("BREW_UNIT", "brewUnitServiceDate", "0"),
                Triple("COFFEE_GRINDER", "coffeeGrinderServiceDate", "0"),
                Triple("EXPANSION_TANK", "expansionTankServiceDate", "0"),
                Triple("EXHAUST", "exhaustServiceDate", "0")
            )
            fields.forEach { (node, date, pending) ->
                val dirty = "($full OR $pending)"
                db.execSQL("""INSERT INTO station_maintenance SELECT id, '$node', $date, NULL, '', updatedAt,
                    CASE WHEN $dirty THEN 0 ELSE 1 END,
                    CASE WHEN $dirty THEN syncError ELSE 0 END,
                    CASE WHEN $dirty THEN syncErrorType ELSE '' END,
                    CASE WHEN $full THEN 1 ELSE 0 END FROM maintenance_migration""")
            }
            db.execSQL("DROP TABLE maintenance_migration")
        }
    }

    internal val MIGRATION_37_38 = object : Migration(37, 38) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE employees_transactions ADD COLUMN sourceType TEXT")
            db.execSQL("ALTER TABLE employees_transactions ADD COLUMN sourceId TEXT")
            db.execSQL("ALTER TABLE employees_transactions ADD COLUMN isLocalOnly INTEGER NOT NULL DEFAULT 0")
            db.execSQL("CREATE UNIQUE INDEX index_employees_transactions_sourceType_sourceId ON employees_transactions (sourceType, sourceId)")
        }
    }

    internal val MIGRATION_36_37 = object : Migration(36, 37) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE employees ADD COLUMN isLocalOnly INTEGER NOT NULL DEFAULT 0")
        }
    }

    internal val MIGRATION_35_36 = object : Migration(35, 36) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS station_service_visits (
                    id TEXT NOT NULL PRIMARY KEY,
                    employeeId INTEGER NOT NULL,
                    stationId INTEGER NOT NULL,
                    completedAt TEXT NOT NULL,
                    createdAt TEXT,
                    updatedAt TEXT NOT NULL,
                    isSynced INTEGER NOT NULL DEFAULT 0,
                    syncError INTEGER NOT NULL DEFAULT 0,
                    syncErrorType TEXT NOT NULL DEFAULT ''
                )
            """.trimIndent())
            db.execSQL("CREATE INDEX IF NOT EXISTS index_station_service_visits_employeeId_completedAt ON station_service_visits (employeeId, completedAt)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_station_service_visits_stationId_completedAt ON station_service_visits (stationId, completedAt)")
        }
    }

    private val MIGRATION_3_4 = object : Migration(3, 4) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                "ALTER TABLE coffee_station ADD COLUMN rentPaidUntil TEXT NOT NULL DEFAULT ''"
            )

        }

    }

    private val MIGRATION_4_5 = object : Migration(4, 5) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                "ALTER TABLE coffee_station ADD COLUMN excludeFromSupplyPlanning INTEGER NOT NULL DEFAULT 0"
            )

        }

    }

    private val MIGRATION_5_6 = object : Migration(5, 6) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                "ALTER TABLE coffee_station ADD COLUMN liquidWasteContainerServiceDate TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE coffee_station ADD COLUMN brewUnitServiceDate TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE coffee_station ADD COLUMN coffeeGrinderServiceDate TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE coffee_station ADD COLUMN exhaustServiceDate TEXT NOT NULL DEFAULT ''"
            )

        }

    }

    private val MIGRATION_6_7 = object : Migration(6, 7) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                "ALTER TABLE coffee_station ADD COLUMN mixersServiceDate TEXT NOT NULL DEFAULT ''"
            )

        }

    }

    private val MIGRATION_7_8 = object : Migration(7, 8) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                "ALTER TABLE coffee_station ADD COLUMN expansionTankServiceDate TEXT NOT NULL DEFAULT ''"
            )

        }

    }

    private val MIGRATION_8_9 = object : Migration(8, 9) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                "ALTER TABLE coffee_station ADD COLUMN isSynced INTEGER NOT NULL DEFAULT 1"
            )
            db.execSQL(
                "ALTER TABLE station_inventory ADD COLUMN isSynced INTEGER NOT NULL DEFAULT 1"
            )
            db.execSQL(
                "ALTER TABLE station_settings ADD COLUMN isSynced INTEGER NOT NULL DEFAULT 1"
            )

        }

    }

    private val MIGRATION_9_10 = object : Migration(9, 10) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                """
                CREATE TABLE coffee_station_new (
                    id INTEGER NOT NULL PRIMARY KEY,
                    name TEXT NOT NULL,
                    terminalId INTEGER,
                    address TEXT NOT NULL,
                    lastServiceDate TEXT NOT NULL,
                    salesAfterService INTEGER NOT NULL,
                    rentPaidUntil TEXT NOT NULL,
                    excludeFromSupplyPlanning INTEGER NOT NULL,
                    liquidWasteContainerServiceDate TEXT NOT NULL,
                    brewUnitServiceDate TEXT NOT NULL,
                    coffeeGrinderServiceDate TEXT NOT NULL,
                    mixersServiceDate TEXT NOT NULL,
                    expansionTankServiceDate TEXT NOT NULL,
                    exhaustServiceDate TEXT NOT NULL,
                    machinePhotoPath TEXT,
                    overviewPhotoPath TEXT,
                    isSynced INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO coffee_station_new (
                    id,
                    name,
                    terminalId,
                    address,
                    lastServiceDate,
                    salesAfterService,
                    rentPaidUntil,
                    excludeFromSupplyPlanning,
                    liquidWasteContainerServiceDate,
                    brewUnitServiceDate,
                    coffeeGrinderServiceDate,
                    mixersServiceDate,
                    expansionTankServiceDate,
                    exhaustServiceDate,
                    machinePhotoPath,
                    overviewPhotoPath,
                    isSynced
                )
                SELECT
                    id,
                    name,
                    terminalId,
                    address,
                    lastServiceDate,
                    salesAfterService,
                    rentPaidUntil,
                    excludeFromSupplyPlanning,
                    liquidWasteContainerServiceDate,
                    brewUnitServiceDate,
                    coffeeGrinderServiceDate,
                    mixersServiceDate,
                    expansionTankServiceDate,
                    exhaustServiceDate,
                    machinePhotoPath,
                    overviewPhotoPath,
                    isSynced
                FROM coffee_station
                """.trimIndent()
            )
            db.execSQL("DROP TABLE coffee_station")
            db.execSQL("ALTER TABLE coffee_station_new RENAME TO coffee_station")

        }

    }

    private val MIGRATION_10_11 = object : Migration(10, 11) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                "ALTER TABLE coffee_station ADD COLUMN syncError INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE station_inventory ADD COLUMN syncError INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE station_settings ADD COLUMN syncError INTEGER NOT NULL DEFAULT 0"
            )

        }

    }

    private val MIGRATION_11_12 = object : Migration(11, 12) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                "ALTER TABLE coffee_station ADD COLUMN excludeFromOperatorEarnings INTEGER NOT NULL DEFAULT 0"
            )

        }

    }

    private val MIGRATION_12_13 = object : Migration(12, 13) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                """
                CREATE TABLE station_inventory_new (
                    stationId INTEGER NOT NULL PRIMARY KEY,
                    cups INTEGER NOT NULL,
                    lids INTEGER NOT NULL,
                    coffee INTEGER NOT NULL,
                    milk INTEGER NOT NULL,
                    chocolate INTEGER NOT NULL,
                    topping INTEGER NOT NULL,
                    sugar INTEGER NOT NULL,
                    stirrers INTEGER NOT NULL,
                    isSynced INTEGER NOT NULL,
                    syncError INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO station_inventory_new (
                    stationId,
                    cups,
                    lids,
                    coffee,
                    milk,
                    chocolate,
                    topping,
                    sugar,
                    stirrers,
                    isSynced,
                    syncError
                )
                SELECT
                    stationId,
                    cups,
                    lids,
                    coffee,
                    milk,
                    chocolate,
                    topping,
                    CASE sugar
                        WHEN 'EMPTY' THEN 0
                        WHEN 'LOW' THEN 1
                        WHEN 'MEDIUM' THEN 1
                        WHEN 'FULL' THEN 2
                        ELSE 2
                    END,
                    CASE stirrers
                        WHEN 'EMPTY' THEN 0
                        WHEN 'LOW' THEN 1
                        WHEN 'MEDIUM' THEN 2
                        WHEN 'FULL' THEN 4
                        ELSE 4
                    END,
                    isSynced,
                    syncError
                FROM station_inventory
                """.trimIndent()
            )
            db.execSQL("DROP TABLE station_inventory")
            db.execSQL(
                "ALTER TABLE station_inventory_new RENAME TO station_inventory"
            )
            db.execSQL(
                "ALTER TABLE station_settings ADD COLUMN sugarMax INTEGER NOT NULL DEFAULT 2"
            )
            db.execSQL(
                "ALTER TABLE station_settings ADD COLUMN stirrersMax INTEGER NOT NULL DEFAULT 4"
            )

        }

    }

    private val MIGRATION_13_14 = object : Migration(13, 14) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                "ALTER TABLE station_inventory ADD COLUMN garbageBags INTEGER NOT NULL DEFAULT 2"
            )

        }

    }

    private val MIGRATION_14_15 = object : Migration(14, 15) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                "ALTER TABLE station_settings ADD COLUMN garbageBagsMax INTEGER NOT NULL DEFAULT 2"
            )

        }

    }

    private val MIGRATION_15_16 = object : Migration(15, 16) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                "ALTER TABLE coffee_station ADD COLUMN visitDays TEXT NOT NULL DEFAULT '1,2,3,4,5'"
            )
            db.execSQL(
                "ALTER TABLE coffee_station ADD COLUMN visitTimeFrom TEXT NOT NULL DEFAULT '09:00'"
            )
            db.execSQL(
                "ALTER TABLE coffee_station ADD COLUMN visitTimeTo TEXT NOT NULL DEFAULT '18:00'"
            )

        }

    }

    private val MIGRATION_16_17 = object : Migration(16, 17) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL("DROP TABLE IF EXISTS purchase_options")
            db.execSQL(
                """
                CREATE TABLE purchase_options (
                    id INTEGER NOT NULL PRIMARY KEY,
                    itemType TEXT NOT NULL,
                    title TEXT NOT NULL,
                    supplier TEXT NOT NULL,
                    article TEXT NOT NULL,
                    url TEXT NOT NULL,
                    maxPrice INTEGER NOT NULL,
                    isActive INTEGER NOT NULL,
                    priority INTEGER NOT NULL,
                    comment TEXT NOT NULL,
                    updatedAt TEXT NOT NULL,
                    isSynced INTEGER NOT NULL,
                    syncError INTEGER NOT NULL
                )
                """.trimIndent()
            )

        }

    }

    private val MIGRATION_17_18 = object : Migration(17, 18) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                "ALTER TABLE purchase_options RENAME TO supply_catalog"
            )

        }

    }

    private val MIGRATION_18_19 = object : Migration(18, 19) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                "ALTER TABLE coffee_station ADD COLUMN updatedAt TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE station_inventory ADD COLUMN updatedAt TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE station_settings ADD COLUMN updatedAt TEXT NOT NULL DEFAULT ''"
            )

        }

    }

    private val MIGRATION_19_20 = object : Migration(19, 20) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                "ALTER TABLE coffee_station ADD COLUMN syncErrorType TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE station_inventory ADD COLUMN syncErrorType TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE station_settings ADD COLUMN syncErrorType TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE supply_catalog ADD COLUMN syncErrorType TEXT NOT NULL DEFAULT ''"
            )

        }

    }

    private val MIGRATION_20_21 = object : Migration(20, 21) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS warehouse_stock (
                    itemType TEXT NOT NULL PRIMARY KEY,
                    quantity INTEGER NOT NULL,
                    updatedAt TEXT NOT NULL
                )
                """.trimIndent()
            )

        }

    }

    private val MIGRATION_21_22 = object : Migration(21, 22) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                "ALTER TABLE warehouse_stock ADD COLUMN isSynced INTEGER NOT NULL DEFAULT 1"
            )
            db.execSQL(
                "ALTER TABLE warehouse_stock ADD COLUMN syncError INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE warehouse_stock ADD COLUMN syncErrorType TEXT NOT NULL DEFAULT ''"
            )

        }

    }

    private val MIGRATION_22_23 = object : Migration(22, 23) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS operator_payment (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    paymentDate TEXT NOT NULL,
                    amount INTEGER NOT NULL,
                    comment TEXT NOT NULL,
                    createdAt TEXT NOT NULL,
                    updatedAt TEXT NOT NULL
                )
                """.trimIndent()
            )

        }

    }

    private val MIGRATION_23_24 = object : Migration(23, 24) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS employees (
                    id INTEGER NOT NULL PRIMARY KEY,
                    name TEXT NOT NULL,
                    role TEXT NOT NULL,
                    workStartDate TEXT NOT NULL,
                    isActive INTEGER NOT NULL,
                    createdAt TEXT NOT NULL,
                    updatedAt TEXT NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT OR IGNORE INTO employees (
                    id,
                    name,
                    role,
                    workStartDate,
                    isActive,
                    createdAt,
                    updatedAt
                ) VALUES (
                    1,
                    'Максим',
                    'OPERATOR',
                    '2026-09-13',
                    1,
                    '2026-09-13T00:00:00',
                    '2026-09-13T00:00:00'
                )
                """.trimIndent()
            )
            db.execSQL(
                "ALTER TABLE operator_payment ADD COLUMN employeeId INTEGER NOT NULL DEFAULT 1"
            )

        }

    }

    private val MIGRATION_24_25 = object : Migration(24, 25) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                "ALTER TABLE operator_payment RENAME TO employees_payment"
            )

        }

    }

    private val MIGRATION_25_26 = object : Migration(25, 26) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS employees_earnings (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    employeeId INTEGER NOT NULL,
                    periodFrom TEXT NOT NULL,
                    periodTo TEXT NOT NULL,
                    salesCount INTEGER NOT NULL,
                    amount INTEGER NOT NULL,
                    createdAt TEXT NOT NULL,
                    updatedAt TEXT NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE UNIQUE INDEX IF NOT EXISTS index_employees_earnings_employeeId_periodFrom_periodTo
                ON employees_earnings(employeeId, periodFrom, periodTo)
                """.trimIndent()
            )

        }

    }

    private val MIGRATION_26_27 = object : Migration(26, 27) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL("DROP TABLE IF EXISTS employees_payment")
            db.execSQL("DROP TABLE IF EXISTS employees_earnings")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS employees_transactions (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    employeeId INTEGER NOT NULL,
                    type TEXT NOT NULL,
                    operationDate TEXT NOT NULL,
                    periodFrom TEXT,
                    periodTo TEXT,
                    salesCount INTEGER,
                    amount INTEGER NOT NULL,
                    comment TEXT NOT NULL,
                    createdAt TEXT NOT NULL,
                    updatedAt TEXT NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE INDEX IF NOT EXISTS index_employees_transactions_employeeId_type_periodFrom_periodTo
                ON employees_transactions(employeeId, type, periodFrom, periodTo)
                """.trimIndent()
            )

        }

    }

    private val MIGRATION_27_28 = object : Migration(27, 28) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS employee_station_assignments (
                    id TEXT PRIMARY KEY NOT NULL,
                    employeeId INTEGER NOT NULL,
                    stationId INTEGER NOT NULL,
                    validFrom TEXT NOT NULL,
                    validTo TEXT,
                    createdAt TEXT NOT NULL,
                    updatedAt TEXT NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE INDEX IF NOT EXISTS index_employee_station_assignments_employeeId_stationId_validFrom_validTo
                ON employee_station_assignments(employeeId, stationId, validFrom, validTo)
                """.trimIndent()
            )

            db.execSQL("ALTER TABLE employees_transactions RENAME TO employees_transactions_old")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS employees_transactions (
                    id TEXT PRIMARY KEY NOT NULL,
                    employeeId INTEGER NOT NULL,
                    type TEXT NOT NULL,
                    operationDate TEXT NOT NULL,
                    periodFrom TEXT,
                    periodTo TEXT,
                    salesCount INTEGER,
                    amount INTEGER NOT NULL,
                    comment TEXT NOT NULL,
                    createdAt TEXT NOT NULL,
                    updatedAt TEXT NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO employees_transactions (
                    id,
                    employeeId,
                    type,
                    operationDate,
                    periodFrom,
                    periodTo,
                    salesCount,
                    amount,
                    comment,
                    createdAt,
                    updatedAt
                )
                SELECT
                    'legacy-' || id,
                    employeeId,
                    type,
                    operationDate,
                    periodFrom,
                    periodTo,
                    salesCount,
                    amount,
                    comment,
                    createdAt,
                    updatedAt
                FROM employees_transactions_old
                """.trimIndent()
            )
            db.execSQL("DROP TABLE employees_transactions_old")
            db.execSQL(
                """
                CREATE INDEX IF NOT EXISTS index_employees_transactions_employeeId_type_periodFrom_periodTo
                ON employees_transactions(employeeId, type, periodFrom, periodTo)
                """.trimIndent()
            )

        }

    }

    private val MIGRATION_28_29 = object : Migration(28, 29) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                "ALTER TABLE employees ADD COLUMN isSynced INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE employees ADD COLUMN syncError INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE employees ADD COLUMN syncErrorType TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE employee_station_assignments ADD COLUMN isSynced INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE employee_station_assignments ADD COLUMN syncError INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE employee_station_assignments ADD COLUMN syncErrorType TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE employees_transactions ADD COLUMN isSynced INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE employees_transactions ADD COLUMN syncError INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE employees_transactions ADD COLUMN syncErrorType TEXT NOT NULL DEFAULT ''"
            )

        }

    }

    private val MIGRATION_29_30 = object : Migration(29, 30) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                """
                UPDATE employees
                SET isSynced = 0,
                    syncError = 0,
                    syncErrorType = ''
                """.trimIndent()
            )
            db.execSQL(
                """
                UPDATE employee_station_assignments
                SET isSynced = 0,
                    syncError = 0,
                    syncErrorType = ''
                """.trimIndent()
            )
            db.execSQL(
                """
                UPDATE employees_transactions
                SET isSynced = 0,
                    syncError = 0,
                    syncErrorType = ''
                """.trimIndent()
            )

        }

    }

    private val MIGRATION_30_31 = object : Migration(30, 31) {

        override fun migrate(db: SupportSQLiteDatabase) {

            db.execSQL(
                "ALTER TABLE warehouse_stock ADD COLUMN minQuantity INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE warehouse_stock ADD COLUMN maxQuantity INTEGER NOT NULL DEFAULT 0"
            )

        }

    }

    private val MIGRATION_31_32 = object : Migration(31, 32) {

        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE station_settings ADD COLUMN cupsMin INTEGER NOT NULL DEFAULT 3")
            db.execSQL("ALTER TABLE station_settings ADD COLUMN lidsMin INTEGER NOT NULL DEFAULT 3")
            db.execSQL("ALTER TABLE station_settings ADD COLUMN coffeeMin INTEGER NOT NULL DEFAULT 3")
            db.execSQL("ALTER TABLE station_settings ADD COLUMN milkMin INTEGER NOT NULL DEFAULT 3")
            db.execSQL("ALTER TABLE station_settings ADD COLUMN chocolateMin INTEGER NOT NULL DEFAULT 3")
            db.execSQL("ALTER TABLE station_settings ADD COLUMN toppingMin INTEGER NOT NULL DEFAULT 3")
            db.execSQL("ALTER TABLE station_settings ADD COLUMN sugarMin INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE station_settings ADD COLUMN stirrersMin INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE station_settings ADD COLUMN garbageBagsMin INTEGER NOT NULL DEFAULT 1")
            db.execSQL("UPDATE station_settings SET cupsMin = MIN(cupsMin, cupsMax)")
            db.execSQL("UPDATE station_settings SET lidsMin = MIN(lidsMin, lidsMax)")
            db.execSQL("UPDATE station_settings SET coffeeMin = MIN(coffeeMin, coffeeMax)")
            db.execSQL("UPDATE station_settings SET milkMin = MIN(milkMin, milkMax)")
            db.execSQL("UPDATE station_settings SET chocolateMin = MIN(chocolateMin, chocolateMax)")
            db.execSQL("UPDATE station_settings SET toppingMin = MIN(toppingMin, toppingMax)")
            db.execSQL("UPDATE station_settings SET sugarMin = MIN(sugarMin, sugarMax)")
            db.execSQL("UPDATE station_settings SET stirrersMin = MIN(stirrersMin, stirrersMax)")
            db.execSQL("UPDATE station_settings SET garbageBagsMin = MIN(garbageBagsMin, garbageBagsMax)")
        }

    }

    private val MIGRATION_32_33 = object : Migration(32, 33) {

        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE coffee_station ADD COLUMN pendingServiceOnly INTEGER NOT NULL DEFAULT 0"
            )
        }

    }

    private val MIGRATION_33_34 = object : Migration(33, 34) {

        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE coffee_station ADD COLUMN pendingFullStationSync INTEGER NOT NULL DEFAULT 0"
            )
        }

    }

    private val MIGRATION_34_35 = object : Migration(34, 35) {

        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE coffee_station ADD COLUMN pendingSupplyServiceOnly INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE coffee_station ADD COLUMN pendingMixersServiceDate INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE coffee_station ADD COLUMN pendingLiquidWasteContainerServiceDate INTEGER NOT NULL DEFAULT 0"
            )
        }

    }

}
