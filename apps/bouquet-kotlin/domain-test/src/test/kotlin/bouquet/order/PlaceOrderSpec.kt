package bouquet.order

import arrow.core.left
import arrow.core.right
import bouquet.order.OrderError.AlreadyPlaced
import bouquet.order.OrderEvent.OrderPlaced
import bouquet.order.OrderFixtures.orderOf
import bouquet.order.OrderFixtures.place
import bouquet.order.OrderFixtures.placed
import bouquet.order.OrderState.Initial
import bouquet.order.OrderState.Placed
import bouquet.order.OrderState.Shipped
import bouquet.product.ProductError
import bouquet.product.Quantity
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class PlaceOrderSpec : FunSpec({
    test("INV-02: 初期状態の PlaceOrder は OrderPlaced を返し、出荷日は届け日の前日になる") {
        val c = place(deliveryDay = 20000)
        OrderDecider.decide(Initial, c) shouldBe listOf<OrderEvent>(OrderPlaced(orderOf(c))).right()
        orderOf(c).shipDate.day.value shouldBe 19999L
    }

    test("BR-01: 受注は商品・届け先を 1 つずつ持つ（コマンドの値がそのまま入る）") {
        val c = place()
        val events = OrderDecider.decide(Initial, c).fold({ error("想定外: $it") }, { it })
        val o = (events.single() as OrderPlaced).order
        o.product shouldBe c.product
        o.destination shouldBe c.destination
        o.quantity shouldBe c.quantity
    }

    test("evolve: 初期状態に OrderPlaced を適用すると受注済になる") {
        val c = place()
        OrderDecider.evolve(Initial, OrderPlaced(orderOf(c))) shouldBe Placed(orderOf(c))
    }

    test("A-11: すでに受け付けた受注に同じ PlaceOrder を送ると AlreadyPlaced") {
        val c = place()
        OrderDecider.decide(placed(c), c) shouldBe AlreadyPlaced(c.orderId).left()
    }

    test("A-11: 出荷済の受注に PlaceOrder を送っても AlreadyPlaced") {
        val c = place()
        OrderDecider.decide(Shipped(orderOf(c)), c) shouldBe AlreadyPlaced(c.orderId).left()
    }

    test("INV-03: 数量 0・負の数は Quantity.from が Left なので PlaceOrder を作れない") {
        Quantity.from(0) shouldBe ProductError.NonPositiveQuantity.left()
        Quantity.from(-1) shouldBe ProductError.NonPositiveQuantity.left()
    }
})
