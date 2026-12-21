package bouquet.application

import bouquet.application.StoredEvent.*
import bouquet.inventory.*
import bouquet.order.*
import bouquet.product.*
import cats.effect.IO
import cats.syntax.traverse.*
import stainless.lang.Either as SEither
import stainless.lang.Left as SLeft
import stainless.lang.Right as SRight

/** コマンドハンドラ：読む → 判断（Decider）→ 追記 → 競合なら再試行。業務ルールは Decider にだけある。
  *
  * 受注と単品ごとの在庫は別ストリームで、1 回の判断で変わる分を 1 回の append にまとめる（ADR 0009）。 仮定 A-44：届け日変更で旧引当を解放しない。 仮定 A-45：商品構成は呼び出し側が catalog
  * として渡す。
  */
final class CommandHandler(store: EventStore, catalog: Map[ProductId, Composition], maxRetries: Int = 3):

  type Result = Either[AppError, Unit]

  // ---- 公開するコマンド ----

  def receiveLot(commandId: CommandId, lot: Lot): IO[Result] =
    retrying(commandId) {
      loadStock(lot.item).flatMap { case (version, stock) =>
        val plan = fromDecider(InventoryDecider.decide(stock, InventoryCommand.ReceiveLot(lot)), AppError.StockRejected(_))(StockEv(_))
          .map(es => List(Append(StreamId.stock(lot.item), version, es)))
        run(commandId, plan)
      }
    }

  def placeOrder(commandId: CommandId, command: OrderCommand.PlaceOrder): IO[Result] =
    retrying(commandId) {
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

  def ship(commandId: CommandId, orderId: OrderId): IO[Result] =
    retrying(commandId) {
      loadOrder(orderId).flatMap { case (version, state) =>
        val plan = fromDecider(OrderDecider.decide(state, OrderCommand.Ship(orderId)), AppError.OrderRejected(_))(OrderEv(_))
          .map(es => List(Append(StreamId.order(orderId), version, es)))
        run(commandId, plan)
      }
    }

  /** 届け日変更。変更後の出荷日に足りるか（stockEnough）は、在庫の Decider が引当を認めるかで導出する。 */
  def changeDeliveryDate(commandId: CommandId, orderId: OrderId, newDate: DeliveryDate): IO[Result] =
    retrying(commandId) {
      loadOrder(orderId).flatMap { case (version, state) =>
        state match
          case OrderState.Placed(order) =>
            catalog.get(order.product) match
              case None              => IO.pure(Left(AppError.UnknownProduct(order.product)))
              case Some(composition) =>
                val lines = Composition.requiredItems(composition, order.quantity).toScala
                loadStocks(lines).flatMap { stocks =>
                  val allocations = allocateAll(stocks, orderId, Shipping.shipDate(newDate).day)
                  val command     = OrderCommand.ChangeDeliveryDate(orderId, newDate, allocations.isRight)
                  val plan = for
                    orderEvents  <- fromDecider(OrderDecider.decide(state, command), AppError.OrderRejected(_))(OrderEv(_))
                    stockAppends <- allocations
                  yield Append(StreamId.order(orderId), version, orderEvents) :: stockAppends
                  run(commandId, plan)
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

  // ---- 内部 ----

  private def planPlace(
      command: OrderCommand.PlaceOrder,
      loaded: (Int, OrderState),
      stocks: List[(CompositionLine, Int, Stock)]
  ): Either[AppError, List[Append]] =
    val shipDay = Shipping.shipDate(command.deliveryDate).day
    for
      orderEvents <- fromDecider(OrderDecider.decide(loaded._2, command), AppError.OrderRejected(_))(OrderEv(_))
      allocations <- allocateAll(stocks, command.orderId, shipDay)
    yield Append(StreamId.order(command.orderId), loaded._1, orderEvents) :: allocations

  /** 処理済なら Duplicate。競合のときだけ、上限まで最初から読み直して再試行する。 */
  private def retrying(commandId: CommandId)(attempt: => IO[Result]): IO[Result] =
    def go(left: Int): IO[Result] =
      // 処理済の commandId は判断し直さない（INV-14）。追記の側でも検査しているので、すれ違っても二重にはならない
      store.processed(commandId).flatMap(done => if done then IO.pure(Left(AppError.Duplicate(commandId))) else attempt).flatMap {
        case Left(AppError.Conflict(_)) if left > 0 => go(left - 1)
        case other                                  => IO.pure(other)
      }
    go(maxRetries)

  private def run(commandId: CommandId, plan: Either[AppError, List[Append]]): IO[Result] =
    plan match
      case Left(error)    => IO.pure(Left(error))
      case Right(appends) =>
        store.append(commandId, appends).map {
          case Right(())                                       => Right(())
          case Left(c: AppendError.VersionConflict)            => Left(AppError.Conflict(c))
          case Left(AppendError.DuplicateCommand(id))          => Left(AppError.Duplicate(id))
        }

  private def loadOrder(id: OrderId): IO[(Int, OrderState)] =
    store.load(StreamId.order(id)).map { case (version, events) =>
      (version, events.foldLeft[OrderState](OrderState.Initial) {
        case (s, OrderEv(e)) => OrderDecider.evolve(s, e)
        case (s, _)          => s
      })
    }

  private def loadStock(item: ItemId): IO[(Int, Stock)] =
    store.load(StreamId.stock(item)).map { case (version, events) =>
      (version, events.foldLeft(Stock(stainless.collection.List[Lot]())) {
        case (s, StockEv(e)) => InventoryDecider.evolve(s, e)
        case (s, _)          => s
      })
    }

  private def loadStocks(lines: List[CompositionLine]): IO[List[(CompositionLine, Int, Stock)]] =
    lines.traverse(line => loadStock(line.item).map { case (v, s) => (line, v, s) })

  /** 必要な単品すべてを引き当てる。1 つでも足りなければ全体を拒否する。 */
  private def allocateAll(
      stocks: List[(CompositionLine, Int, Stock)],
      orderId: OrderId,
      shipDay: Day
  ): Either[AppError, List[Append]] =
    stocks.foldLeft[Either[AppError, List[Append]]](Right(Nil)) { case (acc, (line, version, stock)) =>
      for
        appends <- acc
        events  <- fromDecider(
                     InventoryDecider.decide(stock, InventoryCommand.Allocate(orderId, shipDay, line.quantity)),
                     AppError.StockRejected(_)
                   )(StockEv(_))
      yield appends :+ Append(StreamId.stock(line.item), version, events)
    }

  /** Stainless の Either・List を Scala のものへ（ADR 0002 の境界）。イベントは StoredEvent に包む。 */
  private def fromDecider[E, A](result: SEither[E, stainless.collection.List[A]], wrap: E => AppError)(
      toStored: A => StoredEvent
  ): Either[AppError, List[StoredEvent]] =
    result match
      case SLeft(e)   => Left(wrap(e))
      case SRight(es) => Right(es.toScala.map(toStored))
