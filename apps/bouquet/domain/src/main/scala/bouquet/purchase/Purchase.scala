package bouquet.purchase

import stainless.lang.*

import bouquet.order.Day
import bouquet.product.{ItemId, LeadTimeDays, PurchaseUnit, Quantity, SupplierId}

final case class PurchaseOrderId(value: BigInt)

/** 発注の状態。要件定義の状態遷移どおり、発注済 → 入荷済 の 2 状態だけ。 */
sealed trait PurchaseStatus
object PurchaseStatus:
  case object Ordered                 extends PurchaseStatus
  case class Received(arrivedOn: Day) extends PurchaseStatus

// article:begin purchase-order
/** 発注。
  *
  * INV-04: 数量は購入単位の倍数（Quantity が正なので、正の倍数）。
  * INV-05: 入荷予定日は発注日 + リードタイム以降。
  * 発注時点の購入単位とリードタイムを持つので、不変条件は型の `require` で守る（ADR 0005）。
  */
final case class PurchaseOrder(
    id: PurchaseOrderId,
    item: ItemId,
    supplier: SupplierId,
    quantity: Quantity,
    unit: PurchaseUnit,
    leadTime: LeadTimeDays,
    orderedOn: Day,
    expectedOn: Day,
    status: PurchaseStatus
):
  require(quantity.value % unit.value == 0 && expectedOn.value >= orderedOn.value + leadTime.value)
// article:end purchase-order
