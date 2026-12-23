package bouquet.application

import bouquet.inventory.{Lot, LotId}
import bouquet.order.*
import bouquet.product.*
import cats.effect.{IO, Ref}
import cats.effect.std.CountDownLatch
import cats.effect.unsafe.implicits.global

/** application のテストで使う値。 */
object Fixtures:

  val item: ItemId       = ItemId(BigInt(1))
  val product: ProductId = ProductId(BigInt(7))

  /** 商品 7 は単品 1 を 1 個使う（花束 1 個あたり）。 */
  val catalog: Map[ProductId, Composition] =
    Map(product -> Composition(product, stainless.collection.List(CompositionLine(item, Quantity(BigInt(1))))))

  def lot(id: Int, available: Int, expiresOn: Int = 130, arrivedOn: Int = 0): Lot =
    Lot(LotId(BigInt(id)), item, BigInt(available), BigInt(0), Day(BigInt(arrivedOn)), Day(BigInt(expiresOn)))

  def place(orderId: Int, quantity: Int = 1, deliveryDay: Int = 101): OrderCommand.PlaceOrder = OrderCommand.PlaceOrder(
    OrderId(BigInt(orderId)),
    CustomerId(BigInt(5)),
    product,
    Quantity(BigInt(quantity)),
    DestinationId(BigInt(9)),
    DeliveryDate(Day(BigInt(deliveryDay)))
  )

  /** 現在日（仮定 A-41：殻が持ち、値で渡す）。 */
  val today: Day = Day(BigInt(50))

  def delivery(day: Int): DeliveryDate = DeliveryDate(Day(BigInt(day)))

  def newHandler(store: EventStore): CommandHandler = new CommandHandler(store, catalog)

  def freshStore: EventStore = InMemoryEventStore.create.unsafeRunSync()

  /** 在庫ストリームの引当済の合計。 */
  def reservedTotal(store: EventStore): BigInt =
    val (_, events) = store.load(StreamId.stock(item)).unsafeRunSync()
    val stock       = events.foldLeft(bouquet.inventory.Stock(stainless.collection.List[Lot]())) {
      case (s, StoredEvent.StockEv(e)) => bouquet.inventory.InventoryDecider.evolve(s, e)
      case (s, _)                      => s
    }
    stock.lots.toScala.map(_.reserved).sum

  /** 在庫ストリームに書かれた StockAllocated の数。同じ在庫に対して 2 つ以上あれば、二重に引き当てると判断されている。 */
  def allocationEvents(store: EventStore): Int = store.load(StreamId.stock(item)).unsafeRunSync()._2.count {
    case StoredEvent.StockEv(_: bouquet.inventory.InventoryEvent.StockAllocated) => true
    case _                                                                       => false
  }

  /** load を n 回そろうまで待たせる。判断のもとにする読み取りを、全員が済ませてから追記に進ませる（競合の再現用）。 */
  final class GatedStore(inner: EventStore, gated: StreamId, latch: CountDownLatch[IO]) extends EventStore:
    def load(stream: StreamId): IO[(Int, List[StoredEvent])]                               =
      if stream == gated then inner.load(stream).flatTap(_ => latch.release *> latch.await) else inner.load(stream)
    def processed(commandId: CommandId): IO[Boolean]                                       = inner.processed(commandId)
    def append(commandId: CommandId, appends: List[Append]): IO[Either[AppendError, Unit]] =
      inner.append(commandId, appends)

  // article:begin naive-store
  /** 排他の無い仮実装（期待バージョンを見ずに、そのまま追記する）。排他が無いと二重引当が起きることを示す。 */
  final class NaiveStore(ref: Ref[IO, Map[StreamId, Vector[StoredEvent]]]) extends EventStore:
    def load(stream: StreamId): IO[(Int, List[StoredEvent])]                               =
      ref.get.map(_.getOrElse(stream, Vector.empty)).map(es => (es.size, es.toList))
    def processed(commandId: CommandId): IO[Boolean]                                       = IO.pure(false)
    def append(commandId: CommandId, appends: List[Append]): IO[Either[AppendError, Unit]] = ref.update(m =>
      appends.foldLeft(m)((acc, a) => acc.updated(a.stream, acc.getOrElse(a.stream, Vector.empty) ++ a.events))
    )
      .as(Right(()))

  // article:end naive-store
  object NaiveStore:
    def create: IO[NaiveStore] = Ref.of[IO, Map[StreamId, Vector[StoredEvent]]](Map.empty).map(new NaiveStore(_))

  /** いつも競合を返し、追記を試みた回数を数える（再試行の回数の確認用）。 */
  final class CountingConflictStore(counter: Ref[IO, Int]) extends EventStore:
    def load(stream: StreamId): IO[(Int, List[StoredEvent])]                               = IO.pure((0, Nil))
    def processed(commandId: CommandId): IO[Boolean]                                       = IO.pure(false)
    def append(commandId: CommandId, appends: List[Append]): IO[Either[AppendError, Unit]] =
      counter.update(_ + 1).as(Left(AppendError.VersionConflict(
        appends.head.stream,
        appends.head.expected,
        appends.head.expected + 1
      )))

  /** いつも競合を返す（再試行の上限の確認用）。 */
  object AlwaysConflictStore extends EventStore:
    def load(stream: StreamId): IO[(Int, List[StoredEvent])]                               = IO.pure((0, Nil))
    def processed(commandId: CommandId): IO[Boolean]                                       = IO.pure(false)
    def append(commandId: CommandId, appends: List[Append]): IO[Either[AppendError, Unit]] =
      IO.pure(Left(AppendError.VersionConflict(appends.head.stream, appends.head.expected, appends.head.expected + 1)))
