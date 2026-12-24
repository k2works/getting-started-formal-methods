package bouquet.inventory

import bouquet.order.Day
import bouquet.product.ShelfLifeDays
import bouquet.purchase.PurchaseOrder
import bouquet.purchase.PurchaseStatus

/** 発注（unit-purchase）と在庫（unit-inventory）をつなぐ。契約は Unit 間で値を渡すだけにして、お互いの型を変えない。 */
object PurchaseBridge {
    /** 発注済（まだ入荷していない）発注から、入荷予定を求める。INV-12 の入荷予定。 */
    fun incomingOf(orders: List<PurchaseOrder>): List<Incoming> =
        orders.filter { it.status is PurchaseStatus.Ordered }.map { Incoming(it.expectedOn, it.quantity) }

    /**
     * 入荷した発注から、在庫のロットを作る。品質維持期限は入荷日 + 日持ち日数。
     * 日が [Long] の範囲を超えるときは、ロットを作れないので null。
     */
    fun lotOf(order: PurchaseOrder, arrivedOn: Day, lotId: LotId, shelfLife: ShelfLifeDays): Lot? {
        if (arrivedOn.value > Long.MAX_VALUE - shelfLife.value) return null
        return Lot(lotId, order.item, order.quantity.value, 0L, arrivedOn, Day(arrivedOn.value + shelfLife.value))
    }
}
