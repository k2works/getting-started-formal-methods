package bouquet.shipment

import bouquet.order.*
import bouquet.order.OrderFixtures.*
import bouquet.product.*
import org.scalatest.funsuite.AnyFunSuite
import org.scalatestplus.scalacheck.ScalaCheckPropertyChecks
import org.scalacheck.Gen
import stainless.collection.{Cons, List, Nil}
import stainless.lang.{Left, Right}

/** 出荷対象の抽出と、結束に使う単品の消費（unit-shipment、BR-03・A-32）。 */
class ShipmentSpec extends AnyFunSuite with ScalaCheckPropertyChecks:

  private def orderOn(id: Int, deliveryDay: Int): Order = orderOf(place(id, 1, deliveryDay))
  private val rose                                      = ItemId(BigInt(1))
  private val babies                                    = ItemId(BigInt(2))

  test("BR-03: 出荷日が当日の受注だけが出荷対象になる") {
    val orders = List(orderOn(1, 101), orderOn(2, 102), orderOn(3, 101))
    // 届け日 101 の出荷日は 100
    val result = Shipment.shippableOn(orders, Day(BigInt(100)))
    assert(result.toScala.map(_.id) == Seq(OrderId(BigInt(1)), OrderId(BigInt(3))))
  }

  test("BR-03: 出荷日が当日の受注が無ければ空") {
    assert(Shipment.shippableOn(List(orderOn(1, 101)), Day(BigInt(50))) == Nil[Order]())
  }

  test("A-32: 出荷で使う単品は、商品構成の数量に受注の数量を掛けたもの") {
    val lines = List(CompositionLine(rose, Quantity(BigInt(3))), CompositionLine(babies, Quantity(BigInt(1))))
    val comp  = Composition(ProductId(BigInt(7)), lines)
    val order = orderOf(place(1, 4, 20000)) // 商品 7、数量 4
    assert(
      Shipment.consumption(order, comp) ==
        List(CompositionLine(rose, Quantity(BigInt(12))), CompositionLine(babies, Quantity(BigInt(4))))
    )
  }

  test("A-32: 商品が違う構成では消費を求められない") {
    val comp  = Composition(ProductId(BigInt(8)), List(CompositionLine(rose, Quantity(BigInt(1)))))
    val order = orderOf(place(1, 4, 20000))
    assert(Shipment.consumptionFor(order, comp) == Left(ShipmentError.ProductMismatch(order.product, comp.product)))
  }

  test("性質: 出荷対象の受注はすべて出荷日が当日で、元の受注の部分列") {
    val orders = Gen.listOfN(8, Gen.choose(1, 4).map(d => orderOn(d, 100 + d)))
    forAll(orders, Gen.choose(0, 5)) { (os, dayOffset) =>
      val day    = Day(BigInt(99 + dayOffset))
      val result = Shipment.shippableOn(List(os*), day).toScala
      assert(result.forall(_.shipDate.day == day))
      assert(result.size == os.count(_.shipDate.day == day))
    }
  }
