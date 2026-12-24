package bouquet.order

import arrow.core.left
import arrow.core.right
import bouquet.order.OrderCommand.ChangeDeliveryDate
import bouquet.order.OrderCommand.Ship
import bouquet.order.OrderError.AlreadyShipped
import bouquet.order.OrderError.InsufficientStock
import bouquet.order.OrderError.NotPlaced
import bouquet.order.OrderError.OrderIdMismatch
import bouquet.order.OrderEvent.DeliveryDateChanged
import bouquet.order.OrderEvent.OrderPlaced
import bouquet.order.OrderEvent.OrderShipped
import bouquet.order.OrderFixtures.orderOf
import bouquet.order.OrderFixtures.place
import bouquet.order.OrderFixtures.placed
import bouquet.order.OrderFixtures.runCommands
import bouquet.order.OrderState.Initial
import bouquet.order.OrderState.Placed
import bouquet.order.OrderState.Shipped
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** 届け日変更。TLA+ の反例 C-01（出荷後の変更）・C-02（足りない出荷日への変更）に対応する。 */
class ChangeDeliveryDateSpec : FunSpec({
    val c = place(deliveryDay = 20000)
    val id = c.orderId
    val newDate = DeliveryDate(Day(20005))
    val newShip = ShipDate(Day(20004))

    test("INV-11: 足りる場合、受注済の受注の届け日を変更でき、出荷日は新しい届け日の前日になる") {
        OrderDecider.decide(placed(c), ChangeDeliveryDate(id, newDate, stockEnough = true)) shouldBe
            listOf<OrderEvent>(DeliveryDateChanged(id, newDate, newShip)).right()
    }

    test("INV-11: 変更後の出荷日に花材が足りない場合は拒否する（TLA+ C-02）") {
        OrderDecider.decide(placed(c), ChangeDeliveryDate(id, newDate, stockEnough = false)) shouldBe
            InsufficientStock(id, newShip).left()
    }

    test("INV-08: 出荷済の受注は、足りる場合でも届け日を変更できない（TLA+ C-01）") {
        OrderDecider.decide(Shipped(orderOf(c)), ChangeDeliveryDate(id, newDate, stockEnough = true)) shouldBe
            AlreadyShipped(id).left()
    }

    test("INV-08: まだ受け付けていない受注の届け日は変更できない") {
        OrderDecider.decide(Initial, ChangeDeliveryDate(id, newDate, stockEnough = true)) shouldBe NotPlaced(id).left()
    }

    test("別の受注の ChangeDeliveryDate は OrderIdMismatch") {
        val other = OrderId(99)
        OrderDecider.decide(placed(c), ChangeDeliveryDate(other, newDate, stockEnough = true)) shouldBe
            OrderIdMismatch(id, other).left()
    }

    test("evolve: DeliveryDateChanged で届け日と出荷日が変わり、INV-02 は保たれる") {
        val o = (OrderDecider.evolve(placed(c), DeliveryDateChanged(id, newDate, newShip)) as Placed).order
        o.deliveryDate shouldBe newDate
        o.shipDate shouldBe newShip
        o.shipDate.day.value shouldBe o.deliveryDate.day.value - 1
        o.product shouldBe c.product
        o.quantity shouldBe c.quantity
        o.destination shouldBe c.destination
    }

    test("INV-08: 受付 → 出荷 → 届け日変更 の順に送ると、変更は拒否され、届け日は元のまま（TLA+ の反例列）") {
        val (state, events) = runCommands(listOf(c, Ship(id), ChangeDeliveryDate(id, newDate, stockEnough = true)))
        state shouldBe Shipped(orderOf(c))
        events shouldBe listOf(OrderPlaced(orderOf(c)), OrderShipped(id))
    }

    test("INV-09: 届け日を変更した後も、出荷は 1 回だけできる") {
        val (state, events) = runCommands(listOf(c, ChangeDeliveryDate(id, newDate, stockEnough = true), Ship(id), Ship(id)))
        events.count { it is OrderShipped } shouldBe 1
        (state is Shipped) shouldBe true
    }
})
