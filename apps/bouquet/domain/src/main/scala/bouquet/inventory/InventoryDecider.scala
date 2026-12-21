package bouquet.inventory

import stainless.collection.*
import stainless.lang.*

import Allocation.*
import InventoryCommand.*
import InventoryError.*
import InventoryEvent.*

/** 在庫の Decider。
  *
  * evolve は全域関数（ADR 0004）：イベントが適用できない場合は状態を変えない。 INV-01・07 は、どんなイベントを渡しても守られる。
  */
object InventoryDecider:

  def decide(stock: Stock, command: InventoryCommand): Either[InventoryError, List[InventoryEvent]] = {
    command match
      case ReceiveLot(lot)                     =>
        if containsLot(stock.lots, lot.id) then Left(DuplicateLot(lot.id))
        else Right(List[InventoryEvent](LotReceived(lot)))
      case Allocate(orderId, shipDate, amount) =>
        val usable = usableAvailable(stock.lots, shipDate)
        if usable < amount.value then Left(InsufficientStock(orderId, shipDate, amount.value - usable))
        else
          Right(List[InventoryEvent](StockAllocated(
            orderId,
            shipDate,
            allocate(stock.lots, shipDate, amount.value)._2
          )))
      case Release(orderId, picks)             => Right(List[InventoryEvent](StockReleased(orderId, picks)))
      case Consume(orderId, picks)             => Right(List[InventoryEvent](StockConsumed(orderId, picks)))
  }

  def evolve(stock: Stock, event: InventoryEvent): Stock = {
    event match
      case LotReceived(lot)                   => if containsLot(stock.lots, lot.id) then stock else Stock(insertByExpiry(lot, stock.lots))
      case StockAllocated(_, shipDate, picks) => Stock(reservePicks(stock.lots, picks, shipDate))
      case StockReleased(_, picks)            => Stock(releasePicks(stock.lots, picks))
      case StockConsumed(_, picks)            => Stock(consumePicks(stock.lots, picks)._1)
  }

  /** 履歴の再生。証明とテストのためだけに置く。 */
  def replay(stock: Stock, events: List[InventoryEvent]): Stock = events match
    case Nil()      => stock
    case Cons(h, t) => replay(evolve(stock, h), t)
