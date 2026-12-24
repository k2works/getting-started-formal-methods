package bouquet.inventory

import bouquet.order.Day
import bouquet.product.Quantity

object Allocation {
    // article:begin usable-on
    /** 出荷日に使えるロットか（INV-06）。入荷済で、品質維持期限を過ぎていない。 */
    fun usableOn(lot: Lot, shipDate: Day): Boolean = usableOnDay(lot, shipDate.value)

    /**
     * 日を `Long` で受ける芯。bmc4j（JBMC）は、値クラス（Day）の引数を取る関数を呼ぶと、複数ロットでは
     * NullPointerException の偽の反例を返した（results/inventory_proof_limits.txt）。ループのある関数は、この `Long` の芯で証明する。
     */
    fun usableOnDay(lot: Lot, day: Long): Boolean = lot.arrivedOn.value <= day && day <= lot.expiresOn.value
    // article:end usable-on

    // article:begin total-of
    /** ロットの総量（利用可能 + 引当済）の合計。INV-07 の対象。 */
    fun totalOf(lots: List<Lot>): Long {
        var total = 0L
        for (l in lots) total += l.available + l.reserved
        return total
    }
    // article:end total-of

    /** 出荷日に使えるロットの利用可能数量の合計。 */
    fun usableAvailable(lots: List<Lot>, shipDate: Day): Long = usableAvailableOnDay(lots, shipDate.value)

    fun usableAvailableOnDay(lots: List<Lot>, day: Long): Long {
        var total = 0L
        for (l in lots) {
            if (l.arrivedOn.value <= day && day <= l.expiresOn.value) total += l.available
        }
        return total
    }

    fun unusable(lots: List<Lot>, shipDate: Day): List<Lot> = lots.filter { !usableOn(it, shipDate) }

    fun containsLot(lots: List<Lot>, id: LotId): Boolean = lots.any { it.id == id }

    /** 期限の早いロットが前に来るように挿入する（FEFO のための並び。順序は証明の前提にしない）。 */
    fun insertByExpiry(lot: Lot, lots: List<Lot>): List<Lot> {
        val out = ArrayList<Lot>(lots.size + 1)
        var inserted = false
        for (h in lots) {
            if (!inserted && lot.expiresOn.value <= h.expiresOn.value) {
                out.add(lot)
                inserted = true
            }
            out.add(h)
        }
        if (!inserted) out.add(lot)
        return out
    }

    // article:begin reserve
    /**
     * pick の分を、該当ロット（出荷日に使えるもの）の利用可能から引当済へ移す。
     * 足りなければ利用可能の範囲で移す（全域関数）。総量は変わらない。
     */
    fun reserve(lots: List<Lot>, pick: Pick, shipDate: Day): List<Lot> = reserveOn(lots, pick, shipDate.value)

    private fun reserveOn(lots: List<Lot>, pick: Pick, day: Long): List<Lot> {
        val out = ArrayList<Lot>(lots.size)
        var done = false
        for (l in lots) {
            if (!done && l.id.value == pick.lot.value && l.arrivedOn.value <= day && day <= l.expiresOn.value) {
                val take = if (pick.quantity.value <= l.available) pick.quantity.value else l.available
                out.add(Lot(l.id, l.item, l.available - take, l.reserved + take, l.arrivedOn, l.expiresOn))
                done = true
            } else {
                out.add(l)
            }
        }
        return out
    }
    // article:end reserve

    fun reservePicks(lots: List<Lot>, picks: List<Pick>, shipDate: Day): List<Lot> {
        var current = lots
        for (p in picks) current = reserve(current, p, shipDate)
        return current
    }

    /** pick の分を、該当ロットの引当済から利用可能へ戻す。引当済より多ければ引当済の範囲で戻す（全域関数）。総量は変わらない。 */
    fun release(lots: List<Lot>, pick: Pick): List<Lot> {
        val out = ArrayList<Lot>(lots.size)
        var done = false
        for (l in lots) {
            if (!done && l.id.value == pick.lot.value) {
                val back = if (pick.quantity.value <= l.reserved) pick.quantity.value else l.reserved
                out.add(Lot(l.id, l.item, l.available + back, l.reserved - back, l.arrivedOn, l.expiresOn))
                done = true
            } else {
                out.add(l)
            }
        }
        return out
    }

    fun releasePicks(lots: List<Lot>, picks: List<Pick>): List<Lot> {
        var current = lots
        for (p in picks) current = release(current, p)
        return current
    }

    /** pick の分を、該当ロットの引当済から消費する（在庫から出ていく）。消費した数量を返す。引当済の範囲で消費する（全域関数）。 */
    fun consume(lots: List<Lot>, pick: Pick): Pair<List<Lot>, Long> {
        val out = ArrayList<Lot>(lots.size)
        var took = 0L
        var done = false
        for (l in lots) {
            if (!done && l.id.value == pick.lot.value) {
                took = if (pick.quantity.value <= l.reserved) pick.quantity.value else l.reserved
                out.add(Lot(l.id, l.item, l.available, l.reserved - took, l.arrivedOn, l.expiresOn))
                done = true
            } else {
                out.add(l)
            }
        }
        return out to took
    }

    /** picks をすべて消費する。消費した数量の合計を返す。 */
    fun consumePicks(lots: List<Lot>, picks: List<Pick>): Pair<List<Lot>, Long> {
        var current = lots
        var total = 0L
        for (p in picks) {
            val (after, took) = consume(current, p)
            current = after
            total += took
        }
        return current to total
    }

    fun sumPicks(picks: List<Pick>): Long {
        var total = 0L
        for (p in picks) total += p.quantity.value
        return total
    }

    // article:begin allocate
    /** 先頭のロットから順に need 個を利用可能から引当済へ移す。 */
    fun allocate(lots: List<Lot>, shipDate: Day, need: Long): Pair<List<Lot>, List<Pick>> = allocateOnDay(lots, shipDate.value, need)

    fun allocateOnDay(lots: List<Lot>, day: Long, need: Long): Pair<List<Lot>, List<Pick>> {
        require(need >= 0 && need <= usableAvailableOnDay(lots, day)) { "要求数量が、使える利用可能数量を超えています" }
        val out = ArrayList<Lot>(lots.size)
        val picks = ArrayList<Pick>()
        var left = need
        for (l in lots) {
            if (!(l.arrivedOn.value <= day && day <= l.expiresOn.value) || l.available == 0L || left == 0L) {
                out.add(l)
            } else {
                val take = if (l.available >= left) left else l.available
                out.add(Lot(l.id, l.item, l.available - take, l.reserved + take, l.arrivedOn, l.expiresOn))
                picks.add(Pick(l.id, Quantity(take)))
                left -= take
            }
        }
        return out to picks
    }
    // article:end allocate
}
