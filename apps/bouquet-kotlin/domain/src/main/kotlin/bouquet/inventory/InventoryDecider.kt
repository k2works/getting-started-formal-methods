package bouquet.inventory

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import bouquet.inventory.InventoryCommand.Allocate
import bouquet.inventory.InventoryCommand.Consume
import bouquet.inventory.InventoryCommand.ReceiveLot
import bouquet.inventory.InventoryCommand.Release
import bouquet.inventory.InventoryError.DuplicateLot
import bouquet.inventory.InventoryError.InsufficientStock
import bouquet.inventory.InventoryEvent.LotReceived
import bouquet.inventory.InventoryEvent.StockAllocated
import bouquet.inventory.InventoryEvent.StockConsumed
import bouquet.inventory.InventoryEvent.StockReleased

/**
 * 在庫の Decider。
 * evolve は全域関数：イベントが適用できない場合は、状態を変えるべきでない範囲で何もしない。
 * INV-01・07 は、どんなイベントを渡しても守られる（Lot の require と、総量を保つ書き方）。
 */
object InventoryDecider {
    fun decide(stock: Stock, command: InventoryCommand): Either<InventoryError, List<InventoryEvent>> = when (command) {
        is ReceiveLot ->
            if (Allocation.containsLot(stock.lots, command.lot.id)) DuplicateLot(command.lot.id).left()
            else listOf<InventoryEvent>(LotReceived(command.lot)).right()
        is Allocate -> {
            val usable = Allocation.usableAvailable(stock.lots, command.shipDate)
            if (usable < command.quantity.value) {
                InsufficientStock(command.orderId, command.shipDate, command.quantity.value - usable).left()
            } else {
                val picks = Allocation.allocate(stock.lots, command.shipDate, command.quantity.value).second
                listOf<InventoryEvent>(StockAllocated(command.orderId, command.shipDate, picks)).right()
            }
        }
        is Release -> listOf<InventoryEvent>(StockReleased(command.orderId, command.picks)).right()
        is Consume -> listOf<InventoryEvent>(StockConsumed(command.orderId, command.picks)).right()
    }

    fun evolve(stock: Stock, event: InventoryEvent): Stock = when (event) {
        is LotReceived ->
            if (Allocation.containsLot(stock.lots, event.lot.id)) stock
            else Stock(Allocation.insertByExpiry(event.lot, stock.lots))
        is StockAllocated -> Stock(Allocation.reservePicks(stock.lots, event.picks, event.shipDate))
        is StockReleased -> Stock(Allocation.releasePicks(stock.lots, event.picks))
        is StockConsumed -> Stock(Allocation.consumePicks(stock.lots, event.picks).first)
    }

    /** 履歴の再生。証明とテストのためだけに置く。 */
    fun replay(stock: Stock, events: List<InventoryEvent>): Stock {
        var current = stock
        for (e in events) current = evolve(current, e)
        return current
    }
}
