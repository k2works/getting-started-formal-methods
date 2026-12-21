package bouquet.inventory

import stainless.collection.*
import stainless.lang.*

import bouquet.order.{Day, OrderId}
import bouquet.product.Quantity

/** 単品ごとの在庫。ロットの列。 */
final case class Stock(lots: List[Lot])

sealed trait InventoryCommand
object InventoryCommand:
  /** 入荷済のロットを在庫に加える（入荷の登録そのものは unit-purchase）。 */
  final case class ReceiveLot(lot: Lot) extends InventoryCommand

  /** 出荷日に使えるロットから quantity を引き当てる。 */
  final case class Allocate(orderId: OrderId, shipDate: Day, quantity: Quantity) extends InventoryCommand

  /** 届け日変更：引当済を利用可能へ戻す。picks は、その受注の現在の引当（呼び出し側が履歴から求める）。 */
  final case class Release(orderId: OrderId, picks: List[Pick]) extends InventoryCommand

  /** 出荷：引当済を消費する（在庫から出ていく）。 */
  final case class Consume(orderId: OrderId, picks: List[Pick]) extends InventoryCommand

sealed trait InventoryEvent
object InventoryEvent:
  final case class LotReceived(lot: Lot)                                              extends InventoryEvent
  final case class StockAllocated(orderId: OrderId, shipDate: Day, picks: List[Pick]) extends InventoryEvent
  final case class StockReleased(orderId: OrderId, picks: List[Pick])                  extends InventoryEvent
  final case class StockConsumed(orderId: OrderId, picks: List[Pick])                  extends InventoryEvent

sealed trait InventoryError
object InventoryError:
  final case class DuplicateLot(lot: LotId) extends InventoryError

  /** short は不足している数量（要求 − 出荷日に使える利用可能数量）。 */
  final case class InsufficientStock(orderId: OrderId, shipDate: Day, short: BigInt) extends InventoryError
