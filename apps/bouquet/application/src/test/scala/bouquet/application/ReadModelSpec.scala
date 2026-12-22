package bouquet.application

import bouquet.application.Fixtures.*
import bouquet.inventory.*
import bouquet.order.*
import cats.effect.{Deferred, IO}
import cats.effect.unsafe.implicits.global
import org.scalacheck.Gen
import org.scalatest.funsuite.AnyFunSuite
import org.scalatestplus.scalacheck.ScalaCheckPropertyChecks
import scala.concurrent.duration.*
import stainless.collection.List as SList

/** Read Model と、イベントからの復元（INV-13）の性質テスト（Bolt 7 ステップ 5）。
  *
  * 生成範囲：コマンド列の長さ 0〜12、受注 ID 1〜3、数量 1〜4、届け日 101〜140、入荷ロット ID 1〜3・数量 1〜8。これより外は未検証範囲。
  * コマンドが拒否されることも含めて流す（拒否は何も書かない）。
  */
class ReadModelSpec extends AnyFunSuite with ScalaCheckPropertyChecks:

  sealed trait Step
  final case class Receive(id: Int, amount: Int)                  extends Step
  final case class PlaceStep(order: Int, quantity: Int, day: Int) extends Step
  final case class ShipStep(order: Int)                           extends Step
  final case class ChangeStep(order: Int, day: Int)               extends Step

  private val steps: Gen[Step] = Gen.oneOf(
    for id <- Gen.choose(1, 3); n <- Gen.choose(1, 8) yield Receive(id, n),
    for o <- Gen.choose(1, 3); q <- Gen.choose(1, 4); d <- Gen.choose(101, 140) yield PlaceStep(o, q, d),
    Gen.choose(1, 3).map(ShipStep(_)),
    for o <- Gen.choose(1, 3); d <- Gen.choose(101, 140) yield ChangeStep(o, d)
  )

  private val sequences: Gen[Seq[Step]] = Gen.choose(0, 12).flatMap(n => Gen.listOfN(n, steps))

  private val orderIds = (1 to 3).toList.map(i => OrderId(BigInt(i)))

  private def run(store: EventStore, seq: Seq[Step]): Unit =
    val handler = newHandler(store)
    seq.zipWithIndex.foreach { case (step, i) =>
      val id = CommandId(s"c$i")
      val r  = step match
        case Receive(l, n)      => handler.receiveLot(id, lot(l, n))
        case PlaceStep(o, q, d) => handler.placeOrder(id, place(o, q, d))
        case ShipStep(o)        => handler.ship(id, OrderId(BigInt(o)))
        case ChangeStep(o, d)   => handler.changeDeliveryDate(id, OrderId(BigInt(o)), delivery(d), today)
      r.unsafeRunSync()
    }

  private def stockEvents(store: EventStore): List[StoredEvent] = store.load(StreamId.stock(item)).unsafeRunSync()._2

  // article:begin replay-property
  test("INV-13: ストアのイベントから復元した状態は、domain の replay と一致する（受注・在庫）") {
    forAll(sequences) { seq =>
      val store  = freshStore
      run(store, seq)
      orderIds.foreach { id =>
        val events = store.load(StreamId.order(id)).unsafeRunSync()._2
        val domain = events.collect { case StoredEvent.OrderEv(e) => e }
        assert(OrderDecider.applicable(OrderState.Initial, SList(domain*)))
        assert(Projections.order(events) == OrderDecider.replay(OrderState.Initial, SList(domain*)))
      }
      val events = stockEvents(store)
      val domain = events.collect { case StoredEvent.StockEv(e) => e }
      assert(Projections.stock(events) == InventoryDecider.replay(Stock(SList[Lot]()), SList(domain*)))
    }
  }

  // article:end replay-property
  test("INV-13: 途中で分けて 2 回に畳み込んでも、同じ状態になる") {
    forAll(sequences, Gen.choose(0, 12)) { (seq, cut) =>
      val store  = freshStore
      run(store, seq)
      val events = stockEvents(store)
      val k      = math.min(cut, events.size)
      val whole  = Projections.stock(events)
      val split  = Projections.foldStock(Projections.stock(events.take(k)), events.drop(k))
      assert(whole == split)
    }
  }

  test("INV-13: 同じストアから何度復元しても同じ Read Model になる。予定在庫も同じ") {
    forAll(sequences) { seq =>
      val store = freshStore
      run(store, seq)
      val v1    = ReadModel.build(store, orderIds, List(item)).unsafeRunSync()
      val v2    = ReadModel.build(store, orderIds, List(item)).unsafeRunSync()
      assert(v1 == v2)
      (80 to 140 by 10).foreach { d =>
        assert(v1.projectedStock(item, Day(BigInt(d))) == v2.projectedStock(item, Day(BigInt(d))))
      }
    }
  }

  test("INV-07（言い換え）: 在庫の総量は、入荷したロットの合計から、出庫（消費）した数量を引いたものに等しい") {
    forAll(sequences) { seq =>
      val store    = freshStore
      run(store, seq)
      val events   = stockEvents(store)
      val received = events.collect { case StoredEvent.StockEv(InventoryEvent.LotReceived(l)) =>
        l.available + l.reserved
      }.sum
      val view     = ReadModel.build(store, orderIds, List(item)).unsafeRunSync()
      val consumed = events.collect { case StoredEvent.StockEv(InventoryEvent.StockConsumed(_, picks)) =>
        picks.toScala.map(_.quantity.value).sum
      }.sum
      assert(Allocation.totalOf(view.stock(item).lots) == received - consumed)
    }
  }

  test("Read Model は fs2 の Stream で追従できる：追記のたびに新しい View が流れる") {
    val store   = freshStore
    val handler = newHandler(store)
    val placed  = (v: View) => v.orders.get(OrderId(BigInt(1))).exists(_.isInstanceOf[OrderState.Placed])
    // 最初のビューが流れたことを待ってから追記する（実行環境の速さに結果が左右されないようにする）。受注済のビューが流れたら止める。
    val program =
      for
        first <- Deferred[IO, Unit]
        fiber <- ReadModel
                   .updates(store, orderIds, List(item), 10.millis)
                   .evalTap(_ => first.complete(()).void)
                   .takeThrough(v => !placed(v))
                   .compile
                   .toList
                   .start
        _     <- first.get.timeout(10.seconds)
        _     <- handler.receiveLot(CommandId("lot"), lot(1, 5))
        _     <- handler.placeOrder(CommandId("c1"), place(1, quantity = 2))
        views <- fiber.joinWithNever.timeout(10.seconds)
      yield views
    val views   = program.unsafeRunSync()
    assert(views.size >= 2)
    assert(views.head != views.last)
    assert(placed(views.last))
    assert(views.zip(views.tail).forall((a, b) => a != b)) // 変わったときだけ流れる
  }
