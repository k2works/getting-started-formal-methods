package bouquet.application

import bouquet.inventory.Lot
import bouquet.inventory.LotId
import bouquet.order.CustomerId
import bouquet.order.Day
import bouquet.order.DeliveryDate
import bouquet.order.DestinationId
import bouquet.order.OrderCommand.PlaceOrder
import bouquet.order.OrderId
import bouquet.product.Composition
import bouquet.product.CompositionLine
import bouquet.product.ItemId
import bouquet.product.ProductId
import bouquet.product.Quantity

internal val product = ProductId(7)
internal val item = ItemId(1)

/** 商品 7 は、単品 1 を 1 本使う花束。 */
internal val item2 = ItemId(2)
internal val product2 = ProductId(8)

internal val catalog = mapOf(
    product to Composition(product, listOf(CompositionLine(item, Quantity(1)))),
    // 商品 8 は、単品 1 と単品 2 を 1 本ずつ使う花束
    product2 to Composition(product2, listOf(CompositionLine(item, Quantity(1)), CompositionLine(item2, Quantity(1)))),
)

/** 在庫 [count] 個のロット（期限は 10 日）。 */
internal fun lot(count: Long, expires: Long = 10) = Lot(LotId(1), item, count, 0, Day(0), Day(expires))

internal fun place(orderId: Long, deliveryDay: Long = 6) = PlaceOrder(
    OrderId(orderId), CustomerId(5), product, Quantity(1), DestinationId(9), DeliveryDate(Day(deliveryDay)),
)

internal fun handlerWithStock(count: Long, expires: Long = 10): Pair<CommandHandler, EventStore> {
    val store = InMemoryEventStore()
    val handler = CommandHandler(store, catalog)
    handler.receiveLot(CommandId(1000), lot(count, expires))
    return handler to store
}

internal fun lot2(count: Long) = Lot(LotId(2), item2, count, 0, Day(0), Day(10))

internal fun place2(orderId: Long, deliveryDay: Long = 6) = place(orderId, deliveryDay).copy(product = product2)
