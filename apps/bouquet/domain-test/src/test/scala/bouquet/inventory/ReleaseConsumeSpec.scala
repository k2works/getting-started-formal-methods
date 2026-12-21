package bouquet.inventory

import bouquet.order.{Day, OrderId}
import bouquet.product.Quantity
import org.scalacheck.Gen
import org.scalatest.funsuite.AnyFunSuite
import org.scalatestplus.scalacheck.ScalaCheckPropertyChecks
import stainless.collection.{Cons, List}
import stainless.lang.{Left, Right}

import InventoryEvent.*
import InventoryFixtures.*

/** 引当の解放（届け日変更）と消費（出荷）の仕様（Bolt 7 ステップ 6）。INV-07 は出庫後「出庫分だけ減る」に言い換える（ADR 0008）。
  *
  * 生成範囲：ロット 1〜3 個、数量 1〜20、出荷日 90〜130（品質維持期限 130）。これより外は未検証範囲。
  */
class ReleaseConsumeSpec extends AnyFunSuite with ScalaCheckPropertyChecks:

  private val order = OrderId(BigInt(1))

  private def allocated(s: Stock, shipDate: Int, amount: Int): (Stock, List[Pick]) =
    InventoryDecider.decide(s, allocate(1, shipDate, amount)) match
      case Right(Cons(e @ StockAllocated(_, _, picks), _)) => (InventoryDecider.evolve(s, e), picks)
      case other                                           => fail(s"引当できるはずが $other")

  private val lots: Gen[Seq[Lot]] = Gen.choose(1, 3).flatMap(n =>
    Gen.sequence[Seq[Lot], Lot]((1 to n).map(i => Gen.choose(1, 20).map(a => lot(i, a, 130))))
  )

  test("解放：引当した pick を解放すると、引当前の在庫に戻る") {
    forAll(lots, Gen.choose(1, 10), Gen.choose(90, 130)) { (ls, amount, day) =>
      val s0 = stock(ls*)
      whenever(Allocation.usableAvailable(s0.lots, Day(BigInt(day))) >= amount) {
        val (s1, picks) = allocated(s0, day, amount)
        val s2          = InventoryDecider.evolve(s1, StockReleased(order, picks))
        assert(s2 == s0)
      }
    }
  }

  test("INV-07（言い換え）消費：引当した pick を消費すると、総量が消費した数量だけ減り、利用可能は変わらない") {
    forAll(lots, Gen.choose(1, 10), Gen.choose(90, 130)) { (ls, amount, day) =>
      val s0 = stock(ls*)
      whenever(Allocation.usableAvailable(s0.lots, Day(BigInt(day))) >= amount) {
        val (s1, picks) = allocated(s0, day, amount)
        val s2          = InventoryDecider.evolve(s1, StockConsumed(order, picks))
        assert(total(s2) == total(s1) - amount)
        assert(s2.lots.toScala.map(_.available) == s1.lots.toScala.map(_.available))
      }
    }
  }

  test("消費・解放は全域関数：引当済より多い pick でも、数量は負にならない") {
    val s0      = stock(lot(1, 5, 130))
    val (s1, _) = allocated(s0, 100, 2)
    val big     = List(Pick(LotId(BigInt(1)), Quantity(BigInt(50))))
    val c       = InventoryDecider.evolve(s1, StockConsumed(order, big))
    val r       = InventoryDecider.evolve(s1, StockReleased(order, big))
    assert(c.lots.toScala.forall(l => l.available >= 0 && l.reserved >= 0))
    assert(r.lots.toScala.forall(l => l.available >= 0 && l.reserved >= 0))
    assert(total(c) == BigInt(3)) // 引当済 2 だけが消費される
    assert(total(r) == total(s1)) // 解放は総量を変えない
  }

  test("デシジョン：Release・Consume コマンドはそのイベントを返す") {
    val picks = List(Pick(LotId(BigInt(1)), Quantity(BigInt(1))))
    val s     = stock(lot(1, 5, 130))
    assert(InventoryDecider.decide(
      s,
      InventoryCommand.Release(order, picks)
    ) == Right(List[InventoryEvent](StockReleased(order, picks))))
    assert(InventoryDecider.decide(
      s,
      InventoryCommand.Consume(order, picks)
    ) == Right(List[InventoryEvent](StockConsumed(order, picks))))
  }
