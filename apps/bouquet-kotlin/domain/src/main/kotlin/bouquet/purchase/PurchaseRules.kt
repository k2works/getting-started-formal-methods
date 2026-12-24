package bouquet.purchase

import bouquet.order.Day
import bouquet.product.LeadTimeDays
import bouquet.product.PurchaseUnit
import bouquet.product.Quantity

/** 発注の検査の述語（INV-04・05）。 */
object PurchaseRules {
    // article:begin is-multiple
    /** INV-04: 数量は購入単位の倍数。 */
    fun isMultiple(quantity: Quantity, unit: PurchaseUnit): Boolean = quantity.value % unit.value == 0L
    // article:end is-multiple

    // article:begin meets-lead-time
    /**
     * INV-05: 入荷予定日は発注日 + リードタイム以降。
     * `orderedOn + leadTime` は `Long` を超えうるので、足さずに、`expectedOn - leadTime` と比べる。
     * `expectedOn` が `Day.MIN + leadTime` より小さければ、引くと下の端を越えるので、先に偽を返す。
     */
    fun meetsLeadTime(orderedOn: Day, expectedOn: Day, leadTime: LeadTimeDays): Boolean =
        expectedOn.value >= Day.MIN + leadTime.value && expectedOn.value - leadTime.value >= orderedOn.value
    // article:end meets-lead-time

    /** 発注日 + リードタイム（入荷予定日の最短）。`Long` を超えるなら null。 */
    fun earliestExpected(orderedOn: Day, leadTime: LeadTimeDays): Day? =
        if (orderedOn.value >= 0 && leadTime.value > Long.MAX_VALUE - orderedOn.value) null
        else Day(orderedOn.value + leadTime.value)
}
