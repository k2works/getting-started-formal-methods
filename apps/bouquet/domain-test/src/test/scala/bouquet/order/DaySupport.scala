package bouquet.order

import java.time.LocalDate

/** ドメインの日数モデル（Day）と java.time.LocalDate の変換。
  *
  * Stainless は java.time を扱えないため、変換は検証対象の外（テスト側）に置く。
  */
object DaySupport:

  def toDay(date: LocalDate): Day = Day(BigInt(date.toEpochDay))

  def toLocalDate(day: Day): LocalDate = LocalDate.ofEpochDay(day.value.toLong)

  def shipDateOf(delivery: LocalDate): LocalDate = toLocalDate(Shipping.shipDate(DeliveryDate(toDay(delivery))).day)
