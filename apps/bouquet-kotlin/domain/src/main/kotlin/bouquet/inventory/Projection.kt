package bouquet.inventory

import bouquet.order.Day
import bouquet.product.Quantity

/** 入荷予定（発注。unit-purchase が決める）。 */
data class Incoming(val day: Day, val quantity: Quantity)

/** 出庫予定（受注の出荷日と、商品構成から求めた単品の数量）。引当済の受注も含める（A-20）。 */
data class Outgoing(val day: Day, val quantity: Quantity)

/** 在庫推移：保存せず、在庫・入荷予定・出庫予定から導出する。INV-12。 */
object Projection {
    // article:begin planned-in
    /** day 以前に入荷予定日が来る数量。 */
    fun plannedIn(incoming: List<Incoming>, day: Day): Long = incoming.filter { it.day.value <= day.value }.sumOf { it.quantity.value }
    // article:end planned-in

    /** day 以前に出荷日が来る数量。 */
    fun plannedOut(outgoing: List<Outgoing>, day: Day): Long = outgoing.filter { it.day.value <= day.value }.sumOf { it.quantity.value }

    /** day までに品質維持期限を過ぎる在庫（期限の翌日に廃棄対象になる。引当済は出荷で使うので含めない。A-20）。 */
    fun plannedExpiry(lots: List<Lot>, day: Day): Long = lots.filter { it.expiresOn.value < day.value }.sumOf { it.available }

    // article:begin projected-stock
    /** 任意の日の予定在庫 = 現在の在庫 + 入荷予定 − 出庫予定 − 廃棄予定（INV-12）。負になりうる（A-19）。 */
    fun projectedStock(stock: Stock, incoming: List<Incoming>, outgoing: List<Outgoing>, day: Day): Long =
        Allocation.totalOf(stock.lots) + plannedIn(incoming, day) - plannedOut(outgoing, day) - plannedExpiry(stock.lots, day)
    // article:end projected-stock

    /** ちょうど day に入荷予定日が来る数量。 */
    fun arrivingOn(incoming: List<Incoming>, day: Day): Long = incoming.filter { it.day == day }.sumOf { it.quantity.value }

    /** ちょうど day に出荷日が来る数量。 */
    fun leavingOn(outgoing: List<Outgoing>, day: Day): Long = outgoing.filter { it.day == day }.sumOf { it.quantity.value }

    /** 品質維持期限が day の前日（翌日に廃棄対象になる）在庫。`day` は `Day.MIN` より大きいので、`day - 1` は溢れない。 */
    fun expiringAfter(lots: List<Lot>, day: Day): Long = lots.filter { it.expiresOn.value == day.value - 1 }.sumOf { it.available }
}
