package bouquet.application

import bouquet.application.StoredEvent.OrderEv
import bouquet.application.StoredEvent.StockEv
import bouquet.inventory.InventoryDecider
import bouquet.inventory.InventoryEvent
import bouquet.inventory.Pick
import bouquet.inventory.Stock
import bouquet.order.OrderDecider
import bouquet.order.OrderId
import bouquet.order.OrderState

/** イベントの列から、現在の状態を復元する。 */
object Projections {
    fun order(events: List<StoredEvent>): OrderState {
        var state: OrderState = OrderState.Initial
        for (e in events) if (e is OrderEv) state = OrderDecider.evolve(state, e.event)
        return state
    }

    fun stock(events: List<StoredEvent>): Stock {
        var stock = Stock(emptyList())
        for (e in events) if (e is StockEv) stock = InventoryDecider.evolve(stock, e.event)
        return stock
    }

    /** 受注の現在の引当：その受注の最後の引当で、まだ解放も消費もされていないもの。 */
    fun activePicks(events: List<StoredEvent>, orderId: OrderId): List<Pick> {
        var current: List<Pick> = emptyList()
        for (e in events) {
            if (e !is StockEv) continue
            when (val ev = e.event) {
                is InventoryEvent.StockAllocated -> if (ev.orderId == orderId) current = ev.picks
                is InventoryEvent.StockReleased -> if (ev.orderId == orderId) current = emptyList()
                is InventoryEvent.StockConsumed -> if (ev.orderId == orderId) current = emptyList()
                is InventoryEvent.LotReceived -> Unit
            }
        }
        return current
    }
}
