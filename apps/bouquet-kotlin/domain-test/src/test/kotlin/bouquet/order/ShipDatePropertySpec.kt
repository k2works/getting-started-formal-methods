package bouquet.order

import bouquet.order.DaySupport.shipDateOf
import bouquet.order.DaySupport.toDay
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.map
import io.kotest.property.checkAll
import java.time.LocalDate

/**
 * INV-02 の性質テスト。
 * 証明（bmc4j）が保証するのは日数モデル（Day）の上の INV-02 まで。ここでは、日数モデルと java.time の暦が一致することを確かめる。
 * 生成する日付は 1900-01-01〜2200-12-31 に限る（これより外は未検証範囲）。
 */
class ShipDatePropertySpec : FunSpec({
    val minDay = LocalDate.of(1900, 1, 1).toEpochDay()
    val maxDay = LocalDate.of(2200, 12, 31).toEpochDay()
    val deliveryDates: Arb<LocalDate> = Arb.long(minDay..maxDay).map(LocalDate::ofEpochDay)

    // article:begin ship-date-property
    test("INV-02: 任意の届け日について、出荷日の日数は届け日の日数より 1 小さい") {
        checkAll(deliveryDates) { delivery ->
            val day = toDay(delivery)
            Shipping.shipDate(DeliveryDate(day)).day.value shouldBe day.value - 1
        }
    }

    test("INV-02: 日数モデルで求めた出荷日は、暦の上で届け日の前日（LocalDate.minusDays(1)）と一致する") {
        checkAll(deliveryDates) { delivery ->
            shipDateOf(delivery) shouldBe delivery.minusDays(1)
        }
    }
    // article:end ship-date-property
})
