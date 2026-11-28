package ru.coffeepoint.feature.warehouse.model

import org.junit.Assert.*
import org.junit.Test

class WarehouseStockAdjustmentTest {
    @Test fun `starts with zero change not current stock`() {
        val draft = WarehouseStockAdjustment(12)
        assertEquals(0, draft.change)
        assertEquals(12, draft.resultQuantity)
    }

    @Test fun `supports addition and write off`() {
        val draft = WarehouseStockAdjustment(4)
        assertEquals(12, draft.changeBy(8).resultQuantity)
        assertEquals(1, draft.changeBy(-3).resultQuantity)
        assertEquals(-3, draft.changeBy(-3).change)
        assertEquals(0, draft.changeBy(-4).resultQuantity)
    }

    @Test fun `cannot write off more than available`() {
        val draft = WarehouseStockAdjustment(4).changeBy(-4)
        assertFalse(draft.canChangeBy(-1))
        assertEquals(draft, draft.changeBy(-1))
        assertEquals(0, WarehouseStockAdjustment(0).changeBy(-1).resultQuantity)
    }

    @Test fun `does not overflow and allows reducing an addition`() {
        val draft = WarehouseStockAdjustment(Int.MAX_VALUE)
        assertFalse(draft.canChangeBy(1))
        assertEquals(draft, draft.changeBy(1))
        assertEquals(Int.MAX_VALUE - 1, draft.changeBy(-1).resultQuantity)
        assertEquals(4, WarehouseStockAdjustment(4).changeBy(8).changeBy(-8).resultQuantity)
    }

    @Test fun `reading final quantity repeatedly never reapplies change`() {
        val draft = WarehouseStockAdjustment(4).changeBy(8)
        repeat(3) { assertEquals(12, draft.resultQuantity) }
    }
}
