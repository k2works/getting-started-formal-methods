package bouquet.application

import bouquet.application.StoredEvent.*
import bouquet.inventory.*
import bouquet.order.*
import bouquet.product.ItemId
import cats.effect.{IO, Ref, Resource}
import cats.syntax.traverse.*
import fs2.Stream
import scala.concurrent.duration.FiniteDuration
import stainless.collection.List as SList

/** イベント列から状態を復元する純粋な畳み込み（INV-13）。コマンドハンドラと Read Model が同じものを使う。 */
object Projections:

  def foldOrder(start: OrderState, events: List[StoredEvent]): OrderState = events.foldLeft(start) {
    case (s, OrderEv(e)) => OrderDecider.evolve(s, e)
    case (s, _)          => s
  }

  def foldStock(start: Stock, events: List[StoredEvent]): Stock = events.foldLeft(start) {
    case (s, StockEv(e)) => InventoryDecider.evolve(s, e)
    case (s, _)          => s
  }

  def order(events: List[StoredEvent]): OrderState = foldOrder(OrderState.Initial, events)

  def stock(events: List[StoredEvent]): Stock = foldStock(Stock(SList[Lot]()), events)

/** 問い合わせ用のビュー（CQRS の読み取り側）。書き込みの Decider とは別に、イベントから導出する。 */
final case class View(orders: Map[OrderId, OrderState], stocks: Map[ItemId, Stock]):

  def stock(item: ItemId): Stock = stocks.getOrElse(item, Stock(SList[Lot]()))

  /** 任意の日の予定在庫（INV-12）。入荷予定・出庫予定は発注・出荷をつなぐまで空（A-46）。 */
  def projectedStock(item: ItemId, day: Day): BigInt =
    Projection.projectedStock(stock(item), SList[Incoming](), SList[Outgoing](), day)

object ReadModel:

  /** ストアから、指定した受注・単品のビューを作る。 */
  def build(store: EventStore, orderIds: List[OrderId], items: List[ItemId]): IO[View] =
    for
      orders <-
        orderIds.traverse(id => store.load(StreamId.order(id)).map { case (_, es) => id -> Projections.order(es) })
      stocks <- items.traverse(i => store.load(StreamId.stock(i)).map { case (_, es) => i -> Projections.stock(es) })
    yield View(orders.toMap, stocks.toMap)

  /** ビューを一定間隔で作り直し、変わったときだけ流す（購読の殻。fs2 の Stream）。 */
  def updates(
      store: EventStore,
      orderIds: List[OrderId],
      items: List[ItemId],
      every: FiniteDuration
  ): Stream[IO, View] = Stream.repeatEval(build(store, orderIds, items)).meteredStartImmediately(every).changes(using
    cats.kernel.Eq.fromUniversalEquals[View]
  )

  /** 購読の殻：Resource を開いている間だけ、バックグラウンドでビューを更新する。閉じると更新を止める（fiber を取り消す）。 */
  def follow(
      store: EventStore,
      orderIds: List[OrderId],
      items: List[ItemId],
      every: FiniteDuration
  ): Resource[IO, Ref[IO, View]] =
    for
      initial <- Resource.eval(build(store, orderIds, items))
      ref     <- Resource.eval(Ref.of[IO, View](initial))
      _       <- updates(store, orderIds, items, every).evalMap(ref.set).compile.drain.background
    yield ref
