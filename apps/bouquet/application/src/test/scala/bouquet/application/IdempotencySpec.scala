package bouquet.application

import bouquet.application.Fixtures.*
import bouquet.order.OrderId
import cats.effect.unsafe.implicits.global
import org.scalacheck.Gen
import org.scalatest.funsuite.AnyFunSuite
import org.scalatestplus.scalacheck.ScalaCheckPropertyChecks

/** INV-14：同じコマンドを再送しても二重に処理されない（Bolt 7 ステップ 7）。
  *
  * 生成範囲：コマンド列の長さ 0〜12、受注 ID 1〜3。各コマンドを、直後に同じ commandId で何度か再送する。
  * 再送の間に別のコマンドが入る順序は、TLA+ の `BouquetResend`（受注 2・日数 4）だけで確かめた。
  */
class IdempotencySpec extends AnyFunSuite with ScalaCheckPropertyChecks:

  private val commands: Gen[CommandId => CommandHandler => cats.effect.IO[Either[AppError, Unit]]] = Gen.oneOf(
    for id <- Gen.choose(1, 3); n <- Gen.choose(1, 8)
    yield (c: CommandId) => (h: CommandHandler) => h.receiveLot(c, lot(id, n)),
    for o <- Gen.choose(1, 3); q <- Gen.choose(1, 4); d <- Gen.choose(101, 140)
    yield (c: CommandId) => (h: CommandHandler) => h.placeOrder(c, place(o, q, d)),
    Gen.choose(1, 3).map(o => (c: CommandId) => (h: CommandHandler) => h.ship(c, OrderId(BigInt(o)))),
    for o <- Gen.choose(1, 3); d <- Gen.choose(101, 140)
    yield (c: CommandId) => (h: CommandHandler) => h.changeDeliveryDate(c, OrderId(BigInt(o)), delivery(d), today)
  )

  private def snapshot(store: EventStore): Map[StreamId, List[StoredEvent]] =
    (List(StreamId.stock(item)) ++ (1 to 3).map(i => StreamId.order(OrderId(BigInt(i)))))
      .map(s => s -> store.load(s).unsafeRunSync()._2).toMap

  // article:begin idempotency-property
  test("INV-14: 各コマンドを何度再送しても、イベント列は 1 回ずつ送った場合と同じ。再送は Duplicate か、最初と同じ拒否") {
    forAll(Gen.choose(0, 12).flatMap(n => Gen.listOfN(n, commands)), Gen.choose(1, 3)) { (seq, resends) =>
      val once  = freshStore
      val many  = freshStore
      val hOnce = newHandler(once)
      val hMany = newHandler(many)
      seq.zipWithIndex.foreach { case (cmd, i) =>
        val id    = CommandId(s"c$i")
        val first = cmd(id)(hOnce).unsafeRunSync()
        val r0    = cmd(id)(hMany).unsafeRunSync()
        assert(r0 == first)
        (1 to resends).foreach { _ =>
          val again = cmd(id)(hMany).unsafeRunSync()
          again match
            case Left(AppError.Duplicate(d)) => assert(d == id && first.isRight)
            case other                       => assert(first.isLeft && other == first)
        }
      }
      assert(snapshot(many) == snapshot(once))
    }
  }
  // article:end idempotency-property
