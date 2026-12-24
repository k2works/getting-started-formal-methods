package bouquet.product

import org.bmc4j.Bmc.anyInt
import org.bmc4j.Bmc.anyLong
import org.bmc4j.Bmc.assume
import org.bmc4j.Bmc.check
import org.bmc4j.BmcProof
import org.bmc4j.kotlin.assumeValid

class CompositionProofs {
    /** 行数 1〜2 の、数量が任意（不変条件を満たす）の構成の行。単品は 0, 1 番。 */
    private fun symbolicLines(): List<CompositionLine> {
        val n = anyInt()
        assume(n in 1..2)
        val out = ArrayList<CompositionLine>()
        for (i in 0 until n) out.add(CompositionLine(ItemId(i.toLong()), assumeValid { Quantity(anyLong()) }))
        return out
    }

    // article:begin scale-proof
    /**
     * INV-03: 数量を個数倍にして Right なら、行数・単品の並び・各行の数量（× 個数）は、期待どおりになる。
     * Left なら、本当に上限を超える行がある。範囲は、行数 1〜2、花束の個数 64 個以下（数量は全値）。
     * 個数の範囲を広げると、64 ビットの掛け算が重くなり、150 秒でも終わらなかった（256 個以下で UNKNOWN）。
     * 個数の全範囲と 3 行以上は、性質テスト（Kotest）で確かめる。
     */
    @BmcProof(unwind = 3, timeoutSeconds = 150)
    fun `INV-03 scale keeps the size the items and the total`() {
        val lines = symbolicLines()
        val bouquets = assumeValid { Quantity(anyLong()) }
        assume(bouquets.value <= 64)
        val result = Composition.scale(lines, bouquets)
        result.fold(
            { error ->
                check(error is ProductError.ScaledQuantityTooLarge)
                var exceeded = false
                for (line in lines) if (line.quantity.value * bouquets.value > Quantity.MAX) exceeded = true
                check(exceeded)
            },
            { scaled ->
                check(scaled.size == lines.size)
                for (i in lines.indices) check(scaled[i].item == lines[i].item)
                for (i in lines.indices) check(scaled[i].quantity.value == lines[i].quantity.value * bouquets.value)
            },
        )
    }
    // article:end scale-proof
}
