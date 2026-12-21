package bouquet.order

import org.scalatest.funsuite.AnyFunSuite
import stainless.collection.List
import stainless.lang.{Left, Right}

import OrderCommand.*
import OrderError.*
import OrderEvent.*
import OrderFixtures.*
import OrderState.*

/** 届け日変更（Bolt 6）。TLA+ の反例 C-01（出荷後の変更）・C-02（足りない出荷日への変更）に対応する。 */
class ChangeDeliveryDateSpec extends AnyFunSuite:

  private val c       = place(deliveryDay = 20000)
  private val id      = c.orderId
  private val newDate = DeliveryDate(Day(BigInt(20005)))
  private val newShip = ShipDate(Day(BigInt(20004)))

  test("INV-11: 足りる場合、受注済の受注の届け日を変更でき、出荷日は新しい届け日の前日になる") {
    assert(
      OrderDecider.decide(placed(c), ChangeDeliveryDate(id, newDate, stockEnough = true)) ==
        Right(List[OrderEvent](DeliveryDateChanged(id, newDate, newShip)))
    )
  }

  test("INV-11: 変更後の出荷日に花材が足りない場合は拒否する（TLA+ C-02）") {
    assert(
      OrderDecider.decide(placed(c), ChangeDeliveryDate(id, newDate, stockEnough = false)) ==
        Left(InsufficientStock(id, newShip))
    )
  }

  test("INV-08: 出荷済の受注は、足りる場合でも届け日を変更できない（TLA+ C-01）") {
    assert(
      OrderDecider.decide(Shipped(orderOf(c)), ChangeDeliveryDate(id, newDate, stockEnough = true)) ==
        Left(AlreadyShipped(id))
    )
  }

  test("INV-08: まだ受け付けていない受注の届け日は変更できない") {
    assert(OrderDecider.decide(Initial, ChangeDeliveryDate(id, newDate, stockEnough = true)) == Left(NotPlaced(id)))
  }

  test("別の受注の ChangeDeliveryDate は OrderIdMismatch") {
    val other = OrderId(BigInt(99))
    assert(
      OrderDecider.decide(placed(c), ChangeDeliveryDate(other, newDate, stockEnough = true)) ==
        Left(OrderIdMismatch(id, other))
    )
  }

  test("evolve: DeliveryDateChanged で届け日と出荷日が変わり、INV-02 は保たれる") {
    val Placed(o) = OrderDecider.evolve(placed(c), DeliveryDateChanged(id, newDate, newShip)): @unchecked
    assert(o.deliveryDate == newDate)
    assert(o.shipDate == newShip)
    assert(o.shipDate.day.value + 1 == o.deliveryDate.day.value)
    assert(o.product == c.product && o.quantity == c.quantity && o.destination == c.destination)
  }

  test("INV-08: 受付 → 出荷 → 届け日変更 の順に送ると、変更は拒否され、届け日は元のまま（TLA+ の反例列）") {
    val (state, events) = runCommands(Seq(c, Ship(id), ChangeDeliveryDate(id, newDate, stockEnough = true)))
    assert(state == Shipped(orderOf(c)))
    assert(events == Seq(OrderPlaced(orderOf(c)), OrderShipped(id)))
  }

  test("INV-09: 届け日を変更した後も、出荷は 1 回だけできる") {
    val (state, events) = runCommands(Seq(c, ChangeDeliveryDate(id, newDate, stockEnough = true), Ship(id), Ship(id)))
    assert(events.count(_.isInstanceOf[OrderShipped]) == 1)
    assert(state.isInstanceOf[Shipped])
  }
