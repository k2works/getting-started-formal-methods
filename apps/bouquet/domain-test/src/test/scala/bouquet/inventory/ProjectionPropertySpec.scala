package bouquet.inventory

import bouquet.order.Day
import bouquet.product.Quantity
import org.scalacheck.Gen
import org.scalatest.funsuite.AnyFunSuite
import org.scalatestplus.scalacheck.ScalaCheckPropertyChecks
import stainless.collection.List

import InventoryFixtures.*

/** INV-12：予定在庫 = 現在の在庫 + 入荷予定 − 出庫予定 − 廃棄予定。
  *
  * 式を二重に書くだけにしないため、日ごとの畳み込み（0 日目の総量から、毎日の入荷・出庫・廃棄を足し引きする）と突き合わせる。
  * 生成範囲：ロット 0〜6 個（利用可能 0〜20、引当済 0〜20、品質維持期限 0〜50）、入荷・出庫予定 0〜6 件（日 1〜60、数量 1〜20）、確認する日 0〜60。
  */
class ProjectionPropertySpec extends AnyFunSuite with ScalaCheckPropertyChecks:

  private val lots: Gen[Seq[Lot]] = Gen.choose(0, 6).flatMap { n =>
    Gen.sequence[Seq[Lot], Lot](
      (1 to n).map(id =>
        for
          a <- Gen.choose(0, 20)
          r <- Gen.choose(0, 20)
          e <- Gen.choose(0, 50)
        yield lot(id, a, e, reserved = r)
      )
    )
  }

  private val plans: Gen[Seq[(Int, Int)]] =
    Gen.choose(0, 6).flatMap(n => Gen.listOfN(n, Gen.zip(Gen.choose(1, 60), Gen.choose(1, 20))))

  private def stockOf(ls: Seq[Lot]): Stock = Stock(List(ls*))

  private def incomingOf(ps: Seq[(Int, Int)]) = List(ps.map((d, q) => Incoming(Day(BigInt(d)), Quantity(BigInt(q))))*)

  private def outgoingOf(ps: Seq[(Int, Int)]) = List(ps.map((d, q) => Outgoing(Day(BigInt(d)), Quantity(BigInt(q))))*)

  /** 日ごとの畳み込み：0 日目の総量から、毎日の入荷・出庫・廃棄（期限の翌日）を足し引きする。 */
  private def simulate(ls: Seq[Lot], in: Seq[(Int, Int)], out: Seq[(Int, Int)], day: Int): BigInt =
    (1 to day).foldLeft(ls.map(l => l.available + l.reserved).sum) { (s, t) =>
      s + in.filter(_._1 == t).map(x => BigInt(x._2)).sum - out.filter(_._1 == t).map(x => BigInt(x._2)).sum -
      ls.filter(_.expiresOn.value == t - 1).map(_.available).sum
    }

  test("INV-12: 任意の日の予定在庫は、日ごとの畳み込みと一致する") {
    forAll(lots, plans, plans, Gen.choose(0, 60)) { (ls, in, out, day) =>
      val projected = Projection.projectedStock(stockOf(ls), incomingOf(in), outgoingOf(out), Day(BigInt(day)))
      assert(projected == simulate(ls, in, out, day))
    }
  }

  test("A-19: 予定在庫は負になりうる（非負を要求しない）") {
    val s = stock(lot(1, 3, 100))
    val p = Projection.projectedStock(s, incomingOf(Seq()), outgoingOf(Seq((10, 5))), Day(BigInt(10)))
    assert(p == BigInt(-2))
  }

  test("A-20: 廃棄予定は期限の翌日から数え、引当済は含めない") {
    val s = stock(lot(1, 4, 10, reserved = 6))
    assert(Projection.plannedExpiry(s.lots, Day(BigInt(10))) == BigInt(0))
    assert(Projection.plannedExpiry(s.lots, Day(BigInt(11))) == BigInt(4))
  }
