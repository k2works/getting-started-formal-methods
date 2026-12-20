package bouquet.order

import bouquet.product.Quantity
import org.scalacheck.Gen
import org.scalatest.funsuite.AnyFunSuite
import org.scalatestplus.scalacheck.ScalaCheckPropertyChecks
import stainless.collection.Cons
import stainless.lang.{Left, Right}

import OrderCommand.*
import OrderEvent.*
import OrderFixtures.*
import OrderState.*

/** 受注の性質ベーステスト。
  *
  * Stainless が証明するのは、遷移の性質と「適用できるイベント列の OrderShipped は上限を超えない」こと。 ここでは、decide が拒否したコマンドを含むコマンド列でも成り立つことを確かめる。
  * 生成範囲：コマンド列の長さ 0〜10、受注 ID は 1〜3、数量は 1〜1000、届け日は 1900〜2200 年ごろの日数。これより外は未検証範囲。
  */
class OrderPropertySpec extends AnyFunSuite with ScalaCheckPropertyChecks:

  private val orderIds = Gen.choose(1, 3)

  private val placeCommands: Gen[OrderCommand] =
    for
      id  <- orderIds
      q   <- Gen.choose(1, 1000)
      day <- Gen.choose(-25567, 84006)
    yield place(id, q, day)

  private val shipCommands: Gen[OrderCommand] = orderIds.map(id => Ship(OrderId(BigInt(id))))

  private val commandSequences: Gen[List[OrderCommand]] =
    Gen.choose(0, 10).flatMap(n => Gen.listOfN(n, Gen.oneOf(placeCommands, shipCommands)))

  test("INV-09: 任意のコマンド列で、OrderShipped は 1 回を超えて出ない") {
    forAll(commandSequences) { commands =>
      val (_, events) = runCommands(commands)
      assert(events.count(_.isInstanceOf[OrderShipped]) <= 1)
    }
  }

  test("INV-09: OrderShipped が出るなら、その前に同じ受注の OrderPlaced が出ている") {
    forAll(commandSequences) { commands =>
      val (_, events) = runCommands(commands)
      events.zipWithIndex.foreach {
        case (OrderShipped(id), i) =>
          assert(events.take(i).exists { case OrderPlaced(o) => o.id == id; case _ => false })
        case _                     => ()
      }
    }
  }

  test("INV-02・INV-03・BR-01: 受付が通ったとき、出荷日は届け日の前日で、数量は正で、コマンドの値を 1 つずつ持つ") {
    forAll(placeCommands) {
      case c: PlaceOrder => OrderDecider.decide(Initial, c) match
          case Right(Cons(OrderPlaced(o), _)) =>
            assert(o.shipDate.day.value + 1 == o.deliveryDate.day.value)
            assert(o.quantity.value > 0)
            assert(o.product == c.product && o.destination == c.destination)
          case other                          => fail(s"想定外: $other")
      case _             => ()
    }
  }

  test("決定性: 同じコマンド列を 2 回流すと同じ状態・同じイベントになる（INV-13 の予行）") {
    forAll(commandSequences) { commands =>
      assert(runCommands(commands) == runCommands(commands))
    }
  }
