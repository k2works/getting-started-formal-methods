package bouquet.inventory

import stainless.lang.*

import bouquet.order.Day
import bouquet.product.{ItemId, Quantity}

final case class LotId(value: BigInt)

// article:begin lot
/** ロット：同じ入荷で入った単品の数量のまとまり。
  *
  * INV-01: 数量（利用可能・引当済）は負にならない。入荷日は品質維持期限を超えない。
  */
final case class Lot(id: LotId, item: ItemId, available: BigInt, reserved: BigInt, arrivedOn: Day, expiresOn: Day):
  require(available >= 0 && reserved >= 0 && arrivedOn.value <= expiresOn.value)
// article:end lot

/** どのロットから何個引き当てたか。 */
final case class Pick(lot: LotId, quantity: Quantity)
