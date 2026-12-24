package bouquet.application

import bouquet.order.Day
import bouquet.order.DeliveryDate
import bouquet.order.OrderDecider
import bouquet.order.OrderId
import bouquet.order.OrderState
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll

class ReadModelSpec : FunSpec({
    val ids = listOf(OrderId(1), OrderId(2), OrderId(3))

    test("ビューは、ストアのイベントから、受注と在庫を復元する") {
        val (handler, store) = handlerWithStock(2)
        handler.placeOrder(CommandId(1), place(1))
        handler.ship(CommandId(2), OrderId(1))
        val view = ReadModel.build(store, ids, listOf(item))
        view.orders[OrderId(1)].shouldBeShipped()
        view.orders[OrderId(2)] shouldBe OrderState.Initial
        view.stocks[item] shouldBe Projections.stock(store.load(StreamId.OfStock(item)).second)
    }

    // 操作の列：0 = 受付、1 = 出荷、2 = 届け日変更。どれも、拒否されうる
    test("INV-13: どんな操作の列のあとでも、ストアのイベントから復元した受注は、replay した受注と一致する") {
        checkAll(50, Arb.list(Arb.int(0..8), 0..12)) { ops ->
            val (handler, store) = handlerWithStock(3)
            ops.forEachIndexed { n, op ->
                val order = OrderId((op / 3 + 1).toLong())
                when (op % 3) {
                    0 -> handler.placeOrder(CommandId(n + 1L), place(order.value))
                    1 -> handler.ship(CommandId(n + 1L), order)
                    else -> handler.changeDeliveryDate(CommandId(n + 1L), order, DeliveryDate(Day(6L + n)), Day(0))
                }
            }
            val view = ReadModel.build(store, ids, listOf(item))
            for (id in ids) {
                val events = store.load(StreamId.OfOrder(id)).second
                val orderEvents = events.filterIsInstance<StoredEvent.OrderEv>().map { it.event }
                OrderDecider.replay(OrderState.Initial, orderEvents) shouldBe view.orders[id]
            }
        }
    }
})

private fun OrderState?.shouldBeShipped() {
    (this is OrderState.Shipped) shouldBe true
}
