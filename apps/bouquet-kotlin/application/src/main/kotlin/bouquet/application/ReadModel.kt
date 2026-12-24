package bouquet.application

import bouquet.inventory.Stock
import bouquet.order.OrderId
import bouquet.order.OrderState
import bouquet.product.ItemId

/** 問い合わせ用のビュー（読み取り側）。書き込みの Decider とは別に、イベントから導出する。 */
data class View(val orders: Map<OrderId, OrderState>, val stocks: Map<ItemId, Stock>)

object ReadModel {
    /** ストアから、指定した受注・単品のビューを作る。 */
    fun build(store: EventStore, orderIds: List<OrderId>, items: List<ItemId>): View = View(
        orders = orderIds.associateWith { Projections.order(store.load(StreamId.OfOrder(it)).second) },
        stocks = items.associateWith { Projections.stock(store.load(StreamId.OfStock(it)).second) },
    )
}
