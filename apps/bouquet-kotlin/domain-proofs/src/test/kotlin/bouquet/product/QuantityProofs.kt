package bouquet.product

import org.bmc4j.Bmc.anyLong
import org.bmc4j.Bmc.check
import org.bmc4j.BmcProof

class QuantityProofs {
    // article:begin quantity-proof
    /** INV-03: `from` が Right を返すのは、数量が 1 以上 [Quantity.MAX] 以下のときだけ。返った値は、`Quantity` の不変条件を満たす。 */
    @BmcProof
    fun `INV-03 from accepts exactly the values in range`() {
        val n = anyLong()
        val r = Quantity.from(n)
        check(r.isRight() == (n in 1..Quantity.MAX))
        check(r.fold({ true }, { it.value == n && it.value in 1..Quantity.MAX }))
    }
    // article:end quantity-proof
}
