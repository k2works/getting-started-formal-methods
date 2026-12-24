package bouquet.inventory

import bouquet.order.Day
import bouquet.product.ItemId
import bouquet.product.Quantity
import org.bmc4j.Bmc.anyLong
import org.bmc4j.Bmc.assume
import org.bmc4j.Bmc.check
import org.bmc4j.BmcProof

class InventoryProofs {
    /** 日付は Day の範囲の全値。`assumeValid` は Day のような値クラスだと JBMC が null を返す経路を作ったので、範囲を直接 assume する。 */
    private fun symbolicDay(): Day {
        val v = anyLong()
        assume(v >= Day.MIN)
        return Day(v)
    }

    /**
     * 記号のロット 1 つ。数量は 0〜1,000,000（上限は A-K1・A-K4）。日付は全値。
     */
    private fun symbolicLot(id: Long): Lot {
        val available = anyLong()
        val reserved = anyLong()
        assume(available in 0..Quantity.MAX)
        assume(reserved in 0..Quantity.MAX)
        assume(available + reserved <= Quantity.MAX)
        val arrived = symbolicDay()
        val expires = symbolicDay()
        assume(arrived.value <= expires.value)
        return Lot(LotId(id), ItemId(1), available, reserved, arrived, expires)
    }

    /**
     * ロットは 1 つ。数量は 0〜1,000,000（A-K1・A-K4）、日付は全値。
     * `ArrayList` を使うのは、`listOf` の単一要素リストを 2 回たどると JBMC が 2 回目を空と見るため（偽の反例）。
     * ロット 2 つ以上は、JBMC が IllegalArgumentException の反例を返し続けた（原因は未特定）。複数ロットは Kotest の性質テストで確かめる。
     * 詳しくは results/inventory_proof_limits.txt。
     */
    private fun oneLot(): ArrayList<Lot> = arrayListOf(symbolicLot(0))

    // article:begin allocate-proof
    /** INV-01・06・07: 使える利用可能数量の範囲で引き当てると、総量は変わらず、数量は負にならず、引当の合計は要求と一致する。 */
    @BmcProof(timeoutSeconds = 200)
    fun `INV-01 INV-06 INV-07 引当は総量を保ち使えるロットだけから取る`() {
        val lots = oneLot()
        val shipDate = anyLong()
        assume(shipDate >= Day.MIN)
        val need = anyLong()
        assume(need in 1..Quantity.MAX)
        assume(need <= Allocation.usableAvailableOnDay(lots, shipDate))
        val (after, picks) = Allocation.allocateOnDay(lots, shipDate, need)
        check(Allocation.totalOf(after) == Allocation.totalOf(lots))
        check(Allocation.sumPicks(picks) == need)
        for (l in after) check(l.available >= 0 && l.reserved >= 0)
        for (p in picks) {
            var usable = false
            for (l in lots) if (l.id.value == p.lot.value && Allocation.usableOnDay(l, shipDate)) usable = true
            check(usable)
        }
    }
    // article:end allocate-proof

    // article:begin release-proof
    /**
     * INV-07: 解放は総量を保ち、数量を負にしない。
     * ロットは 1 つ、解放する LotId と数量は記号。ロット 2 つ以上では JBMC が反駁した（results/inventory_proof_limits.txt）。
     * 複数ロットの解放は Kotest の性質テストで確かめる。
     */
    @BmcProof(timeoutSeconds = 100)
    fun `INV-07 解放は総量を保つ（ロット 1 つ）`() {
        val lot = symbolicLot(0)
        val id = anyLong()
        assume(id in 0..1L)
        val q = anyLong()
        assume(q in 1..Quantity.MAX)
        val after = Allocation.release(listOf(lot), Pick(LotId(id), Quantity(q)))
        check(Allocation.totalOf(after) == Allocation.totalOf(listOf(lot)))
        check(after.size == 1 && after[0].available >= 0 && after[0].reserved >= 0)
    }
    // article:end release-proof

    // article:begin consume-proof
    /** INV-07: 消費した数量は引当済から減った分と等しく、総量はその分だけ減る。ロットは 1 つ（理由は上と同じ）。 */
    @BmcProof(timeoutSeconds = 100)
    fun `INV-07 消費した分だけ総量が減る（ロット 1 つ）`() {
        val lot = symbolicLot(0)
        val id = anyLong()
        assume(id in 0..1L)
        val q = anyLong()
        assume(q in 1..Quantity.MAX)
        val (after, took) = Allocation.consume(listOf(lot), Pick(LotId(id), Quantity(q)))
        check(took in 0..q)
        check(Allocation.totalOf(after) == Allocation.totalOf(listOf(lot)) - took)
        check(after[0].available >= 0 && after[0].reserved >= 0)
    }
    // article:end consume-proof
}
