package bouquet.inventory

import bouquet.order.Day
import bouquet.order.OrderId
import bouquet.product.Quantity

/** 単品ごとの在庫。ロットの列。 */
data class Stock(val lots: List<Lot>)

sealed interface InventoryCommand {
    /** 入荷済のロットを在庫に加える（入荷の登録そのものは unit-purchase）。 */
    data class ReceiveLot(val lot: Lot) : InventoryCommand

    /** 出荷日に使えるロットから quantity を引き当てる。 */
    data class Allocate(val orderId: OrderId, val shipDate: Day, val quantity: Quantity) : InventoryCommand

    /** 届け日変更：引当済を利用可能へ戻す。picks は、その受注の現在の引当（呼び出し側が履歴から求める）。 */
    data class Release(val orderId: OrderId, val picks: List<Pick>) : InventoryCommand

    /** 出荷：引当済を消費する（在庫から出ていく）。 */
    data class Consume(val orderId: OrderId, val picks: List<Pick>) : InventoryCommand
}

sealed interface InventoryEvent {
    data class LotReceived(val lot: Lot) : InventoryEvent

    data class StockAllocated(val orderId: OrderId, val shipDate: Day, val picks: List<Pick>) : InventoryEvent

    data class StockReleased(val orderId: OrderId, val picks: List<Pick>) : InventoryEvent

    data class StockConsumed(val orderId: OrderId, val picks: List<Pick>) : InventoryEvent
}

sealed interface InventoryError {
    data class DuplicateLot(val lot: LotId) : InventoryError

    /** [short] は不足している数量（要求 − 出荷日に使える利用可能数量）。 */
    data class InsufficientStock(val orderId: OrderId, val shipDate: Day, val short: Long) : InventoryError
}
