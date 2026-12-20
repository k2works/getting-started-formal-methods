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
  final case class ReceiveLot(lot: Lot)                                         extends InventoryCommand
  /** 出荷日に使えるロットから quantity を引き当てる。 */
  final case class Allocate(orderId: OrderId, shipDate: Day, quantity: Quantity) extends InventoryCommand

sealed trait InventoryEvent
object InventoryEvent:
  final case class LotReceived(lot: Lot)                                       extends InventoryEvent
  final case class StockAllocated(orderId: OrderId, shipDate: Day, picks: List[Pick]) extends InventoryEvent

sealed trait InventoryError
object InventoryError:
  final case class DuplicateLot(lot: LotId)                                   extends InventoryError
  /** short は不足している数量（要求 − 出荷日に使える利用可能数量）。 */
  final case class InsufficientStock(orderId: OrderId, shipDate: Day, short: BigInt) extends InventoryError
