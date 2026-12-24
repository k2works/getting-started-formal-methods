package bouquet.purchase

import arrow.core.Either
import bouquet.order.Day
import bouquet.product.Item
import bouquet.product.ItemId
import bouquet.product.LeadTimeDays
import bouquet.product.PurchaseUnit
import bouquet.product.Quantity
import bouquet.product.ShelfLifeDays
import bouquet.product.SupplierId
import bouquet.purchase.PurchaseCommand.PlaceOrder
import org.bmc4j.Bmc.anyLong
import org.bmc4j.Bmc.assume
import org.bmc4j.Bmc.check
import org.bmc4j.BmcProof
import org.bmc4j.kotlin.assumeValid

class PurchaseProofs {
    /**
     * 発注の入力。数量・日付・リードタイムは全値（型の範囲）。購入単位は 1〜16 に区切る。
     * 剰余（%）を含む検査は、購入単位を 1,000,000 まで広げると 5 分でも終わらなかった（Bolt K-C の実測）。
     */
    private fun symbolicPlace(): PlaceOrder {
        val unit = assumeValid { PurchaseUnit(anyLong()) }
        assume(unit.value <= 16)
        val item = Item(
            ItemId(anyLong()), assumeValid { ShelfLifeDays(anyLong()) }, unit,
            assumeValid { LeadTimeDays(anyLong()) }, SupplierId(anyLong()),
        )
        return PlaceOrder(
            PurchaseOrderId(anyLong()), item, assumeValid { Quantity(anyLong()) },
            assumeValid { Day(anyLong()) }, assumeValid { Day(anyLong()) },
        )
    }

    // article:begin place-order-proof
    /** INV-04・05: 受理されるのは、数量が購入単位の倍数で、入荷予定日が発注日 + リードタイム以降のときだけ。 */
    @BmcProof(timeoutSeconds = 200)
    fun `INV-04 INV-05 受理されるのは両方を満たすときだけ`() {
        val c = symbolicPlace()
        val result = PurchaseDecider.placeOrder(c)
        if (result is Either.Right) {
            val o = result.value
            check(o.quantity.value % o.unit.value == 0L)
            check(o.expectedOn.value >= o.orderedOn.value)
            check(PurchaseRules.meetsLeadTime(o.orderedOn, o.expectedOn, o.leadTime))
            check(o.status == PurchaseStatus.Ordered)
        }
    }
    // article:end place-order-proof

    // article:begin place-order-complete-proof
    /** 過剰に拒否しない: 両方を満たすなら、必ず受理される。 */
    @BmcProof(timeoutSeconds = 200)
    fun `INV-04 INV-05 両方を満たすなら必ず受理される`() {
        val c = symbolicPlace()
        val ok = c.quantity.value % c.item.purchaseUnit.value == 0L &&
            PurchaseRules.meetsLeadTime(c.orderedOn, c.expectedOn, c.item.leadTime)
        if (ok) check(PurchaseDecider.placeOrder(c).isRight())
    }
    // article:end place-order-complete-proof

    // article:begin lead-time-proof
    /**
     * INV-05（桁あふれしない）: 判定は、足し算と同じ意味になる。入荷予定日が、発注日 + リードタイム以降のとき、
     * かつそのときだけ真。差が `Long` に収まる範囲（発注日が 0 以上）で、足し算の式と一致することを確かめる。
     */
    @BmcProof(timeoutSeconds = 200)
    fun `INV-05 リードタイムの判定は足し算と同じ意味`() {
        val ordered = assumeValid { Day(anyLong()) }
        val expected = assumeValid { Day(anyLong()) }
        val lead = assumeValid { LeadTimeDays(anyLong()) }
        assume(ordered.value in 0..1_000_000_000_000L)
        assume(lead.value <= 1_000_000_000_000L)
        check(PurchaseRules.meetsLeadTime(ordered, expected, lead) == (expected.value >= ordered.value + lead.value))
    }
    // article:end lead-time-proof
}
