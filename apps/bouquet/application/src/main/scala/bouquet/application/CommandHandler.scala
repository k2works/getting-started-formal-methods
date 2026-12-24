package bouquet.application

import bouquet.application.StoredEvent.*
import bouquet.inventory.*
import bouquet.order.*
import bouquet.product.*
import cats.effect.IO
import cats.syntax.traverse.*
import stainless.collection.List as SList
import stainless.lang.Either as SEither
import stainless.lang.Left as SLeft
import stainless.lang.Right as SRight

/** コマンドハンドラ：読む → 判断（Decider）→ 追記 → 競合なら再試行。業務ルールは Decider にだけある。
  *
  * 受注と単品ごとの在庫は別ストリームで、1 回の判断で変わる分を 1 回の append にまとめる（ADR 0009）。
  * 仮定 A-45：商品構成は呼び出し側が catalog として渡す。仮定 A-41：現在日は呼び出し側が値で渡す。
  */
final class CommandHandler(
    store: EventStore,
    catalog: Map[ProductId, Composition],
    maxRetries: Int = 3,
    maxDeliveryChanges: Int = 3
):

  type Result = Either[AppError, Unit]

  /** 単品 1 つ分の読み取り結果：構成の行、ストリームのバージョン、イベント、復元した在庫。 */
  private final case class Loaded(line: CompositionLine, version: Int, events: List[StoredEvent], stock: Stock)

  // ---- 公開するコマンド ----

  def receiveLot(commandId: CommandId, lot: Lot): IO[Result] = retrying(commandId) {
    loadStock(lot.item).flatMap { case (version, _, stock) =>
      val plan = fromDecider(
        InventoryDecider.decide(stock, InventoryCommand.ReceiveLot(lot)),
        AppError.StockRejected(_)
      )(StockEv(_))
        .map(es => List(Append(StreamId.stock(lot.item), version, es)))
      run(commandId, plan)
    }
  }

  def placeOrder(commandId: CommandId, command: OrderCommand.PlaceOrder): IO[Result] = retrying(commandId) {
    catalog.get(command.product) match
      case None              => IO.pure(Left(AppError.UnknownProduct(command.product)))
      case Some(composition) =>
        val lines = Composition.requiredItems(composition, command.quantity).toScala
        for
          loaded <- loadOrder(command.orderId)
          stocks <- loadStocks(lines)
          result <- run(commandId, planPlace(command, loaded, stocks))
        yield result
  }

  /** 出荷：受注を出荷済にし、引当済を消費する（在庫から出ていく）。 */
  def ship(commandId: CommandId, orderId: OrderId): IO[Result] = retrying(commandId) {
    loadOrder(orderId).flatMap { case (version, _, state) =>
      val shipped =
        fromDecider(OrderDecider.decide(state, OrderCommand.Ship(orderId)), AppError.OrderRejected(_))(OrderEv(_))
      state match
        case OrderState.Placed(order) => withComposition(order.product, order.quantity) { lines =>
            loadStocks(lines).flatMap { stocks =>
              val plan =
                for
                  orderEvents <- shipped
                  consumes    <- stocks.traverse(l => consumeAppend(l, orderId))
                yield Append(StreamId.order(orderId), version, orderEvents) :: consumes
              run(commandId, plan)
            }
          }
        case _                        => run(commandId, shipped.map(es => List(Append(StreamId.order(orderId), version, es))))
    }
  }

  /** 届け日変更。旧引当を解放してから、新しい出荷日で引き当て直す（INV-10 は同じ追記の中の期待バージョンで守る）。
    * 足りるか（stockEnough）は、在庫の Decider が引当を認めるかで導出する。現在日（A-30）と回数の上限（A-35）は殻で検査する。
    */
  def changeDeliveryDate(commandId: CommandId, orderId: OrderId, newDate: DeliveryDate, today: Day): IO[Result] =
    retrying(commandId) {
      loadOrder(orderId).flatMap { case (version, events, state) =>
        state match
          case OrderState.Placed(order) =>
            val newShip = Shipping.shipDate(newDate).day
            val changes = events.count { case OrderEv(_: OrderEvent.DeliveryDateChanged) => true; case _ => false }
            if changes >= maxDeliveryChanges then
              IO.pure(Left(AppError.ChangeLimitReached(orderId, maxDeliveryChanges)))
            else if newShip.value < today.value then IO.pure(Left(AppError.ShipDateInPast(orderId, newShip, today)))
            else
              withComposition(order.product, order.quantity) { lines =>
                loadStocks(lines).flatMap { stocks =>
                  val reallocations = stocks.traverse(l => reallocateAppend(l, orderId, newShip))
                  val command       = OrderCommand.ChangeDeliveryDate(orderId, newDate, reallocations.isRight)
                  val plan          =
                    for
                      orderEvents  <-
                        fromDecider(OrderDecider.decide(state, command), AppError.OrderRejected(_))(OrderEv(_))
                      stockAppends <- reallocations
                    yield Append(StreamId.order(orderId), version, orderEvents) :: stockAppends
                  run(commandId, plan)
                }
              }
          case _                        =>
            // 受注済でなければ、Decider が NotPlaced・AlreadyShipped などを返す（在庫は見ない）
            val plan = fromDecider(
              OrderDecider.decide(state, OrderCommand.ChangeDeliveryDate(orderId, newDate, false)),
              AppError.OrderRejected(_)
            )(OrderEv(_)).map(es => List(Append(StreamId.order(orderId), version, es)))
            run(commandId, plan)
      }
    }

  // ---- 計画（純粋）----

  private def planPlace(
      command: OrderCommand.PlaceOrder,
      loaded: (Int, List[StoredEvent], OrderState),
      stocks: List[Loaded]
  ): Either[AppError, List[Append]] =
    val shipDay = Shipping.shipDate(command.deliveryDate).day
    for
      orderEvents <- fromDecider(OrderDecider.decide(loaded._3, command), AppError.OrderRejected(_))(OrderEv(_))
      allocations <- stocks.traverse(l => allocateAppend(l, l.stock, command.orderId, shipDay, Nil))
    yield Append(StreamId.order(command.orderId), loaded._1, orderEvents) :: allocations

  /** 在庫に引当を決める。before は、この判断の前に決めたイベント（解放）で、同じ追記にまとめる。 */
  private def allocateAppend(
      l: Loaded,
      stock: Stock,
      orderId: OrderId,
      shipDay: Day,
      before: List[StoredEvent]
  ): Either[AppError, Append] = fromDecider(
    InventoryDecider.decide(stock, InventoryCommand.Allocate(orderId, shipDay, l.line.quantity)),
    AppError.StockRejected(_)
  )(StockEv(_)).map(es => Append(StreamId.stock(l.line.item), l.version, before ++ es))

  /** 旧引当を解放した在庫に対して、新しい出荷日で引き当てる。 */
  private def reallocateAppend(l: Loaded, orderId: OrderId, shipDay: Day): Either[AppError, Append] =
    val picks    = ActivePicks.of(l.events, orderId)
    val release  =
      if picks.isEmpty then Nil else List[StoredEvent](StockEv(InventoryEvent.StockReleased(orderId, SList(picks*))))
    val released = Projections.foldStock(l.stock, release)
    allocateAppend(l, released, orderId, shipDay, release)

  private def consumeAppend(l: Loaded, orderId: OrderId): Either[AppError, Append] =
    val picks = ActivePicks.of(l.events, orderId)
    if picks.isEmpty then Right(Append(StreamId.stock(l.line.item), l.version, Nil))
    else
      fromDecider(
        InventoryDecider.decide(l.stock, InventoryCommand.Consume(orderId, SList(picks*))),
        AppError.StockRejected(_)
      )(StockEv(_)).map(es => Append(StreamId.stock(l.line.item), l.version, es))

  // ---- 内部 ----

  /** 処理済なら Duplicate。競合のときだけ、上限まで最初から読み直して再試行する。 */
  // article:begin retrying
  private def retrying(commandId: CommandId)(attempt: => IO[Result]): IO[Result] =
    def go(left: Int): IO[Result] =
      // 処理済の commandId は判断し直さない（INV-14）。追記の側でも検査しているので、すれ違っても二重にはならない
      store.processed(commandId).flatMap(done =>
        if done then IO.pure(Left(AppError.Duplicate(commandId))) else attempt
      ).flatMap {
        case Left(AppError.Conflict(_)) if left > 0 => go(left - 1)
        case other                                  => IO.pure(other)
      }
    go(maxRetries)

  // article:end retrying
  private def run(commandId: CommandId, plan: Either[AppError, List[Append]]): IO[Result] = plan match
    case Left(error)    => IO.pure(Left(error))
    case Right(appends) => store.append(commandId, appends).map {
        case Right(())                              => Right(())
        case Left(c: AppendError.VersionConflict)   => Left(AppError.Conflict(c))
        case Left(AppendError.DuplicateCommand(id)) => Left(AppError.Duplicate(id))
      }

  private def withComposition(product: ProductId, quantity: Quantity)(
      f: List[CompositionLine] => IO[Result]
  ): IO[Result] = catalog.get(product) match
    case None              => IO.pure(Left(AppError.UnknownProduct(product)))
    case Some(composition) => f(Composition.requiredItems(composition, quantity).toScala)

  private def loadOrder(id: OrderId): IO[(Int, List[StoredEvent], OrderState)] =
    store.load(StreamId.order(id)).map { case (version, events) => (version, events, Projections.order(events)) }

  private def loadStock(item: ItemId): IO[(Int, List[StoredEvent], Stock)] =
    store.load(StreamId.stock(item)).map { case (version, events) => (version, events, Projections.stock(events)) }

  private def loadStocks(lines: List[CompositionLine]): IO[List[Loaded]] =
    lines.traverse(line => loadStock(line.item).map { case (v, es, s) => Loaded(line, v, es, s) })

  /** Stainless の Either・List を Scala のものへ（ADR 0002 の境界）。イベントは StoredEvent に包む。 */
  private def fromDecider[E, A](result: SEither[E, SList[A]], wrap: E => AppError)(
      toStored: A => StoredEvent
  ): Either[AppError, List[StoredEvent]] = result match
    case SLeft(e)   => Left(wrap(e))
    case SRight(es) => Right(es.toScala.map(toStored))

/** 受注の現在の引当：在庫ストリームの履歴から、その受注の最後の引当で、まだ解放も消費もされていないもの。 */
object ActivePicks:
  def of(events: List[StoredEvent], orderId: OrderId): List[Pick] = events.foldLeft(List.empty[Pick]) {
    case (_, StockEv(InventoryEvent.StockAllocated(id, _, picks))) if id == orderId => picks.toScala
    case (_, StockEv(InventoryEvent.StockReleased(id, _))) if id == orderId         => Nil
    case (_, StockEv(InventoryEvent.StockConsumed(id, _))) if id == orderId         => Nil
    case (current, _)                                                               => current
  }
