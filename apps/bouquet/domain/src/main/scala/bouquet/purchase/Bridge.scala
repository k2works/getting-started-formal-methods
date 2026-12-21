package bouquet.purchase

import stainless.collection.*
import stainless.lang.*

import bouquet.inventory.{Incoming, Lot, LotId}
import bouquet.order.Day
import bouquet.product.ShelfLifeDays

/** unit-purchase から unit-inventory への受け渡し（値の変換だけで、在庫の状態は触らない）。 */
object Bridge:

  /** 入荷予定：状態が `Ordered` の発注だけ（入荷済は在庫のロットになるので二重に数えない）。 */
  def incomingOf(orders: List[PurchaseOrder]): List[Incoming] = {
    orders match
      case Nil()      => Nil[Incoming]()
      case Cons(h, t) => h.status match
          case PurchaseStatus.Ordered     => Cons(Incoming(h.expectedOn, h.quantity), incomingOf(t))
          case PurchaseStatus.Received(_) => incomingOf(t)
  }

  /** `Ordered` の発注数量の合計。 */
  def orderedTotal(orders: List[PurchaseOrder]): BigInt = {
    orders match
      case Nil()      => BigInt(0)
      case Cons(h, t) => (if h.status == PurchaseStatus.Ordered then h.quantity.value else BigInt(0)) + orderedTotal(t)
  }.ensuring(_ >= 0)

  /** 入荷予定の数量の合計。 */
  def incomingTotal(incoming: List[Incoming]): BigInt = {
    incoming match
      case Nil()      => BigInt(0)
      case Cons(h, t) => h.quantity.value + incomingTotal(t)
  }.ensuring(_ >= 0)

  /** 入荷予定は、`Ordered` の発注数量をそのまま写す（過不足なし）。 */
  def incomingPreservesTotal(orders: List[PurchaseOrder]): Unit = {
    orders match
      case Nil()      => ()
      case Cons(_, t) => incomingPreservesTotal(t)
  }.ensuring(_ => incomingTotal(incomingOf(orders)) == orderedTotal(orders))

  /** 入荷したロット：品質維持期限は入荷日 + 品質維持日数（A-13）。LotId は呼び出し側が採番する（A-26）。 */
  def lotOf(order: PurchaseOrder, arrivedOn: Day, lotId: LotId, shelfLife: ShelfLifeDays): Lot =
    Lot(lotId, order.item, order.quantity.value, BigInt(0), arrivedOn, Day(arrivedOn.value + shelfLife.value))
