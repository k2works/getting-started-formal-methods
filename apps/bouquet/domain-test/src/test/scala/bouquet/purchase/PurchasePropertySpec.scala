package bouquet.purchase

import org.scalacheck.Gen
import org.scalatest.funsuite.AnyFunSuite
import org.scalatestplus.scalacheck.ScalaCheckPropertyChecks
import stainless.collection.List
import stainless.lang.{Left, Right}

import PurchaseCommand.*
import PurchaseError.*
import PurchaseFixtures.*

/** 発注の性質ベーステスト。
  *
  * Stainless が証明するのは、1 件の発注の検査（placeOrder：受理 ⇔ INV-04・05、過剰に拒否しない）と、 発注が型の不変条件（require）で INV-04・05 を保つこと。ここでは、拒否を含むコマンド列で、状態の保存と入荷予定の導出を確かめる。
  * 期待値は購入単位 u・リードタイム l から構成した値（数量 = k * u、入荷予定日 = 発注日 + l + d）で、decide と同じ式を書かない。
  * 生成範囲：購入単位 1〜12、リードタイム 0〜10、数量の倍率 k 1〜8（拒否用に ±1 の端数）、発注日 0〜60、入荷予定日のずれ d −3〜+5、コマンド列の長さ 0〜12、発注 ID 1〜4。これより外は未検証範囲。
  */
class PurchasePropertySpec extends AnyFunSuite with ScalaCheckPropertyChecks:

  private final case class Spec(unit: Int, lead: Int, k: Int, fraction: Int, orderedOn: Int, slack: Int)

  private val spec: Gen[Spec] =
    for
      unit      <- Gen.choose(1, 12)
      lead      <- Gen.choose(0, 10)
      k         <- Gen.choose(1, 8)
      fraction  <- Gen.oneOf(0, 1, unit - 1)
      orderedOn <- Gen.choose(0, 60)
      slack     <- Gen.choose(-3, 5)
    yield Spec(unit, lead, k, fraction, orderedOn, slack)

  test("INV-04・05: 受理されるのは、数量が購入単位の倍数で、入荷予定日が発注日 + リードタイム以降のときだけ（拒否の理由も一致する）") {
    forAll(spec) { s =>
      val quantity = s.k * s.unit + s.fraction
      val expected = s.orderedOn + s.lead + s.slack
      val multiple = quantity % s.unit == 0
      val timely   = s.slack >= 0
      val result   =
        PurchaseDecider.decide(List[PurchaseOrder](), place(1, item(s.unit, s.lead), quantity, s.orderedOn, expected))
      (multiple, timely) match
        case (true, true)  => assert(result.isRight)
        case (false, _)    => assert(result.swap.toOption.exists(_.isInstanceOf[QuantityNotMultipleOfUnit]))
        case (true, false) =>
          assert(result == Left(ExpectedBeforeLeadTime(bouquet.order.Day(BigInt(s.orderedOn + s.lead)))))
    }
  }

  private val command: Gen[PurchaseCommand] = Gen.oneOf(
    for
      id <- Gen.choose(1, 4)
      s  <- spec
    yield place(id, item(s.unit, s.lead), s.k * s.unit + s.fraction, s.orderedOn, s.orderedOn + s.lead + s.slack),
    for
      id <- Gen.choose(1, 4)
      on <- Gen.choose(0, 80)
    yield arrive(id, on)
  )

  private val commands: Gen[Seq[PurchaseCommand]] = Gen.choose(0, 12).flatMap(n => Gen.listOfN(n, command))

  test("INV-04・05: 任意のコマンド列の後でも、すべての発注が購入単位の倍数・リードタイム以降を満たし、ID は重複しない") {
    forAll(commands) { cs =>
      val orders = runAll(cs).toScala
      assert(orders.forall(o => PurchaseDecider.isMultiple(o.quantity, o.unit)))
      assert(orders.forall(o => PurchaseDecider.meetsLeadTime(o.orderedOn, o.expectedOn, o.leadTime)))
      assert(orders.map(_.id).distinct.size == orders.size)
    }
  }

  test("状態の保存: 入荷済の発注は Incoming に現れず、Incoming の合計は発注済の数量の合計に等しい") {
    forAll(commands) { cs =>
      val orders   = runAll(cs).toScala
      val incoming = Bridge.incomingOf(runAll(cs)).toScala
      val ordered  = orders.filter(_.status == PurchaseStatus.Ordered)
      assert(incoming.size == ordered.size)
      assert(incoming.map(_.quantity.value).sum == ordered.map(_.quantity.value).sum)
      assert(incoming.map(_.day).toSet.subsetOf(ordered.map(_.expectedOn).toSet))
    }
  }

  test("入荷は 1 件の発注だけを入荷済にし、数量の合計を変えない") {
    forAll(commands, Gen.choose(1, 4), Gen.choose(0, 80)) { (cs, id, on) =>
      val before  = runAll(cs)
      val after   = runAll(Seq(arrive(id, on)), before)
      assert(PurchaseDecider.totalQuantity(after) == PurchaseDecider.totalQuantity(before))
      assert(after.size == before.size)
      val changed = before.toScala.zip(after.toScala).count { case (a, b) => a != b }
      assert(changed <= 1)
    }
  }
