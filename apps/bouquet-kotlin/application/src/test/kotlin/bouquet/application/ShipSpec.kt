package bouquet.application

import arrow.core.left
import arrow.core.right
import bouquet.application.AppError.OrderRejected
import bouquet.application.AppError.ShipDateInPast
import bouquet.application.AppError.StockRejected
import bouquet.inventory.Allocation
import bouquet.order.Day
import bouquet.order.DeliveryDate
import bouquet.order.OrderError
import bouquet.order.OrderId
import bouquet.order.OrderState
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

class ShipSpec : FunSpec({
    val o1 = OrderId(1)
    val today = Day(0)
    fun versionOf(store: EventStore, stream: StreamId) = store.load(stream).first
    fun stockTotal(store: EventStore, i: bouquet.product.ItemId) =
        Allocation.totalOf(Projections.stock(store.load(StreamId.OfStock(i)).second).lots)

    test("出荷：受注が出荷済になり、引当済は消費される（在庫から出ていく）") {
        val (handler, store) = handlerWithStock(2)
        handler.placeOrder(CommandId(1), place(1))
        handler.ship(CommandId(2), o1) shouldBe Unit.right()
        Projections.order(store.load(StreamId.OfOrder(o1)).second).shouldBeInstanceOf<OrderState.Shipped>()
        Projections.activePicks(store.load(StreamId.OfStock(item)).second, o1) shouldBe emptyList()
        stockTotal(store, item) shouldBe 1
    }

    test("INV-09: 出荷済の受注は、もう一度出荷できない（コマンドを変えた再送でも）") {
        val (handler, store) = handlerWithStock(2)
        handler.placeOrder(CommandId(1), place(1))
        handler.ship(CommandId(2), o1)
        handler.ship(CommandId(3), o1) shouldBe OrderRejected(OrderError.AlreadyShipped(o1)).left()
        stockTotal(store, item) shouldBe 1
    }

    test("受付されていない受注は、出荷できない") {
        val (handler, _) = handlerWithStock(1)
        handler.ship(CommandId(1), OrderId(5)) shouldBe OrderRejected(OrderError.NotPlaced(OrderId(5))).left()
    }

    test("INV-08: 出荷済の受注の届け日は、殻を通しても変更できない") {
        val (handler, store) = handlerWithStock(1)
        handler.placeOrder(CommandId(1), place(1))
        handler.ship(CommandId(2), o1)
        handler.changeDeliveryDate(CommandId(3), o1, DeliveryDate(Day(8)), today) shouldBe
            OrderRejected(OrderError.AlreadyShipped(o1)).left()
        versionOf(store, StreamId.OfOrder(o1)) shouldBe 2
    }

    test("複数の単品：片方が足りなければ、どのストリームも変わらない（受付）") {
        val store = InMemoryEventStore()
        val handler = CommandHandler(store, catalog)
        handler.receiveLot(CommandId(1000), lot(1))
        handler.receiveLot(CommandId(1001), lot2(0))
        val before = listOf(StreamId.OfStock(item), StreamId.OfStock(item2), StreamId.OfOrder(o1)).map { versionOf(store, it) }
        handler.placeOrder(CommandId(1), place2(1)).leftOrNull().shouldBeInstanceOf<StockRejected>()
        listOf(StreamId.OfStock(item), StreamId.OfStock(item2), StreamId.OfOrder(o1)).map { versionOf(store, it) } shouldBe before
    }

    test("複数の単品：出荷は、すべての単品の引当を消費する") {
        val store = InMemoryEventStore()
        val handler = CommandHandler(store, catalog)
        handler.receiveLot(CommandId(1000), lot(2))
        handler.receiveLot(CommandId(1001), lot2(2))
        handler.placeOrder(CommandId(1), place2(1)) shouldBe Unit.right()
        handler.ship(CommandId(2), o1) shouldBe Unit.right()
        stockTotal(store, item) shouldBe 1
        stockTotal(store, item2) shouldBe 1
    }

    test("複数の単品：届け日変更で、全単品を解放して引き当て直す。片方が足りなければ、何も変わらない") {
        val store = InMemoryEventStore()
        val handler = CommandHandler(store, catalog)
        handler.receiveLot(CommandId(1000), lot(1))
        handler.receiveLot(CommandId(1001), lot2(1).copy(expiresOn = Day(6)))
        handler.placeOrder(CommandId(1), place2(1, deliveryDay = 6)) shouldBe Unit.right()
        val before = listOf(StreamId.OfStock(item), StreamId.OfStock(item2), StreamId.OfOrder(o1)).map { versionOf(store, it) }
        handler.changeDeliveryDate(CommandId(2), o1, DeliveryDate(Day(9)), today).isLeft() shouldBe true
        listOf(StreamId.OfStock(item), StreamId.OfStock(item2), StreamId.OfOrder(o1)).map { versionOf(store, it) } shouldBe before
        handler.changeDeliveryDate(CommandId(3), o1, DeliveryDate(Day(6)), today) shouldBe Unit.right()
    }

    test("A-30: 変更後の出荷日が現在日より前なら、拒否する。現在日と同じ日は通る") {
        val (handler, store) = handlerWithStock(1)
        handler.placeOrder(CommandId(1), place(1, deliveryDay = 6))
        handler.changeDeliveryDate(CommandId(2), o1, DeliveryDate(Day(4)), Day(4)) shouldBe
            ShipDateInPast(o1, Day(3), Day(4)).left()
        versionOf(store, StreamId.OfOrder(o1)) shouldBe 1
        handler.changeDeliveryDate(CommandId(3), o1, DeliveryDate(Day(5)), Day(4)) shouldBe Unit.right()
    }
})
