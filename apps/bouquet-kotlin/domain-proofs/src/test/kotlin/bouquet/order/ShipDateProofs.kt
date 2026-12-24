package bouquet.order

import org.bmc4j.Bmc.anyLong
import org.bmc4j.Bmc.check
import org.bmc4j.BmcProof
import org.bmc4j.kotlin.assumeValid

class ShipDateProofs {
    // article:begin ship-date-proof
    /** INV-02: どんな届け日でも、出荷日の日数 + 1 = 届け日の日数。`Day` の `require` が、入力の範囲になる。 */
    @BmcProof
    fun `INV-02 出荷日は届け日の前日`() {
        val delivery = assumeValid { DeliveryDate(Day(anyLong())) }
        val ship = Shipping.shipDate(delivery)
        check(ship.day.value + 1 == delivery.day.value)
    }
    // article:end ship-date-proof

    /** `Day` は、`Long` の端（`Long.MIN_VALUE`）を作らせない。 */
    @BmcProof
    fun `Day は Long の最小値を作らせない`() {
        val day = assumeValid { Day(anyLong()) }
        check(day.value > Long.MIN_VALUE)
    }

    /** `DeliveryDate` は、前日が作れない最小の日を作らせない。 */
    @BmcProof
    fun `DeliveryDate は前日が作れない日を作らせない`() {
        val delivery = assumeValid { DeliveryDate(Day(anyLong())) }
        check(delivery.day.value - 1 >= Day.MIN)
    }
}
