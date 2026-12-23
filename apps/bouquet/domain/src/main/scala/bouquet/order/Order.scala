package bouquet.order

import bouquet.product.*
import stainless.lang.*

// 識別子。届け先の氏名・住所は持たない（ADR 0002：文字列は持たない）。
final case class OrderId(value: BigInt)
final case class CustomerId(value: BigInt)
final case class DestinationId(value: BigInt)

// article:begin order-type
/** 受注。
  *
  * BR-01（1 受注 = 1 届け先 = 1 商品）は、product・destination が 1 つずつの型で表す。 INV-02（出荷日は届け日の前日）は型の不変条件にする。 INV-03（注文数量は正）は
  * Quantity の型の不変条件で保たれる。
  */
final case class Order(
    id: OrderId,
    customer: CustomerId,
    product: ProductId,
    quantity: Quantity,
    destination: DestinationId,
    deliveryDate: DeliveryDate,
    shipDate: ShipDate
):
  require(shipDate.day.value + 1 == deliveryDate.day.value)
// article:end order-type

// article:begin order-state
/** 受注の状態。状態モデル：[*] → 受注済 → 出荷済。Initial は [*]（まだ受け付けていない）。 */
sealed trait OrderState
object OrderState:
  case object Initial              extends OrderState
  case class Placed(order: Order)  extends OrderState
  case class Shipped(order: Order) extends OrderState
// article:end order-state

sealed trait OrderCommand
object OrderCommand:
  // article:begin order-commands
  case class PlaceOrder(
      orderId: OrderId,
      customer: CustomerId,
      product: ProductId,
      quantity: Quantity,
      destination: DestinationId,
      deliveryDate: DeliveryDate
  ) extends OrderCommand
  case class Ship(orderId: OrderId) extends OrderCommand
  // article:end order-commands

  // article:begin change-delivery-date
  /** 届け日変更（BUC-04）。`stockEnough` は、変更後の出荷日に花材が足りるか（INV-11）。在庫の判定は、殻（`CommandHandler`）が、旧い
    * 引当を解放した在庫に対する `InventoryDecider` の引当の可否で行い、結果だけをここに渡す（ADR 0008）。
    */
  case class ChangeDeliveryDate(orderId: OrderId, newDate: DeliveryDate, stockEnough: Boolean) extends OrderCommand
  // article:end change-delivery-date

sealed trait OrderEvent
object OrderEvent:
  // article:begin order-events
  case class OrderPlaced(order: Order)                                                           extends OrderEvent
  case class OrderShipped(orderId: OrderId)                                                      extends OrderEvent
  // article:end order-events
  case class DeliveryDateChanged(orderId: OrderId, newDate: DeliveryDate, newShipDate: ShipDate) extends OrderEvent

// article:begin order-errors
/** コマンドを拒否する理由。 */
sealed trait OrderError
object OrderError:
  case class AlreadyPlaced(orderId: OrderId)                         extends OrderError
  case class NotPlaced(orderId: OrderId)                             extends OrderError
  case class AlreadyShipped(orderId: OrderId)                        extends OrderError
  case class OrderIdMismatch(expected: OrderId, actual: OrderId)     extends OrderError
  case class InsufficientStock(orderId: OrderId, shipDate: ShipDate) extends OrderError
// article:end order-errors
