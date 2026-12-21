package ru.coffeepoint.feature.warehouse.presentation

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import ru.coffeepoint.core.data.local.entity.SupplyCatalogEntity
import ru.coffeepoint.core.data.repository.SupplyCatalogRepository
import ru.coffeepoint.core.data.repository.WarehouseStockRepository
import ru.coffeepoint.core.sync.google.GoogleSheetsSyncErrorType
import ru.coffeepoint.core.sync.google.GoogleSheetsSyncMessages
import ru.coffeepoint.feature.warehouse.model.WarehouseStockItem
import ru.coffeepoint.feature.warehouse.model.WarehouseStockAdjustment

class WarehouseStockViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val repository = WarehouseStockRepository(application)
    private val supplyCatalogRepository = SupplyCatalogRepository(application)

    var items by mutableStateOf<List<WarehouseStockItem>>(emptyList())
        private set

    var adjustments by mutableStateOf<Map<String, WarehouseStockAdjustment>>(emptyMap())
        private set

    var supplyCatalogItems by mutableStateOf<List<SupplyCatalogEntity>>(emptyList())
        private set

    var isEditing by mutableStateOf(false)
        private set

    var isSending by mutableStateOf(false)
        private set

    var showSyncError by mutableStateOf(false)
        private set

    var syncErrorMessage by mutableStateOf("")
        private set

    private var hasPendingSave = false

    val canSave: Boolean get() = isEditing && !isSending && !hasPendingSave &&
        adjustments.values.all { it.isValid } && adjustments.values.any { it.change != 0 }

    fun updateInput(itemType: String, value: String) {
        if (!isEditing || isSending) return
        val adjustment = adjustments[itemType] ?: return
        adjustments = adjustments + (itemType to adjustment.withInput(value))
    }

    fun load() {
        viewModelScope.launch {
            loadLocalData()
        }
    }

    fun refreshWarehouseStock() {
        if (isSending || isEditing) return

        viewModelScope.launch {
            isSending = true
            showSyncError = false

            val result = repository.refreshFromGoogleSheetsNow()

            isSending = false
            loadLocalData()

            if (!result.synced) {
                syncErrorMessage = syncErrorMessage(result.errorType)
                showSyncError = true
            }
        }
    }

    fun startEditing() {
        if (isSending || hasPendingSave) return
        adjustments = items.associate { it.itemType to WarehouseStockAdjustment(it.quantity) }
        isEditing = true
    }

    fun cancelEditing() {
        adjustments = emptyMap()
        isEditing = false
    }

    fun increment(itemType: String) {
        updateAdjustment(itemType, 1)
    }

    fun decrement(itemType: String) {
        updateAdjustment(itemType, -1)
    }

    fun save(onSaved: () -> Unit) {
        if (!canSave) return
        val changedItems = items.mapNotNull { item ->
            val adjustment = adjustments[item.itemType] ?: return@mapNotNull null
            if (adjustment.change == 0) null else item.copy(quantity = adjustment.resultQuantity)
        }
        if (changedItems.isEmpty()) return
        hasPendingSave = true
        sendPendingItems(onSaved, changedItems)
    }

    fun retry(onSaved: () -> Unit) {
        if (hasPendingSave) sendPendingItems(onSaved) else refreshWarehouseStock()
    }

    fun dismissSyncError() {
        showSyncError = false
        hasPendingSave = false
    }

    private fun sendPendingItems(onSaved: () -> Unit, itemsToSave: List<WarehouseStockItem>? = null) {
        if (isSending || !hasPendingSave) return

        viewModelScope.launch {
            isSending = true
            showSyncError = false

            val result = if (itemsToSave != null) {
                repository.saveItemsNow(itemsToSave)
            } else {
                repository.syncPendingNow()
            }

            isSending = false
            items = repository.getItems()
            adjustments = emptyMap()
            isEditing = false

            if (result.synced) {
                hasPendingSave = false
                onSaved()
            } else {
                syncErrorMessage = syncErrorMessage(result.errorType)
                showSyncError = true
            }
        }
    }

    private suspend fun loadLocalData() {
        items = repository.getItems()
        supplyCatalogItems = supplyCatalogRepository.getItems()
    }

    private fun syncErrorMessage(errorType: GoogleSheetsSyncErrorType): String {
        return GoogleSheetsSyncMessages.errorMessage(errorType)
    }

    private fun updateAdjustment(itemType: String, amount: Int) {
        if (!isEditing || isSending) return
        val adjustment = adjustments[itemType] ?: return
        adjustments = adjustments + (itemType to adjustment.changeBy(amount))
    }
}
