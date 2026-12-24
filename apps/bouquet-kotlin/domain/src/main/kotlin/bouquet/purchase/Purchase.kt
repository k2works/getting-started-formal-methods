package bouquet.purchase

import bouquet.order.Day
import bouquet.product.ItemId
import bouquet.product.LeadTimeDays
import bouquet.product.PurchaseUnit
import bouquet.product.Quantity
import bouquet.product.SupplierId

@JvmInline value class PurchaseOrderId(val value: Long)

/** 発注の状態。要件定義の状態遷移どおり、発注済 → 入荷済 の 2 状態だけ。 */
sealed interface PurchaseStatus {
    data object Ordered : PurchaseStatus

    data class Received(val arrivedOn: Day) : PurchaseStatus
}

// article:begin purchase-order
/**
 * 発注。
 *
 * INV-04: 数量は購入単位の倍数（[Quantity] が正なので、正の倍数）。
 * INV-05: 入荷予定日は発注日 + リードタイム以降。
 * 発注時点の購入単位とリードタイムを持つので、不変条件は型の `require` で守る。
 */
data class PurchaseOrder(
    val id: PurchaseOrderId,
    val item: ItemId,
    val supplier: SupplierId,
    val quantity: Quantity,
    val unit: PurchaseUnit,
    val leadTime: LeadTimeDays,
    val orderedOn: Day,
    val expectedOn: Day,
    val status: PurchaseStatus,
) {
    init {
        require(PurchaseRules.isMultiple(quantity, unit) && PurchaseRules.meetsLeadTime(orderedOn, expectedOn, leadTime)) {
            "数量は購入単位の倍数で、入荷予定日は発注日 + リードタイム以降でなければなりません"
        }
    }
}
// article:end purchase-order
