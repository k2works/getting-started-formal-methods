package bouquet.application

import bouquet.application.Fixtures.*
import bouquet.order.OrderId
import cats.effect.{IO, Ref}
import cats.effect.unsafe.implicits.global
import cats.syntax.parallel.*
import org.scalatest.funsuite.AnyFunSuite
import scala.concurrent.duration.*

/** 並行・Resource・失敗の注入（Bolt 7 ステップ 8）。業務ルールは Decider のテストに任せ、殻の結合の誤りだけを見る。 */
class ResilienceSpec extends AnyFunSuite:

  /** 追記は成功させるが、呼び出し側には失敗を返す（応答の消失）。 */
  final class LostAckStore(inner: EventStore) extends EventStore:
    def load(stream: StreamId): IO[(Int, List[StoredEvent])]                               = inner.load(stream)
    def processed(commandId: CommandId): IO[Boolean]                                       = inner.processed(commandId)
    def append(commandId: CommandId, appends: List[Append]): IO[Either[AppendError, Unit]] =
      inner.append(commandId, appends) *> IO.raiseError(new RuntimeException("応答が届かない"))

  /** 追記の前に失敗する（何も書かれない）。 */
  final class FailingStore(inner: EventStore) extends EventStore:
    def load(stream: StreamId): IO[(Int, List[StoredEvent])]                               = inner.load(stream)
    def processed(commandId: CommandId): IO[Boolean]                                       = inner.processed(commandId)
    def append(commandId: CommandId, appends: List[Append]): IO[Either[AppendError, Unit]] =
      IO.raiseError(new RuntimeException("書き込みに失敗"))

  test("追記の失敗は握りつぶさない。何も書かれていないので、同じ commandId でやり直せる") {
    val inner = freshStore
    val r     = newHandler(new FailingStore(inner)).receiveLot(CommandId("c1"), lot(1, 5)).attempt.unsafeRunSync()
    assert(r.isLeft)
    assert(inner.load(StreamId.stock(item)).unsafeRunSync()._1 == 0)
    assert(newHandler(inner).receiveLot(CommandId("c1"), lot(1, 5)).unsafeRunSync() == Right(()))
  }

  test("INV-14: 応答が消えても追記は済んでいる。同じ commandId の再送は Duplicate で、二重には書かれない") {
    val inner = freshStore
    val lost  = newHandler(new LostAckStore(inner)).receiveLot(CommandId("c1"), lot(1, 5)).attempt.unsafeRunSync()
    assert(lost.isLeft)
    assert(inner.load(StreamId.stock(item)).unsafeRunSync()._1 == 1)
    val again = newHandler(inner).receiveLot(CommandId("c1"), lot(1, 5)).unsafeRunSync()
    assert(again == Left(AppError.Duplicate(CommandId("c1"))))
    assert(inner.load(StreamId.stock(item)).unsafeRunSync()._1 == 1)
  }

  test("負荷が小さい並行：在庫 6 に 1 個ずつの受注 10 件を同時に出しても、引当済は成功した件数と等しく、在庫を超えない（INV-01・07）") {
    val store   = freshStore
    val handler = newHandler(store)
    handler.receiveLot(CommandId("lot"), lot(1, 6)).unsafeRunSync()
    val results = (1 to 10).toList.map(i =>
      handler.placeOrder(CommandId(s"c$i"), place(i, quantity = 1))
    ).parSequence.unsafeRunSync()
    val ok      = results.count(_.isRight)
    assert(ok <= 6)
    assert(reservedTotal(store) == BigInt(ok))
    // 失敗は、在庫不足か、再試行の上限を超えた競合のどちらか
    assert(results.collect { case Left(e) => e }.forall {
      case _: AppError.StockRejected | _: AppError.Conflict => true
      case _                                                => false
    })
    // 在庫の総量は変わらない（出庫が無い）
    val stock   = Projections.stock(store.load(StreamId.stock(item)).unsafeRunSync()._2)
    assert(bouquet.inventory.Allocation.totalOf(stock.lots) == BigInt(6))
  }

  test("INV-10 を 200 回繰り返しても、毎回ちょうど 1 件だけ成功する（並行テストが不安定でないことの確認・R-11）") {
    (1 to 200).foreach { _ =>
      val inner   = freshStore
      val latch   = cats.effect.std.CountDownLatch[IO](2).unsafeRunSync()
      val store   = new GatedStore(inner, StreamId.stock(item), latch)
      newHandler(inner).receiveLot(CommandId("lot"), lot(1, 5)).unsafeRunSync()
      val handler = newHandler(store)
      val results = List(
        handler.placeOrder(CommandId("c1"), place(1, quantity = 5)),
        handler.placeOrder(CommandId("c2"), place(2, quantity = 5))
      ).parSequence.unsafeRunSync()
      assert(results.count(_.isRight) == 1)
      assert(allocationEvents(inner) == 1)
    }
  }

  test("Resource：Read Model の更新は、Resource を閉じると止まる") {
    val store    = freshStore
    val handler  = newHandler(store)
    val orderIds = List(OrderId(BigInt(1)))
    val program  =
      for
        ref <- ReadModel.follow(store, orderIds, List(item), 10.millis).use { view =>
                 for
                   _ <- handler.receiveLot(CommandId("lot"), lot(1, 5))
                   _ <- IO.sleep(100.millis)
                 yield view
               }
        _   <- handler.receiveLot(CommandId("lot2"), lot(2, 7)) // 閉じたあとの追記
        _   <- IO.sleep(100.millis)
        v   <- ref.get
      yield v
    val v        = program.unsafeRunSync()
    // 閉じる前の更新は反映され（5）、閉じたあとの追記（7）は反映されない
    assert(bouquet.inventory.Allocation.totalOf(v.stock(item).lots) == BigInt(5))
  }
