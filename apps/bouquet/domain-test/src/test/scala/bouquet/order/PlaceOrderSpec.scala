package bouquet.order

import bouquet.product.{ProductError, Quantity}
import org.scalatest.funsuite.AnyFunSuite
import stainless.collection.{Cons, List}
import stainless.lang.{Left, Right}

import OrderCommand.*
import OrderError.*
import OrderEvent.*
import OrderFixtures.*
import OrderState.*

class PlaceOrderSpec extends AnyFunSuite:

  test("INV-02: 初期状態の PlaceOrder は OrderPlaced を返し、出荷日は届け日の前日になる") {
    val c = place(deliveryDay = 20000)
    assert(OrderDecider.decide(Initial, c) == Right(List[OrderEvent](OrderPlaced(orderOf(c)))))
    assert(orderOf(c).shipDate.day.value == BigInt(19999))
  }

  test("BR-01: 受注は商品・届け先を 1 つずつ持つ（コマンドの値がそのまま入る）") {
    val c = place()
    OrderDecider.decide(Initial, c) match
      case Right(Cons(OrderPlaced(o), _)) =>
        assert(o.product == c.product && o.destination == c.destination && o.quantity == c.quantity)
      case other                          => fail(s"想定外: $other")
  }

  test("evolve: 初期状態に OrderPlaced を適用すると受注済になる") {
    val c = place()
    assert(OrderDecider.evolve(Initial, OrderPlaced(orderOf(c))) == Placed(orderOf(c)))
  }

  test("A-11: すでに受け付けた受注に同じ PlaceOrder を送ると AlreadyPlaced") {
    val c = place()
    assert(OrderDecider.decide(placed(c), c) == Left(AlreadyPlaced(c.orderId)))
  }

  test("A-11: 出荷済の受注に PlaceOrder を送っても AlreadyPlaced") {
    val c = place()
    assert(OrderDecider.decide(Shipped(orderOf(c)), c) == Left(AlreadyPlaced(c.orderId)))
  }

  test("INV-03: 数量 0・負の数は Quantity.from が Left なので PlaceOrder を作れない") {
    assert(Quantity.from(BigInt(0)) == Left(ProductError.NonPositiveQuantity))
    assert(Quantity.from(BigInt(-1)) == Left(ProductError.NonPositiveQuantity))
  }
