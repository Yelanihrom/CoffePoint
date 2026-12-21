package ru.coffeepoint.feature.warehouse.model

data class WarehouseStockAdjustment(
    val currentQuantity: Int,
    val change: Int = 0,
    val input: String = change.toString()
) {
    val isValid: Boolean
        get() = input.toIntOrNull()?.let {
            currentQuantity.toLong() + it in 0..Int.MAX_VALUE.toLong()
        } ?: false

    fun withInput(value: String): WarehouseStockAdjustment =
        copy(change = value.toIntOrNull() ?: 0, input = value)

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
        if (canChangeBy(amount)) copy(change = change + amount, input = (change + amount).toString()) else this
}
