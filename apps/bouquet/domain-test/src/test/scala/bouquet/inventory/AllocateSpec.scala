package bouquet.inventory

import bouquet.order.{Day, OrderId}
import org.scalatest.funsuite.AnyFunSuite
import stainless.collection.List
import stainless.lang.{Left, Right}

import InventoryCommand.*
import InventoryError.*
import InventoryEvent.*
import InventoryFixtures.*

class AllocateSpec extends AnyFunSuite:

  private def picksOf(es: List[InventoryEvent]): Seq[(Int, Int)] = es.toScala.collect { case StockAllocated(_, _, ps) =>
    ps.toScala.map(p => (p.lot.value.toInt, p.quantity.value.toInt))
  }.flatten

  // article:begin fefo-test
  test("INV-07: 引当は期限の近いロットから先に使う（FEFO）") {
    val s = stock(lot(1, 5, 120), lot(2, 5, 110))
    InventoryDecider.decide(s, allocate(1, 100, 3)) match
      case Right(es) => assert(picksOf(es) == Seq((2, 3)))
      case Left(e)   => fail(e.toString)
  }
  // article:end fefo-test

  test("INV-07: 1 つのロットで足りなければ、次のロットへまたがって引き当てる") {
    val s = stock(lot(1, 5, 110), lot(2, 5, 120))
    InventoryDecider.decide(s, allocate(1, 100, 8)) match
      case Right(es) => assert(picksOf(es) == Seq((1, 5), (2, 3)))
      case Left(e)   => fail(e.toString)
  }

  test("INV-06: 品質維持期限を過ぎたロットは引き当てない") {
    val s = stock(lot(1, 5, 99), lot(2, 5, 120))
    InventoryDecider.decide(s, allocate(1, 100, 4)) match
      case Right(es) => assert(picksOf(es) == Seq((2, 4)))
      case Left(e)   => fail(e.toString)
  }

  // article:begin usable-boundary-test
  test("INV-06（A-13）: 出荷日が品質維持期限と同じ日のロットは使える") {
    val s = stock(lot(1, 5, 100))
    assert(picksOf(InventoryDecider.decide(s, allocate(1, 100, 5)).toOption.get) == Seq((1, 5)))
    assert(InventoryDecider.decide(
      s,
      allocate(1, 101, 1)
    ) == Left(InsufficientStock(OrderId(BigInt(1)), Day(BigInt(101)), BigInt(1))))
  }
  // article:end usable-boundary-test

  test("INV-06（A-17）: 出荷日より後に入荷したロットは使わない") {
    val s = stock(lot(1, 5, 200, arrivedOn = 101))
    assert(InventoryDecider.decide(s, allocate(1, 100, 1)).isLeft)
  }

  test("A-16: 足りないときは InsufficientStock で不足数量を返し、何も引かない") {
    val s = stock(lot(1, 3, 120))
    assert(
      InventoryDecider.decide(
        s,
        allocate(7, 100, 5)
      ) == Left(InsufficientStock(OrderId(BigInt(7)), Day(BigInt(100)), BigInt(2)))
    )
    assert(s.lots.toScala.map(_.available) == Seq(BigInt(3)))
  }

  test("INV-07: evolve は利用可能から引当済へ移し、総量は変わらない") {
    val s  = stock(lot(1, 5, 120), lot(2, 4, 130))
    val es = InventoryDecider.decide(s, allocate(1, 100, 7)).toOption.get
    val s2 = es.toScala.foldLeft(s)((x, e) => InventoryDecider.evolve(x, e))
    assert(s2.lots.toScala.map(l => (l.available.toInt, l.reserved.toInt)) == Seq((0, 5), (2, 2)))
    assert(total(s2) == total(s))
  }

  test("INV-01: 入荷日が品質維持期限より後のロットは作れない（期限の日と同じ日は作れる）") {
    intercept[IllegalArgumentException](lot(1, 5, 100, arrivedOn = 101))
    assert(lot(1, 5, 100, arrivedOn = 100).arrivedOn == Day(BigInt(100)))
  }

  test("入荷：同じ LotId を 2 回入荷すると DuplicateLot") {
    val s = stock(lot(1, 5, 120))
    assert(InventoryDecider.decide(s, ReceiveLot(lot(1, 9, 150))) == Left(DuplicateLot(LotId(BigInt(1)))))
  }

  test("入荷：LotReceived でロットが加わり、期限の昇順に並ぶ") {
    val s = stock(lot(1, 5, 130), lot(2, 5, 110), lot(3, 5, 120))
    assert(s.lots.toScala.map(_.id.value.toInt) == Seq(2, 3, 1))
  }
