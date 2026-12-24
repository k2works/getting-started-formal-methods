package bouquet.application

import arrow.core.left
import arrow.core.right
import bouquet.application.AppError.ChangeLimitReached
import bouquet.application.AppError.Duplicate
import bouquet.application.AppError.OrderRejected
import bouquet.application.AppError.StockRejected
import bouquet.application.AppError.UnknownProduct
import bouquet.order.DeliveryDate
import bouquet.order.Day
import bouquet.order.OrderId
import bouquet.order.OrderState
import bouquet.product.ProductId
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

class CommandHandlerSpec : FunSpec({
    val o1 = OrderId(1)
    val today = Day(0)
    fun versionOf(store: EventStore, stream: StreamId) = store.load(stream).first

    test("在庫があれば、受注を受け付け、受注と在庫のストリームに、1 回で追記する") {
        val (handler, store) = handlerWithStock(1)
        handler.placeOrder(CommandId(1), place(1)) shouldBe Unit.right()
        versionOf(store, StreamId.OfOrder(o1)) shouldBe 1
        versionOf(store, StreamId.OfStock(item)) shouldBe 2 // 入荷 + 引当
    }

    test("在庫が足りなければ、拒否し、何も追記しない") {
        val (handler, store) = handlerWithStock(1)
        handler.placeOrder(CommandId(1), place(1))
        handler.placeOrder(CommandId(2), place(2)).leftOrNull().shouldBeInstanceOf<StockRejected>()
        versionOf(store, StreamId.OfOrder(OrderId(2))) shouldBe 0
        versionOf(store, StreamId.OfStock(item)) shouldBe 2
    }

    test("構成のない商品は、拒否する") {
        val (handler, _) = handlerWithStock(1)
        val c = place(1).copy(product = ProductId(99))
        handler.placeOrder(CommandId(1), c) shouldBe UnknownProduct(ProductId(99)).left()
    }

    test("INV-14: 同じ commandId の再送は、二重に処理しない") {
        val (handler, store) = handlerWithStock(2)
        handler.placeOrder(CommandId(1), place(1)) shouldBe Unit.right()
        handler.placeOrder(CommandId(1), place(1)) shouldBe Duplicate(CommandId(1)).left()
        versionOf(store, StreamId.OfOrder(o1)) shouldBe 1
    }

    test("届け日変更：足りるなら、旧引当を解放して引き当て直し、届け日が変わる") {
        val (handler, store) = handlerWithStock(1)
        handler.placeOrder(CommandId(1), place(1, deliveryDay = 6))
        handler.changeDeliveryDate(CommandId(2), o1, DeliveryDate(Day(8)), today) shouldBe Unit.right()
        val state = Projections.order(store.load(StreamId.OfOrder(o1)).second)
        (state as OrderState.Placed).order.deliveryDate shouldBe DeliveryDate(Day(8))
        Projections.activePicks(store.load(StreamId.OfStock(item)).second, o1).sumOf { it.quantity.value } shouldBe 1
    }

    test("届け日変更：変更後の出荷日に足りなければ、拒否し、何も追記しない（TLA+ C-02）") {
        val (handler, store) = handlerWithStock(1, expires = 6)
        handler.placeOrder(CommandId(1), place(1, deliveryDay = 6))
        val before = versionOf(store, StreamId.OfStock(item))
        handler.changeDeliveryDate(CommandId(2), o1, DeliveryDate(Day(9)), today).leftOrNull().shouldBeInstanceOf<OrderRejected>()
        versionOf(store, StreamId.OfStock(item)) shouldBe before
        versionOf(store, StreamId.OfOrder(o1)) shouldBe 1
    }

    test("A-35: 届け日の変更は 3 回まで。4 回目は、上限で拒否する（C-05 の対策）") {
        val (handler, _) = handlerWithStock(1)
        handler.placeOrder(CommandId(1), place(1, deliveryDay = 6))
        for (n in 1..3) {
            handler.changeDeliveryDate(CommandId(10L + n), o1, DeliveryDate(Day(6L + n)), today) shouldBe Unit.right()
        }
        handler.changeDeliveryDate(CommandId(20), o1, DeliveryDate(Day(20)), today) shouldBe ChangeLimitReached(o1, 3).left()
    }

    test("受付されていない受注の変更は、Decider の拒否（NotPlaced）をそのまま返す") {
        val (handler, _) = handlerWithStock(1)
        handler.changeDeliveryDate(CommandId(1), OrderId(5), DeliveryDate(Day(8)), today).leftOrNull().shouldBeInstanceOf<OrderRejected>()
    }
})
