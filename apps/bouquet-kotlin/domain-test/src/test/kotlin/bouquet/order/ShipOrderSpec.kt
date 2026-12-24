package bouquet.order

import arrow.core.left
import arrow.core.right
import bouquet.order.OrderCommand.Ship
import bouquet.order.OrderError.AlreadyShipped
import bouquet.order.OrderError.NotPlaced
import bouquet.order.OrderError.OrderIdMismatch
import bouquet.order.OrderEvent.OrderPlaced
import bouquet.order.OrderEvent.OrderShipped
import bouquet.order.OrderFixtures.orderOf
import bouquet.order.OrderFixtures.place
import bouquet.order.OrderFixtures.placed
import bouquet.order.OrderFixtures.runCommands
import bouquet.order.OrderState.Initial
import bouquet.order.OrderState.Shipped
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class ShipOrderSpec : FunSpec({
    val c = place()
    val id = c.orderId

    test("INV-09: 受注済の受注は出荷できる") {
        OrderDecider.decide(placed(c), Ship(id)) shouldBe listOf<OrderEvent>(OrderShipped(id)).right()
    }

    test("INV-09: まだ受け付けていない受注は出荷できない") {
        OrderDecider.decide(Initial, Ship(id)) shouldBe NotPlaced(id).left()
    }

    // article:begin ship-twice-test
    test("INV-09: 出荷済の受注は 2 回目の出荷ができない") {
        OrderDecider.decide(Shipped(orderOf(c)), Ship(id)) shouldBe AlreadyShipped(id).left()
    }
    // article:end ship-twice-test

    test("INV-09: 別の受注の Ship は OrderIdMismatch") {
        val other = OrderId(99)
        OrderDecider.decide(placed(c), Ship(other)) shouldBe OrderIdMismatch(id, other).left()
    }

    test("evolve: 受注済に OrderShipped を適用すると出荷済になる") {
        OrderDecider.evolve(placed(c), OrderShipped(id)) shouldBe Shipped(orderOf(c))
    }

    // article:begin ship-sequence-test
    test("INV-09: 受付 → 出荷 → 出荷 の順に送ると、2 回目の出荷は拒否され OrderShipped は 1 回だけ") {
        val (state, events) = runCommands(listOf(c, Ship(id), Ship(id)))
        state shouldBe Shipped(orderOf(c))
        events shouldBe listOf(OrderPlaced(orderOf(c)), OrderShipped(id))
    }
    // article:end ship-sequence-test
})
