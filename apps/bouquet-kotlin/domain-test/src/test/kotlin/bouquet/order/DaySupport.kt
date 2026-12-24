package bouquet.order

import java.time.LocalDate

/**
 * ドメインの日数モデル（Day）と java.time.LocalDate の変換。
 * 証明（bmc4j）の対象は日数の上の話までなので、暦との対応は、テストの側に置く。
 */
object DaySupport {
    // article:begin day-support
    fun toDay(date: LocalDate): Day = Day(date.toEpochDay())

    fun toLocalDate(day: Day): LocalDate = LocalDate.ofEpochDay(day.value)

    fun shipDateOf(delivery: LocalDate): LocalDate =
        toLocalDate(Shipping.shipDate(DeliveryDate(toDay(delivery))).day)
    // article:end day-support
}
