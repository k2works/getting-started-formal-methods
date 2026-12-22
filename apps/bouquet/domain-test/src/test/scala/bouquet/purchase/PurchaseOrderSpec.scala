package bouquet.purchase

import bouquet.inventory.{Incoming, LotId, Projection, Stock}
import bouquet.order.Day
import bouquet.product.{Quantity, ShelfLifeDays}
import org.scalatest.funsuite.AnyFunSuite
import stainless.collection.List
import stainless.lang.{Left, Right}

import PurchaseError.*
import PurchaseEvent.*
import PurchaseFixtures.*

class PurchaseOrderSpec extends AnyFunSuite:

  private val none = List[PurchaseOrder]()

  test("INV-04: 購入単位 10 の単品に 30 を発注すると受理される") {
    PurchaseDecider.decide(none, place(1, item(10, 2), 30, 0, 2)) match
      case Right(es) =>
        assert(es.toScala.collect { case OrderPlaced(o) => o.quantity.value }.toList == List(BigInt(30)).toScala)
      case Left(e)   => fail(e.toString)
  }

  // article:begin not-multiple-test
  test("INV-04: 購入単位の倍数でない数量（25）は拒否される") {
    val r = PurchaseDecider.decide(none, place(1, item(10, 2), 25, 0, 2))
    assert(r.isLeft && r.swap.toOption.exists(_.isInstanceOf[QuantityNotMultipleOfUnit]))
  }
  // article:end not-multiple-test

  test("INV-04: 購入単位と同じ数量（10）は倍数なので受理される") {
    assert(PurchaseDecider.decide(none, place(1, item(10, 2), 10, 0, 2)).isRight)
  }

  test("INV-05（境界）: 入荷予定日が発注日 + リードタイムなら受理される") {
    assert(PurchaseDecider.decide(none, place(1, item(10, 2), 10, 5, 7)).isRight)
  }

  // article:begin lead-time-boundary-test
  test("INV-05（境界）: 入荷予定日が発注日 + リードタイムより 1 日早いと拒否される。最短の日を知らせる") {
    PurchaseDecider.decide(none, place(1, item(10, 2), 10, 5, 6)) match
      case Left(ExpectedBeforeLeadTime(d)) => assert(d == Day(BigInt(7)))
      case other                           => fail(other.toString)
  }
  // article:end lead-time-boundary-test

  test("INV-05: リードタイム 0 は当日入荷を許す") {
    assert(PurchaseDecider.decide(none, place(1, item(10, 0), 10, 5, 5)).isRight)
  }

  test("同じ PurchaseOrderId の二重登録は拒否される") {
    val s = runAll(Seq(place(1, item(10, 2), 10, 0, 2)))
    assert(PurchaseDecider.decide(
      s,
      place(1, item(10, 2), 10, 1, 3)
    ) == Left(DuplicateOrder(PurchaseOrderId(BigInt(1)))))
  }

  test("入荷: 発注済の発注に入荷を登録すると、状態が入荷済になる") {
    val s  = runAll(Seq(place(1, item(10, 2), 30, 0, 2)))
    val es = PurchaseDecider.decide(s, arrive(1, 2)).toOption.get
    assert(es.toScala.collect { case ArrivalRegistered(_, on, q) => (on.value, q.value) } == Seq((
      BigInt(2),
      BigInt(30)
    )))
    val s2 = es.toScala.foldLeft(s)(PurchaseDecider.evolve)
    assert(s2.toScala.map(_.status) == Seq(PurchaseStatus.Received(Day(BigInt(2)))))
  }

  test("入荷: 存在しない発注は拒否される") {
    assert(PurchaseDecider.decide(none, arrive(9, 2)) == Left(UnknownOrder(PurchaseOrderId(BigInt(9)))))
  }

  test("入荷: 入荷済の発注への再度の入荷は拒否される") {
    val s = runAll(Seq(place(1, item(10, 2), 10, 0, 2), arrive(1, 2)))
    assert(PurchaseDecider.decide(s, arrive(1, 3)) == Left(AlreadyReceived(PurchaseOrderId(BigInt(1)))))
  }

  test("入荷（A-23）: 入荷日が発注日より前は拒否される。入荷予定日と違う日の入荷は受理される") {
    val s = runAll(Seq(place(1, item(10, 2), 10, 5, 7)))
    assert(PurchaseDecider.decide(s, arrive(1, 4)).isLeft)
    assert(PurchaseDecider.decide(s, arrive(1, 9)).isRight)
  }

  test("evolve: OrderPlaced で発注が増え、他の発注の状態は変わらない") {
    val s = runAll(Seq(place(1, item(10, 2), 10, 0, 2), place(2, item(10, 2), 20, 0, 3), arrive(1, 2)))
    assert(s.size == BigInt(2))
    assert(s.toScala.map(o => (o.id.value, o.status)).toSet == Set(
      (BigInt(1), PurchaseStatus.Received(Day(BigInt(2)))),
      (BigInt(2), PurchaseStatus.Ordered)
    ))
  }

  test("在庫への接続: 入荷予定は発注済だけで、入荷済は含まれない（二重計上しない）") {
    val s        = runAll(Seq(place(1, item(10, 2), 10, 0, 2), place(2, item(10, 2), 20, 0, 3), arrive(1, 2)))
    val incoming = Bridge.incomingOf(s).toScala
    assert(incoming == Seq(Incoming(Day(BigInt(3)), Quantity(BigInt(20)))))
  }

  test("在庫への接続: 入荷でできるロットの品質維持期限は入荷日 + 品質維持日数（A-13）") {
    val s   = runAll(Seq(place(1, item(10, 2, shelfLife = 5), 30, 0, 2), arrive(1, 2)))
    val lot = Bridge.lotOf(s.toScala.head, Day(BigInt(2)), LotId(BigInt(11)), ShelfLifeDays(BigInt(5)))
    assert(lot.available == BigInt(30) && lot.reserved == BigInt(0))
    assert(lot.arrivedOn == Day(BigInt(2)) && lot.expiresOn == Day(BigInt(7)))
  }

  test("在庫への接続: 発注済の発注は、入荷予定日に予定在庫を発注数量だけ増やす") {
    val s        = runAll(Seq(place(1, item(10, 2), 30, 0, 4)))
    val incoming = Bridge.incomingOf(s)
    val stock    = Stock(List[bouquet.inventory.Lot]())
    val before   = Projection.projectedStock(stock, incoming, List[bouquet.inventory.Outgoing](), Day(BigInt(3)))
    val after    = Projection.projectedStock(stock, incoming, List[bouquet.inventory.Outgoing](), Day(BigInt(4)))
    assert(before == BigInt(0) && after == BigInt(30))
  }
