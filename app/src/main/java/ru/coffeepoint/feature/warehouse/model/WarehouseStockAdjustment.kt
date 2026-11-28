package ru.coffeepoint.feature.warehouse.model

data class WarehouseStockAdjustment(val currentQuantity: Int, val change: Int = 0) {
    val resultQuantity: Int
        get() = (currentQuantity.toLong() + change).also {
            require(it in 0..Int.MAX_VALUE.toLong())
        }.toInt()

    fun canChangeBy(amount: Int): Boolean {
        val nextChange = change.toLong() + amount
        return nextChange in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong() &&
            currentQuantity.toLong() + nextChange in 0..Int.MAX_VALUE.toLong()
    }

    fun changeBy(amount: Int): WarehouseStockAdjustment =
        if (canChangeBy(amount)) copy(change = change + amount) else this
}
