package bouquet.order

import stainless.lang.*

// article:begin day-model
/** ドメインの日付。1970-01-01 からの日数で表す（Stainless が java.time を扱えないため）。 */
final case class Day(value: BigInt)

/** 届け日：得意先が花束を受け取る日 */
final case class DeliveryDate(day: Day)

/** 出荷日：花束を結束して出荷する日 */
final case class ShipDate(day: Day)
// article:end day-model

object Shipping:

  // article:begin ship-date
  /** 届け日から出荷日を求める。
    *
    * INV-02（出典 BR-02）: 出荷日は届け日の前日である。
    */
  def shipDate(delivery: DeliveryDate): ShipDate = {
    ShipDate(Day(delivery.day.value - 1))
  }.ensuring(res => res.day.value + 1 == delivery.day.value)
  // article:end ship-date
