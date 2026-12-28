package ru.coffeepoint.core.sync.google

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import ru.coffeepoint.core.data.local.entity.*
import ru.coffeepoint.core.data.mapper.toStationEntity
import ru.coffeepoint.core.data.mapper.toInventoryEntity
import ru.coffeepoint.core.data.mapper.toSettingsEntity
import ru.coffeepoint.core.data.mapper.toStationDetail
import ru.coffeepoint.core.network.ApiTestServer
import ru.coffeepoint.core.network.fixture
import ru.coffeepoint.core.network.jsonBody
import ru.coffeepoint.core.sync.google.api.GoogleSheetsSyncApi
import ru.coffeepoint.core.sync.google.dto.GoogleSheetsSyncRequestDto
import ru.coffeepoint.core.sync.google.dto.GoogleSheetsSyncResponseDto
import ru.coffeepoint.feature.station.model.*
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.InetAddress

class GoogleSheetsRemoteDataSourceTest {
    @Test fun `station comment survives room mapping and transport including empty text`(): Unit = runBlocking {
        for (comment in listOf("Ключ у охраны\nПривезти дополнительные крышки", "")) {
            val detail = detail().let { it.copy(station = it.station.copy(comment = comment)) }
            val entity = toStationDetail(detail.toStationEntity(), detail.toInventoryEntity(), detail.toSettingsEntity(), emptyList())
            assertEquals(comment, entity.station.comment)
            http.enqueue()
            assertTrue(remote.syncStationDetail(detail, true, false, false).station.synced)
            assertEquals(comment, http.takeRequest().jsonBody().getAsJsonObject("data")["comment"].asString)
            val json = com.google.gson.JsonParser.parseString(fixture("full-sync.json")).asJsonObject
            json.getAsJsonObject("data").getAsJsonArray("stations")[0].asJsonObject.addProperty("comment", comment)
            http.enqueue(json.toString())
            assertEquals(comment, remote.loadFullSyncBundle().stations.first().station.comment)
            http.takeRequest()
        }
        http.enqueue(fixture("full-sync.json"))
        assertEquals("", remote.loadFullSyncBundle().stations.first().station.comment)
        http.takeRequest()
    }

    @Test fun `weekday overrides survive transport and empty visit days stay disabled`() = runBlocking {
        val overrides = encodeVisitTimeOverrides(mapOf(6 to VisitTimeWindow("10:00", "14:00")))
        val detail = detail().let { it.copy(station = it.station.copy(visitDays = "", visitTimeOverrides = overrides)) }
        http.enqueue()
        assertTrue(remote.syncStationDetail(detail, true, false, false).station.synced)
        val data = http.takeRequest().jsonBody().getAsJsonObject("data")
        assertEquals(overrides, data["visitTimeOverrides"].asString)
        assertEquals("", data["visitDays"].asString)
        val json = com.google.gson.JsonParser.parseString(fixture("full-sync.json")).asJsonObject
        val station = json.getAsJsonObject("data").getAsJsonArray("stations")[0].asJsonObject
        station.addProperty("visitDays", "")
        station.addProperty("visitTimeOverrides", overrides)
        http.enqueue(json.toString())
        val imported = remote.loadFullSyncBundle().stations.first().station
        http.takeRequest()
        assertEquals(overrides, imported.visitTimeOverrides)
        assertEquals("", imported.visitDays)
    }

    @Test fun `maintenance rules use selective read and one narrow batch`() = runBlocking {
        http.enqueue(fixture("full-sync.json"))
        val rows = remote.loadMaintenanceSettings()
        assertEquals(6, rows.size)
        assertEquals("maintenance_settings", http.takeRequest().requestUrl!!.queryParameter("entities"))
        http.enqueue("{\"success\":true}")
        assertTrue(remote.syncMaintenanceSettings(rows.take(2)).synced)
        val body = http.takeRequest().jsonBody()
        assertEquals("upsert_batch", body["action"].asString)
        assertEquals("maintenance_settings", body["entity"].asString)
        val items = body.getAsJsonObject("data").getAsJsonArray("items")
        assertEquals(2, items.size())
        assertEquals(setOf("nodeType", "intervalDays", "salesLimit", "updatedAt"), items[0].asJsonObject.keySet())
    }

    @Test fun `maintenance batch preserves network and conflict result types`() = runBlocking {
        http.enqueue(fixture("full-sync.json"))
        val rows = remote.loadMaintenanceSettings()
        http.takeRequest()
        http.enqueue("{\"success\":false,\"error\":{\"status\":409,\"message\":\"Conflict\"}}")
        assertEquals(GoogleSheetsSyncErrorType.CONFLICT, remote.syncMaintenanceSettings(rows).errorType)
        http.takeRequest()
        val offline = dataSource(OkHttpClient.Builder().dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> = throw UnknownHostException("offline")
        }).build())
        assertEquals(GoogleSheetsSyncErrorType.CONNECTION, offline.syncMaintenanceSettings(rows).errorType)
    }

    @Test fun `maintenance read keeps blank distinct from zero and rejects invalid rows`(): Unit = runBlocking {
        fun response(rows: String): String {
            val json = com.google.gson.JsonParser.parseString(fixture("full-sync.json")).asJsonObject
            val parsed = com.google.gson.JsonParser.parseString(rows).asJsonArray
            json.getAsJsonObject("data").getAsJsonArray("stationMaintenance")
                .filter { it.asJsonObject["nodeType"].asString != "MIXERS" }.forEach { parsed.add(it) }
            json.getAsJsonObject("data").add("stationMaintenance", parsed)
            return json.toString()
        }
        for ((raw, expected) in listOf("\"\"" to null, "null" to null, "0" to 0L, "123" to 123L)) {
            http.enqueue(response("""[{"stationId":7,"nodeType":"MIXERS","salesAfterService":$raw}]"""))
            assertEquals(expected, remote.loadFullSyncBundle().stationMaintenance.first().salesAfterService)
            http.takeRequest()
        }
        for (row in listOf(
            """{"stationId":7,"nodeType":"MIXERS","salesAfterService":-1}""",
            """{"stationId":7,"nodeType":"MIXERS","salesAfterService":1.5}""",
            """{"stationId":7,"nodeType":"UNKNOWN"}""",
            """{"stationId":0,"nodeType":"MIXERS"}""")) {
            http.enqueue(response("[$row]"))
            try { remote.loadFullSyncBundle(); fail("Invalid maintenance accepted") }
            catch (_: IllegalArgumentException) { }
            catch (_: IllegalStateException) { }
            http.takeRequest()
        }
        val row = """{"stationId":7,"nodeType":"MIXERS"}"""
        http.enqueue(response("[$row,$row]"))
        try { remote.loadFullSyncBundle(); fail("Duplicate maintenance accepted") }
        catch (_: IllegalArgumentException) { }
        http.takeRequest()
    }

    @Test fun `notification settings use a selective read and a narrow partial upsert`() = runBlocking {
        val rows = ru.coffeepoint.core.auth.UserRole.entries.map { role -> buildMap<String, Any?> {
            put("role", role.name)
            put("updatedAt", "2026-11-14T08:15:30.399Z")
            ru.coffeepoint.core.notification.NotificationOption.entries.forEach {
                put(it.sheetField, it.defaultEnabled(role))
            }
        } }
        http.enqueue(com.google.gson.Gson().toJson(mapOf("success" to true,
            "data" to mapOf("notificationSettings" to rows))))
        val settings = remote.loadNotificationSettings()
        assertEquals(3, settings.size)
        assertEquals("notification_settings", http.takeRequest().requestUrl!!.queryParameter("entities"))
        val row = settings.single { it.role == ru.coffeepoint.core.auth.UserRole.SUPPLY_OPERATOR }
            .copy(values = mapOf(ru.coffeepoint.core.notification.NotificationOption.WAREHOUSE to true))
        http.enqueue("{\"success\":true}")
        assertTrue(remote.syncNotificationSettings(row).synced)
        val request = http.takeRequest().jsonBody()
        assertEquals("notification_settings", request["entity"].asString)
        val data = request.getAsJsonObject("data")
        assertEquals(setOf("role", "warehouseEnabled", "updatedAt"), data.keySet())
        assertTrue(data["warehouseEnabled"].asBoolean)
    }
    private lateinit var http: ApiTestServer
    private lateinit var remote: GoogleSheetsRemoteDataSource

    @Before fun setUp() {
        http = ApiTestServer()
        remote = dataSource()
    }

    @After fun tearDown() = http.close()

    private fun dataSource(client: OkHttpClient = http.client, token: String = "test-token") =
        GoogleSheetsRemoteDataSource(
            api = http.api<GoogleSheetsSyncApi>(client),
            webAppUrl = http.server.url("/exec").newBuilder().host("localhost").build().toString(),
            syncToken = token,
            reportFailure = { _, _ -> }
        )

    private val visit get() = StationServiceVisitEntity("visit-1", 2, 7,
        "2026-11-10T21:30:00Z", updatedAt = "2026-11-10T21:30:00Z")

    @Test fun `visit sends identity not money and preserves server receipt instants`() = runBlocking {
        http.enqueue(fixture("supply-visit.json"))
        val result = remote.completeSupplyVisit(visit)
        assertTrue(result.result.synced)
        assertEquals(visit.completedAt, result.receipt!!.visit.completedAt)
        assertEquals(visit.completedAt, result.receipt!!.earning.operationDate)
        assertEquals("SUPPLY_SERVICE", result.receipt!!.earning.sourceType)
        assertEquals("visit-1", result.receipt!!.earning.sourceId)
        val request = http.takeRequest().jsonBody()
        assertEquals("complete_supply_visit", request["action"].asString)
        val data = request.getAsJsonObject("data")
        assertEquals(setOf("id", "employeeId", "stationId", "completedAt"), data.keySet())
        assertEquals(visit.completedAt, data["completedAt"].asString)
    }

    @Test fun `invalid missing or conflicting visit receipts remain unsynced`() = runBlocking {
        for (body in listOf("{\"success\":true}", fixture("supply-visit.json").replace("visit-1", "other-visit"),
            "{\"success\":false,\"error\":{\"status\":409,\"message\":\"Conflict\"}}")) {
            http.enqueue(body)
            val result = remote.completeSupplyVisit(visit)
            assertFalse(result.result.synced)
            assertNull(result.receipt)
        }
    }

    @Test fun `visit upload carries the persisted local earning UUID`() = runBlocking {
        val id = "b7d18d52-0c8c-44cb-a13a-94ae52d009c0"
        http.enqueue(fixture("supply-visit.json"))
        assertTrue(remote.completeSupplyVisit(visit, id).result.synced)
        assertEquals(id, http.takeRequest().jsonBody().getAsJsonObject("data")["earningId"].asString)
    }

    @Test fun `old nanosecond visit timestamps are sent with millisecond precision`() = runBlocking {
        val original = visit.copy(completedAt = "2026-11-10T21:30:00.123456789Z")
        http.enqueue(fixture("supply-visit.json").replace("21:30:00.000Z", "21:30:00.123Z"))
        assertTrue(remote.completeSupplyVisit(original).result.synced)
        assertEquals("2026-11-10T21:30:00.123Z",
            http.takeRequest().jsonBody().getAsJsonObject("data")["completedAt"].asString)
    }

    @Test fun `warehouse batch acknowledgement remains compatible with visit response data`() = runBlocking {
        http.enqueue("{\"success\":true,\"data\":{\"updatedCount\":1}}")
        assertTrue(remote.syncWarehouseStock(listOf(WarehouseStockEntity("milk", 2, updatedAt = LOCAL_TIMESTAMP))).synced)
    }

    @Test fun `operator service start excludes warehouse and settings`() = runBlocking {
        http.enqueue(fixture("full-sync.json"))
        val snapshot = remote.loadServiceStart(7, includeWarehouse = false)
        val request = http.takeRequest().requestUrl!!
        assertEquals("full_sync", request.queryParameter("action"))
        assertEquals("7", request.queryParameter("stationId"))
        assertEquals("coffee_station,station_inventory,station_maintenance", request.queryParameter("entities"))
        assertEquals(7, snapshot.station.id)
        assertEquals(6, snapshot.inventory.cups)
        assertTrue(snapshot.warehouse.isEmpty())
    }

    @Test fun `supplier service start includes warehouse but not settings`() = runBlocking {
        http.enqueue(fixture("full-sync.json"))
        val snapshot = remote.loadServiceStart(7, includeWarehouse = true)
        val request = http.takeRequest().requestUrl!!
        assertEquals("coffee_station,station_inventory,station_maintenance,warehouse_stock", request.queryParameter("entities"))
        assertEquals("7", request.queryParameter("stationId"))
        assertEquals(36, snapshot.warehouse.single().quantity)
    }

    @Test fun `service start rejects missing station or inventory`() = runBlocking {
        for (response in listOf(
            """{"success":true,"data":{"stations":[],"inventories":[]}}""",
            """{"success":false,"error":{"status":500,"message":"Unavailable"}}""",
            com.google.gson.JsonParser.parseString(fixture("full-sync.json")).asJsonObject.apply {
                getAsJsonObject("data").getAsJsonArray("inventories")[0].asJsonObject.remove("cups")
            }.toString()
        )) {
            http.enqueue(response)
            try { remote.loadServiceStart(7, false); fail("Incomplete data accepted") }
            catch (_: IllegalStateException) { }
            catch (_: NoSuchElementException) { }
        }
    }

    @Test fun `full import requests all entities and maps the server contract`() = runBlocking {
        http.enqueue(fixture("full-sync.json"))
        val bundle = remote.loadFullSyncBundle()
        val request = http.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/exec", request.requestUrl!!.encodedPath)
        assertEquals("full_sync", request.requestUrl!!.queryParameter("action"))
        assertEquals("test-token", request.requestUrl!!.queryParameter("token"))
        assertNull(request.requestUrl!!.queryParameter("entities"))
        assertEquals(54, bundle.stations.single().station.salesAfterService)
        assertEquals(258576L, bundle.stations.single().station.terminalId)
        assertEquals(6, bundle.stations.single().inventory.cups)
        assertEquals(3, bundle.stations.single().settings.cupsMin)
        assertEquals(12, bundle.stations.single().settings.cupsMax)
        assertEquals("1747490839", bundle.supplyCatalog.single().article)
        assertEquals(24, bundle.warehouseStock.single().minQuantity)
        assertEquals(48, bundle.warehouseStock.single().maxQuantity)
        assertEquals("2026-09-13", bundle.employees.single().workStartDate)
        assertNull(bundle.employeeStationAssignments.single().validTo)
        assertEquals("auto-earning-1-2026-10-18", bundle.employeeTransactions.single().id)
        assertEquals(180, bundle.employeeTransactions.single().amount)
    }

    @Test fun `dashboard import selects stations inventory settings and warehouse`() = runBlocking {
        http.enqueue(fixture("full-sync.json"))
        remote.loadFullSyncBundle(includeSupplyCatalog = false, includeEmployeeData = false)
        assertEquals("coffee_station,station_inventory,station_maintenance,station_settings,warehouse_stock",
            http.takeRequest().requestUrl!!.queryParameter("entities"))
    }

    @Test fun `warehouse refresh requests only warehouse rows`() = runBlocking {
        http.enqueue(fixture("full-sync.json"))
        remote.loadFullSyncBundle(includeStations = false, includeSettings = false,
            includeSupplyCatalog = false, includeEmployeeData = false)
        assertEquals("warehouse_stock", http.takeRequest().requestUrl!!.queryParameter("entities"))
    }

    @Test fun `earnings refresh requests employee entities and visits in both environments`() = runBlocking {
        http.enqueue(fixture("full-sync.json"))
        remote.loadFullSyncBundle(includeStations = false, includeSettings = false,
            includeSupplyCatalog = false, includeWarehouseStock = false)
        assertEquals("employees,employee_station_assignments,employees_transactions,station_service_visits",
            http.takeRequest().requestUrl!!.queryParameter("entities"))
    }

    @Test fun `employee refresh imports linked visits in production as well as test`() = runBlocking {
        val receipt = com.google.gson.JsonParser.parseString(fixture("supply-visit.json"))
            .asJsonObject.getAsJsonObject("data")
        val response = com.google.gson.JsonParser.parseString(fixture("full-sync.json")).asJsonObject
        response.getAsJsonObject("data").add("stationServiceVisits",
            com.google.gson.JsonArray().apply { add(receipt.getAsJsonObject("visit")) })
        http.enqueue(response.toString())
        val bundle = remote.loadFullSyncBundle(includeStations = false, includeSettings = false,
            includeSupplyCatalog = false, includeWarehouseStock = false)
        assertEquals(visit.id, bundle.stationServiceVisits.single().id)
        assertEquals(visit.employeeId, bundle.stationServiceVisits.single().employeeId)
    }

    @Test fun `catalog refresh requests only catalog and preserves numeric articles`() = runBlocking {
        http.enqueue(fixture("full-sync.json"))
        val items = remote.loadSupplyCatalog()
        assertEquals("supply_catalog", http.takeRequest().requestUrl!!.queryParameter("entities"))
        assertEquals("1747490839", items.single().article)
    }

    @Test fun `operator completion sends service fields without the full station row`() = runBlocking {
        http.enqueue()
        assertTrue(remote.syncOperatorServiceFields(detail().station).synced)
        val request = http.takeRequest()
        assertEquals("POST", request.method)
        assertTrue(request.getHeader("Content-Type")!!.startsWith("application/json"))
        val body = request.jsonBody()
        assertEquals("complete_service", body["action"].asString)
        assertEquals("coffee_station", body["entity"].asString)
        assertEquals("test-token", body["token"].asString)
        val data = body.getAsJsonObject("data")
        assertEquals(setOf("id", "lastServiceDate", "salesAfterService", "salesUpdatedAt"), data.keySet())
        assertEquals(0, data["salesAfterService"].asInt)
        assertEquals(SERVICE_DATE, data["salesUpdatedAt"].asString)
        assertEquals(SERVICE_DATE, data["lastServiceDate"].asString)
    }

    @Test fun `supplier completion sends only checked maintenance nodes`() = runBlocking {
        http.enqueue()
        val result = remote.syncMaintenance(listOf(StationMaintenanceEntity(7,"MIXERS",
            "2026-10-19T10:00:00Z",0L,"2026-10-19T10:00:00Z","2026-10-19T10:00:00Z",pendingResetSales=true)))
        assertTrue(result.synced)
        val body = http.takeRequest().jsonBody()
        assertEquals("complete_service", body["action"].asString)
        assertEquals(setOf("id", "maintenance"), body.getAsJsonObject("data").keySet())
        val node = body.getAsJsonObject("data").getAsJsonArray("maintenance").single().asJsonObject
        assertEquals("2026-10-19T10:00:00Z", node["lastServiceDate"].asString)
        assertTrue(node["resetSales"].asBoolean)
    }

    @Test fun `supplier can send both maintenance nodes without operator fields`() = runBlocking {
        http.enqueue()
        remote.syncMaintenance(listOf("MIXERS","BREW_UNIT").map { StationMaintenanceEntity(7,it,
            "19.10.2026",updatedAt="2026-10-19T10:00:00Z") })
        assertEquals(setOf("id", "maintenance"),
            http.takeRequest().jsonBody().getAsJsonObject("data").keySet())
    }

    @Test fun `supplier without checked nodes makes no request`() = runBlocking {
        val result = remote.syncMaintenance(emptyList())
        assertFalse(result.synced)
        assertEquals(GoogleSheetsSyncErrorType.NONE, result.errorType)
        assertEquals(0, http.server.requestCount)
    }

    @Test fun `inventory upload is isolated and keeps the local update timestamp`() = runBlocking {
        http.enqueue()
        val result = remote.syncStationDetail(detail(), false, true, false)
        assertTrue(result.inventory.synced)
        assertFalse(result.station.synced)
        assertFalse(result.settings.synced)
        val body = http.takeRequest().jsonBody()
        assertEquals("upsert", body["action"].asString)
        assertEquals("station_inventory", body["entity"].asString)
        assertEquals(LOCAL_TIMESTAMP, body.getAsJsonObject("data")["updatedAt"].asString)
        assertEquals(1, http.server.requestCount)
    }

    @Test fun `settings upload includes all minimum maximum pairs and no other entities`() = runBlocking {
        http.enqueue()
        val result = remote.syncStationDetail(detail(), false, false, true)
        assertTrue(result.settings.synced)
        val body = http.takeRequest().jsonBody()
        assertEquals("station_settings", body["entity"].asString)
        val data = body.getAsJsonObject("data")
        for (item in ITEMS) {
            assertTrue("Missing ${item}Min", data.has("${item}Min"))
            assertTrue("Missing ${item}Max", data.has("${item}Max"))
        }
        assertEquals(LOCAL_TIMESTAMP, data["updatedAt"].asString)
        assertEquals(1, http.server.requestCount)
    }

    @Test fun `station settings save does not upload server sales counters`() = runBlocking {
        http.enqueue()
        remote.syncStationDetail(detail(), true, false, false)
        val body = http.takeRequest().jsonBody()
        assertEquals("coffee_station", body["entity"].asString)
        assertFalse(body.getAsJsonObject("data").has("salesAfterService"))
        assertFalse(body.getAsJsonObject("data").has("salesUpdatedAt"))
    }

    @Test fun `nine warehouse rows are sent in a single batch including limits`() = runBlocking {
        http.enqueue()
        assertTrue(remote.syncWarehouseStock(ITEMS.map { warehouse(it) }).synced)
        val body = http.takeRequest().jsonBody()
        assertEquals("upsert_batch", body["action"].asString)
        assertEquals("warehouse_stock", body["entity"].asString)
        val items = body.getAsJsonObject("data").getAsJsonArray("items")
        assertEquals(9, items.size())
        for (item in items) {
            val row = item.asJsonObject
            assertEquals(LOCAL_TIMESTAMP, row["updatedAt"].asString)
            assertEquals(2, row["minQuantity"].asInt)
            assertEquals(12, row["maxQuantity"].asInt)
            assertEquals(setOf("itemType", "quantity", "minQuantity", "maxQuantity", "updatedAt"), row.keySet())
        }
        assertEquals(1, http.server.requestCount)
    }

    @Test fun `empty warehouse batch makes no request`() = runBlocking {
        remote.syncWarehouseStock(emptyList())
        assertEquals(0, http.server.requestCount)
    }

    @Test fun `employee and assignment use separate entities and preserve identifiers`() = runBlocking {
        http.enqueue()
        http.enqueue()
        val employee = EmployeeEntity(1, "Test Operator", "OPERATOR", "2026-09-13", true,
            LOCAL_TIMESTAMP, LOCAL_TIMESTAMP)
        val assignment = EmployeeStationAssignmentEntity("assignment-1", 1, 7, "2026-09-13", null,
            LOCAL_TIMESTAMP, LOCAL_TIMESTAMP)
        assertTrue(remote.syncEmployeesAndAssignments(listOf(employee), listOf(assignment)).synced)
        val first = http.takeRequest().jsonBody()
        val second = http.takeRequest().jsonBody()
        assertEquals("employees", first["entity"].asString)
        assertEquals("employee_station_assignments", second["entity"].asString)
        assertEquals("assignment-1", second.getAsJsonObject("data")["id"].asString)
        assertFalse(first.getAsJsonObject("data").has("isSynced"))
    }

    @Test fun `payment upload preserves UUID amount and local timestamp`() = runBlocking {
        http.enqueue()
        val transaction = EmployeeTransactionEntity("payment-uuid", 1, "PAYMENT", LOCAL_TIMESTAMP,
            null, null, null, 15000, "", LOCAL_TIMESTAMP, LOCAL_TIMESTAMP)
        assertTrue(remote.syncEmployeeTransactions(listOf(transaction)).synced)
        val body = http.takeRequest().jsonBody()
        assertEquals("employees_transactions", body["entity"].asString)
        val data = body.getAsJsonObject("data")
        assertEquals("payment-uuid", data["id"].asString)
        assertEquals(15000, data["amount"].asInt)
        assertEquals(LOCAL_TIMESTAMP, data["updatedAt"].asString)
        assertFalse(data.has("isSynced"))
        assertFalse(data.has("syncError"))
    }

    @Test fun `local supplier transactions cannot reach the server`() = runBlocking {
        val transaction = EmployeeTransactionEntity("local-earning", 2, "EARNING", LOCAL_TIMESTAMP,
            null, null, null, 2000, "", LOCAL_TIMESTAMP, LOCAL_TIMESTAMP, isLocalOnly = true)
        val result = remote.syncEmployeeTransactions(listOf(transaction))
        assertFalse(result.synced)
        assertEquals(0, http.server.requestCount)
    }

    @Test fun `catalog upsert preserves optional strings and caller timestamp`() = runBlocking {
        http.enqueue()
        val option = SupplyCatalogEntity(10, "cups", "Paper cups", "Supplier", "55011", "", 200)
        assertTrue(remote.upsertSupplyCatalogOption(option, LOCAL_TIMESTAMP).synced)
        val body = http.takeRequest().jsonBody()
        assertEquals("upsert", body["action"].asString)
        assertEquals("supply_catalog", body["entity"].asString)
        assertEquals("55011", body.getAsJsonObject("data")["article"].asString)
        assertEquals("", body.getAsJsonObject("data")["url"].asString)
        assertEquals(LOCAL_TIMESTAMP, body.getAsJsonObject("data")["updatedAt"].asString)
    }

    @Test fun `catalog delete sends action delete and only the option id`() = runBlocking {
        http.enqueue()
        assertTrue(remote.deleteSupplyCatalogOption(10).synced)
        val body = http.takeRequest().jsonBody()
        assertEquals("delete", body["action"].asString)
        assertEquals("supply_catalog", body["entity"].asString)
        assertEquals(setOf("id"), body.getAsJsonObject("data").keySet())
    }

    @Test fun `HTTP 200 with embedded 409 is a conflict not a connection error`() = runBlocking {
        http.enqueue("""{"success":false,"error":{"status":409,"message":"Remote is newer"}}""")
        assertEquals(GoogleSheetsSyncErrorType.CONFLICT,
            remote.syncWarehouseStock(listOf(warehouse())).errorType)
    }

    @Test fun `missing server token is not reported as an internet failure`() = runBlocking {
        http.enqueue("""{"success":false,"error":{"status":500,"message":"SYNC_TOKEN is not configured"}}""")
        val result = remote.syncWarehouseStock(listOf(warehouse()))
        assertFalse(result.synced)
        assertEquals(GoogleSheetsSyncErrorType.UNKNOWN, result.errorType)
    }

    @Test fun `HTTP authorization failure cannot be treated as a successful write`() = runBlocking {
        http.enqueue("""{"error":"Unauthorized"}""", 401)
        val result = remote.syncWarehouseStock(listOf(warehouse()))
        assertFalse(result.synced)
        assertEquals(GoogleSheetsSyncErrorType.UNKNOWN, result.errorType)
    }

    @Test fun `HTML response is rejected instead of marking rows synced`() = runBlocking {
        http.enqueue("<html>Sign in</html>")
        assertFalse(remote.syncWarehouseStock(listOf(warehouse())).synced)
    }

    @Test fun `DNS resolution failure is classified as connection error`() = runBlocking {
        val client = http.client.newBuilder().dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> = throw UnknownHostException("test DNS")
        }).build()
        assertEquals(GoogleSheetsSyncErrorType.CONNECTION,
            dataSource(client).syncWarehouseStock(listOf(warehouse())).errorType)
    }

    @Test fun `socket timeout is classified as connection error`() = runBlocking {
        val client = http.client.newBuilder().addInterceptor { throw SocketTimeoutException("test timeout") }.build()
        assertEquals(GoogleSheetsSyncErrorType.CONNECTION,
            dataSource(client).syncWarehouseStock(listOf(warehouse())).errorType)
    }

    @Test fun `coroutine cancellation propagates to the caller`() {
        val api = object : GoogleSheetsSyncApi by http.api<GoogleSheetsSyncApi>() {
            override suspend fun upsert(url: String, request: GoogleSheetsSyncRequestDto): GoogleSheetsSyncResponseDto {
                throw CancellationException("cancelled")
            }
        }
        val cancelledRemote = GoogleSheetsRemoteDataSource(api, http.server.url("/exec").toString(),
            "test-token", reportFailure = { _, _ -> })
        assertThrows(CancellationException::class.java) {
            runBlocking { cancelledRemote.syncWarehouseStock(listOf(warehouse())) }
        }
    }

    @Test fun `missing local timestamp blocks upload before any request`() = runBlocking {
        val result = remote.syncWarehouseStock(listOf(warehouse().copy(updatedAt = "")))
        assertFalse(result.synced)
        assertEquals(0, http.server.requestCount)
    }

    @Test fun `header mismatch during import reaches caller with server reason`() {
        http.enqueue("""{"success":false,"error":{"status":500,"message":"Sheet headers mismatch: warehouse_stock"}}""")
        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { remote.loadFullSyncBundle() }
        }
        assertEquals("Sheet headers mismatch: warehouse_stock", error.message)
    }

    @Test fun `empty token blocks upload without accessing the network`() = runBlocking {
        val result = dataSource(token = "").syncWarehouseStock(listOf(warehouse()))
        assertEquals(GoogleSheetsSyncErrorType.CONNECTION, result.errorType)
        assertEquals(0, http.server.requestCount)
    }

    private fun warehouse(itemType: String = "coffee") = WarehouseStockEntity(
        itemType, quantity = 6, minQuantity = 2, maxQuantity = 12, updatedAt = LOCAL_TIMESTAMP)

    private fun detail() = StationDetail(
        CoffeeStation(7, "Test Station", lastServiceDate = SERVICE_DATE, salesAfterService = 0,
            mixersServiceDate = "2026-10-19", liquidWasteContainerServiceDate = "2026-10-19",
            updatedAt = LOCAL_TIMESTAMP),
        StationInventory(6, 4, 3, 2, 1, 0, 1, 2, updatedAt = LOCAL_TIMESTAMP),
        StationSettings(cupsMax = 12, lidsMax = 6, coffeeMax = 6, milkMax = 10,
            chocolateMax = 10, toppingMax = 10, updatedAt = LOCAL_TIMESTAMP)
    )

    companion object {
        private const val LOCAL_TIMESTAMP = "2026-10-18T10:07:00"
        private const val SERVICE_DATE = "19.10.2026 10:07"
        private val ITEMS = listOf("cups", "lids", "coffee", "milk", "chocolate", "topping", "sugar", "stirrers", "garbageBags")
    }
}
