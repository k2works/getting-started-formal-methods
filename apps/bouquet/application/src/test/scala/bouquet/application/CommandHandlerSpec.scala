package bouquet.application

import bouquet.application.Fixtures.*
import bouquet.inventory.InventoryError
import bouquet.order.*
import cats.effect.{IO, Ref}
import cats.effect.std.CountDownLatch
import cats.effect.unsafe.implicits.global
import cats.syntax.parallel.*
import org.scalatest.funsuite.AnyFunSuite

/** コマンドハンドラの結合テスト（Bolt 7 ステップ 3・6）。業務ルールは Decider のテストに任せ、ここでは結合の誤りだけを見る。 */
class CommandHandlerSpec extends AnyFunSuite:

  private def setup(available: Int): (EventStore, CommandHandler) =
    val store   = freshStore
    val handler = newHandler(store)
    assert(handler.receiveLot(CommandId("lot"), lot(1, available)).unsafeRunSync() == Right(()))
    (store, handler)

  private def orderEvents(store: EventStore, id: Int) = store.load(StreamId.order(OrderId(BigInt(id)))).unsafeRunSync()

  test("受注を受け付けると、受注ストリームに OrderPlaced、在庫ストリームに StockAllocated が書かれる") {
    val (store, handler) = setup(5)
    assert(handler.placeOrder(CommandId("c1"), place(1, quantity = 2)).unsafeRunSync() == Right(()))
    assert(orderEvents(store, 1)._1 == 1)
    assert(reservedTotal(store) == BigInt(2))
  }

  test("在庫が足りない受注は受け付けない（ADR 0007）。何も書かれない") {
    val (store, handler) = setup(1)
    val r                = handler.placeOrder(CommandId("c1"), place(1, quantity = 2)).unsafeRunSync()
    assert(r.left.exists(_.isInstanceOf[AppError.StockRejected]))
    assert(orderEvents(store, 1)._1 == 0)
    assert(reservedTotal(store) == BigInt(0))
  }

  test("INV-14: 同じ commandId の再送は Duplicate で、二重に引き当てない") {
    val (store, handler) = setup(5)
    handler.placeOrder(CommandId("c1"), place(1, quantity = 2)).unsafeRunSync()
    val r                = handler.placeOrder(CommandId("c1"), place(1, quantity = 2)).unsafeRunSync()
    assert(r == Left(AppError.Duplicate(CommandId("c1"))))
    assert(reservedTotal(store) == BigInt(2))
  }

  // article:begin race-exclusive
  test("INV-10: 同じ在庫を同時に引き当てる 2 つの受注は、片方だけが成功する（楽観的排他）") {
    val inner   = freshStore
    val latch   = CountDownLatch[IO](2).unsafeRunSync()
    val store   = new GatedStore(inner, StreamId.stock(item), latch)
    // 在庫の準備はゲートの外（inner）で行う。ゲートは受注の判断のための読み取りだけを数える
    newHandler(inner).receiveLot(CommandId("lot"), lot(1, 5)).unsafeRunSync()
    val handler = newHandler(store)
    // 在庫 5 に対して、5 個ずつの受注を同時に出す。両方とも同じバージョンの在庫を読む
    val results = List(
      handler.placeOrder(CommandId("c1"), place(1, quantity = 5)),
      handler.placeOrder(CommandId("c2"), place(2, quantity = 5))
    ).parSequence.unsafeRunSync()
    assert(results.count(_.isRight) == 1)
    val loser   = results.collectFirst { case Left(e) => e }.get
    assert(loser.isInstanceOf[AppError.StockRejected])
    assert(reservedTotal(inner) == BigInt(5))
    assert(allocationEvents(inner) == 1)
  }

  // article:end race-exclusive
  // article:begin race-naive
  test("排他が無いと二重引当が起きる（SPIN の MODE=0 の反例の再現。変異テスト）") {
    val inner   = NaiveStore.create.unsafeRunSync()
    val latch   = CountDownLatch[IO](2).unsafeRunSync()
    val store   = new GatedStore(inner, StreamId.stock(item), latch)
    newHandler(inner).receiveLot(CommandId("lot"), lot(1, 5)).unsafeRunSync()
    val handler = newHandler(store)
    val results = List(
      handler.placeOrder(CommandId("c1"), place(1, quantity = 5)),
      handler.placeOrder(CommandId("c2"), place(2, quantity = 5))
    ).parSequence.unsafeRunSync()
    assert(results.count(_.isRight) == 2) // 両方成功してしまう
    assert(allocationEvents(inner) == 2)  // 在庫 5 に対して 5 の引当が 2 つ決まった（二重引当）
  }

  // article:end race-naive
  test("競合が続くと、3 回再試行したあと Conflict を返す") {
    val handler = newHandler(AlwaysConflictStore)
    val r       = handler.receiveLot(CommandId("c1"), lot(1, 5)).unsafeRunSync()
    assert(r.left.exists(_.isInstanceOf[AppError.Conflict]))
  }

  test("競合が続くと、最初の 1 回と 3 回の再試行で、合わせて 4 回追記を試みる（再試行の既定値）") {
    val counter = Ref.of[IO, Int](0).unsafeRunSync()
    val handler = newHandler(new CountingConflictStore(counter))
    handler.receiveLot(CommandId("c1"), lot(1, 5)).unsafeRunSync()
    assert(counter.get.unsafeRunSync() == 4)
  }

  /** 2 つの処理が、同じ流れを同じバージョンで読んでから、追記に進むようにする（競合の再現用）。 */
  private def gated(inner: EventStore, stream: StreamId): EventStore =
    new GatedStore(inner, stream, CountDownLatch[IO](2).unsafeRunSync())

  test("INV-10（受注 × 届け日変更）: 同じ在庫を同時に引き直す 2 つの処理は、どちらも成功し、引当済は数量の合計と一致する") {
    val inner   = freshStore
    val setupH  = newHandler(inner)
    setupH.receiveLot(CommandId("lot"), lot(1, 5)).unsafeRunSync()
    setupH.placeOrder(CommandId("c1"), place(1, quantity = 3, deliveryDay = 101)).unsafeRunSync()
    val handler = newHandler(gated(inner, StreamId.stock(item)))
    val results = List(
      handler.placeOrder(CommandId("c2"), place(2, quantity = 2, deliveryDay = 101)),
      handler.changeDeliveryDate(CommandId("c3"), OrderId(BigInt(1)), delivery(103), today)
    ).parSequence.unsafeRunSync()
    assert(results == List(Right(()), Right(())))
    assert(reservedTotal(inner) == BigInt(5))
  }

  test("INV-08・INV-10（届け日変更 × 出荷）: 同じ受注の変更と出荷が競っても、引当済は 0 に戻り、総量は数量だけ減る") {
    val inner   = freshStore
    val setupH  = newHandler(inner)
    setupH.receiveLot(CommandId("lot"), lot(1, 5)).unsafeRunSync()
    setupH.placeOrder(CommandId("c1"), place(1, quantity = 2, deliveryDay = 101)).unsafeRunSync()
    val handler = newHandler(gated(inner, StreamId.order(OrderId(BigInt(1)))))
    val results = List(
      handler.ship(CommandId("c2"), OrderId(BigInt(1))),
      handler.changeDeliveryDate(CommandId("c3"), OrderId(BigInt(1)), delivery(103), today)
    ).parSequence.unsafeRunSync()
    assert(results.head == Right(()))
    assert(results(1) == Right(()) || results(1) == Left(
      AppError.OrderRejected(OrderError.AlreadyShipped(OrderId(BigInt(1))))
    ))
    assert(stockTotal(inner) == BigInt(3))
    assert(reservedTotal(inner) == BigInt(0))
  }

  test("INV-08（出荷 × 出荷）: 同じ受注を別のコマンドで同時に出荷しても、出荷されるのは 1 回で、総量は 1 回分だけ減る") {
    val inner   = freshStore
    val setupH  = newHandler(inner)
    setupH.receiveLot(CommandId("lot"), lot(1, 5)).unsafeRunSync()
    setupH.placeOrder(CommandId("c1"), place(1, quantity = 2)).unsafeRunSync()
    val handler = newHandler(gated(inner, StreamId.order(OrderId(BigInt(1)))))
    val results = List(
      handler.ship(CommandId("c2"), OrderId(BigInt(1))),
      handler.ship(CommandId("c3"), OrderId(BigInt(1)))
    ).parSequence.unsafeRunSync()
    assert(results.count(_.isRight) == 1)
    assert(results.collectFirst { case Left(e) => e }.contains(AppError.OrderRejected(
      OrderError.AlreadyShipped(OrderId(BigInt(1)))
    )))
    assert(stockTotal(inner) == BigInt(3))
    assert(reservedTotal(inner) == BigInt(0))
  }

  test("INV-08: 出荷済の受注の届け日変更は AlreadyShipped") {
    val (_, handler) = setup(5)
    handler.placeOrder(CommandId("c1"), place(1)).unsafeRunSync()
    assert(handler.ship(CommandId("c2"), OrderId(BigInt(1))).unsafeRunSync() == Right(()))
    val r            = handler.changeDeliveryDate(CommandId("c3"), OrderId(BigInt(1)), delivery(102), today).unsafeRunSync()
    assert(r == Left(AppError.OrderRejected(OrderError.AlreadyShipped(OrderId(BigInt(1))))))
  }

  test("INV-11: 変更後の出荷日に在庫が足りなければ InsufficientStock で、何も書かれない") {
    val (store, handler) = setup(5)
    handler.placeOrder(CommandId("c1"), place(1, quantity = 5, deliveryDay = 101)).unsafeRunSync()
    // 品質維持期限（130）を過ぎる出荷日（149）へ変更する
    val r                = handler.changeDeliveryDate(CommandId("c2"), OrderId(BigInt(1)), delivery(150), today).unsafeRunSync()
    assert(r.left.exists(_.isInstanceOf[AppError.OrderRejected]))
    assert(orderEvents(store, 1)._1 == 1)
  }

  test("届け日変更が通ると、DeliveryDateChanged が書かれる") {
    val (store, handler) = setup(10)
    handler.placeOrder(CommandId("c1"), place(1, quantity = 2, deliveryDay = 101)).unsafeRunSync()
    assert(handler.changeDeliveryDate(
      CommandId("c2"),
      OrderId(BigInt(1)),
      delivery(103),
      today
    ).unsafeRunSync() == Right(()))
    assert(orderEvents(store, 1)._1 == 2)
  }

  private def stockTotal(store: EventStore): BigInt =
    bouquet.inventory.Allocation.totalOf(Projections.stock(store.load(StreamId.stock(item)).unsafeRunSync()._2).lots)

  test("出荷すると、引当済が消費される（在庫の総量が数量だけ減り、引当済は 0 になる）") {
    val (store, handler) = setup(5)
    handler.placeOrder(CommandId("c1"), place(1, quantity = 2)).unsafeRunSync()
    assert(handler.ship(CommandId("c2"), OrderId(BigInt(1))).unsafeRunSync() == Right(()))
    assert(stockTotal(store) == BigInt(3))
    assert(reservedTotal(store) == BigInt(0))
  }

  test("届け日変更は、旧引当を解放してから新しい出荷日で引き当てる（引当済は変わらない・A-44）") {
    val (store, handler) = setup(5)
    handler.placeOrder(CommandId("c1"), place(1, quantity = 2, deliveryDay = 101)).unsafeRunSync()
    assert(handler.changeDeliveryDate(
      CommandId("c2"),
      OrderId(BigInt(1)),
      delivery(103),
      today
    ).unsafeRunSync() == Right(()))
    assert(reservedTotal(store) == BigInt(2))
    assert(stockTotal(store) == BigInt(5))
  }

  test("自分の引当だけで在庫を使い切っていても、届け日変更ができる（旧引当を解放して判定する）") {
    val (store, handler) = setup(5)
    handler.placeOrder(CommandId("c1"), place(1, quantity = 5, deliveryDay = 101)).unsafeRunSync()
    assert(handler.changeDeliveryDate(
      CommandId("c2"),
      OrderId(BigInt(1)),
      delivery(103),
      today
    ).unsafeRunSync() == Right(()))
    assert(reservedTotal(store) == BigInt(5))
  }

  test("A-35: 届け日変更は 1 受注につき 3 回まで（3 回目は成功し、4 回目が ChangeLimitReached）") {
    val (_, handler) = setup(5)
    val id           = OrderId(BigInt(1))
    handler.placeOrder(CommandId("c1"), place(1, quantity = 1)).unsafeRunSync()
    val firstThree   = (1 to 3).map(i =>
      handler.changeDeliveryDate(CommandId(s"c${i + 1}"), id, delivery(102 + i), today).unsafeRunSync()
    )
    assert(firstThree.forall(_ == Right(())))
    val r            = handler.changeDeliveryDate(CommandId("c5"), id, delivery(106), today).unsafeRunSync()
    assert(r == Left(AppError.ChangeLimitReached(id, 3)))
  }

  test("A-30: 変更後の出荷日が現在日より前なら拒否する") {
    val (store, handler) = setup(5)
    handler.placeOrder(CommandId("c1"), place(1, quantity = 1)).unsafeRunSync()
    val r                =
      handler.changeDeliveryDate(CommandId("c2"), OrderId(BigInt(1)), delivery(103), Day(BigInt(200))).unsafeRunSync()
    assert(r.left.exists(_.isInstanceOf[AppError.ShipDateInPast]))
    assert(orderEvents(store, 1)._1 == 1)
  }
