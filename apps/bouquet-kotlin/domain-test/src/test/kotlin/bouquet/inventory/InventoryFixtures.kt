package bouquet.inventory

import arrow.core.Either
import bouquet.inventory.InventoryCommand.Allocate
import bouquet.inventory.InventoryEvent.LotReceived
import bouquet.order.Day
import bouquet.order.OrderId
import bouquet.product.ItemId
import bouquet.product.Quantity

/** 在庫のテストで使う値と、コマンド列の適用。 */
object InventoryFixtures {
    val item = ItemId(1)

    fun lot(id: Long, available: Long, expiresOn: Long, arrivedOn: Long = 0, reserved: Long = 0): Lot =
        Lot(LotId(id), item, available, reserved, Day(arrivedOn), Day(expiresOn))

    fun stock(vararg lots: Lot): Stock = lots.fold(Stock(emptyList())) { s, l -> InventoryDecider.evolve(s, LotReceived(l)) }

    fun allocate(order: Long, shipDate: Long, quantity: Long): Allocate =
        Allocate(OrderId(order), Day(shipDate), Quantity(quantity))

    /** コマンド列を順に decide → evolve で適用し、状態と、これまでに出たイベントを返す。拒否されたコマンドは無視する。 */
    fun runCommands(commands: List<InventoryCommand>, start: Stock = Stock(emptyList())): Pair<Stock, List<InventoryEvent>> {
        var state = start
        val events = ArrayList<InventoryEvent>()
        for (c in commands) {
            when (val r = InventoryDecider.decide(state, c)) {
                is Either.Right -> for (e in r.value) {
                    state = InventoryDecider.evolve(state, e)
                    events.add(e)
                }
                is Either.Left -> Unit
            }
        }
        return state to events
    }

    fun total(s: Stock): Long = Allocation.totalOf(s.lots)
}
