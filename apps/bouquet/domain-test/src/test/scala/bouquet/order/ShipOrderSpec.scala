package bouquet.order

import org.scalatest.funsuite.AnyFunSuite
import stainless.collection.List
import stainless.lang.{Left, Right}

import OrderCommand.*
import OrderError.*
import OrderEvent.*
import OrderFixtures.*
import OrderState.*

class ShipOrderSpec extends AnyFunSuite:

  private val c  = place()
  private val id = c.orderId

  test("INV-09: 受注済の受注は出荷できる") {
    assert(OrderDecider.decide(placed(c), Ship(id)) == Right(List[OrderEvent](OrderShipped(id))))
  }

  test("INV-09: まだ受け付けていない受注は出荷できない") {
    assert(OrderDecider.decide(Initial, Ship(id)) == Left(NotPlaced(id)))
  }

  // article:begin ship-twice-test
  test("INV-09: 出荷済の受注は 2 回目の出荷ができない") {
    assert(OrderDecider.decide(Shipped(orderOf(c)), Ship(id)) == Left(AlreadyShipped(id)))
  }
  // article:end ship-twice-test

  test("INV-09: 別の受注の Ship は OrderIdMismatch") {
    val other = OrderId(BigInt(99))
    assert(OrderDecider.decide(placed(c), Ship(other)) == Left(OrderIdMismatch(id, other)))
  }

  test("evolve: 受注済に OrderShipped を適用すると出荷済になる") {
    assert(OrderDecider.evolve(placed(c), OrderShipped(id)) == Shipped(orderOf(c)))
  }

  // article:begin ship-sequence-test
  test("INV-09: 受付 → 出荷 → 出荷 の順に送ると、2 回目の出荷は拒否され OrderShipped は 1 回だけ") {
    val (state, events) = runCommands(Seq(c, Ship(id), Ship(id)))
    assert(state == Shipped(orderOf(c)))
    assert(events == Seq(OrderPlaced(orderOf(c)), OrderShipped(id)))
  }
  // article:end ship-sequence-test
