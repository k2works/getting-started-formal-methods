package bouquet.purchase

import arrow.core.Either
import bouquet.order.Day
import bouquet.product.Item
import bouquet.product.ItemId
import bouquet.product.LeadTimeDays
import bouquet.product.PurchaseUnit
import bouquet.product.Quantity
import bouquet.product.ShelfLifeDays
import bouquet.product.SupplierId
import bouquet.purchase.PurchaseCommand.PlaceOrder
import bouquet.purchase.PurchaseCommand.RegisterArrival

/** 発注のテストで使う値と、コマンド列の適用。 */
object PurchaseFixtures {
    fun item(unit: Long, leadTime: Long, shelfLife: Long = 5): Item =
        Item(ItemId(1), ShelfLifeDays(shelfLife), PurchaseUnit(unit), LeadTimeDays(leadTime), SupplierId(7))

    fun place(id: Long, it: Item, quantity: Long, orderedOn: Long, expectedOn: Long): PlaceOrder =
        PlaceOrder(PurchaseOrderId(id), it, Quantity(quantity), Day(orderedOn), Day(expectedOn))

    fun arrive(id: Long, on: Long): RegisterArrival = RegisterArrival(PurchaseOrderId(id), Day(on))

    /** コマンド列を順に decide → evolve で適用する。拒否されたコマンドは無視する。 */
    fun runAll(commands: List<PurchaseCommand>, start: List<PurchaseOrder> = emptyList()): List<PurchaseOrder> {
        var state = start
        for (command in commands) {
            when (val result = PurchaseDecider.decide(state, command)) {
                is Either.Right -> for (e in result.value) state = PurchaseDecider.evolve(state, e)
                is Either.Left -> Unit
            }
        }
        return state
    }
}
