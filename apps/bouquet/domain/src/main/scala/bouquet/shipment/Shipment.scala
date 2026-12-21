package bouquet.shipment

import bouquet.order.*
import bouquet.product.*
import stainless.collection.*
import stainless.lang.*

/** 出荷を拒否する理由。 */
sealed trait ShipmentError
object ShipmentError:
  case class ProductMismatch(order: ProductId, composition: ProductId) extends ShipmentError

/** unit-shipment：出荷対象の抽出と、結束に使う単品の消費（BR-03、仮定 A-32）。
  *
  * 在庫の状態は触らない。消費を在庫に反映する形は ADR 0008 に書く。
  */
object Shipment:

  /** 出荷日が当日の受注（BR-03：結束は出荷日当日に行う）。呼び出し側は、受注済の受注だけを渡す。 */
  def shippableOn(orders: List[Order], day: Day): List[Order] = {
    orders match
      case Nil()      => Nil[Order]()
      case Cons(h, t) => if h.shipDate.day == day then Cons(h, shippableOn(t, day)) else shippableOn(t, day)
  }.ensuring(res => res.size <= orders.size && allShipOn(res, day))

  def allShipOn(orders: List[Order], day: Day): Boolean = {
    orders match
      case Nil()      => true
      case Cons(h, t) => h.shipDate.day == day && allShipOn(t, day)
  }

  /** 出荷で使う単品ごとの数量（商品構成の数量 × 受注の数量）。商品構成は受注の商品のものを渡す。 */
  def consumption(order: Order, composition: Composition): List[CompositionLine] = {
    require(order.product == composition.product)
    Composition.requiredItems(composition, order.quantity)
  }.ensuring(res =>
    res.size == composition.lines.size &&
      Composition.totalQuantity(res) == Composition.totalQuantity(composition.lines) * order.quantity.value
  )

  /** 商品が合わない構成を渡されたときは拒否する版。 */
  def consumptionFor(order: Order, composition: Composition): Either[ShipmentError, List[CompositionLine]] =
    if order.product == composition.product then Right(consumption(order, composition))
    else Left(ShipmentError.ProductMismatch(order.product, composition.product))
