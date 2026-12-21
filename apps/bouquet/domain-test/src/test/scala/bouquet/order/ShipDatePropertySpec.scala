package bouquet.order

import java.time.LocalDate

import org.scalacheck.Gen
import org.scalatest.funsuite.AnyFunSuite
import org.scalatestplus.scalacheck.ScalaCheckPropertyChecks

/** INV-02 の性質ベーステスト。
  *
  * 証明（Stainless）が保証するのは日数モデル（Day）の上での INV-02 まで。ここでは日数モデルと java.time の暦が一致することを確かめる。
  * 生成する日付は 1900-01-01〜2200-12-31 に限る（これより外は未検証範囲）。
  */
class ShipDatePropertySpec extends AnyFunSuite with ScalaCheckPropertyChecks:

  import DaySupport.*

  private val minDay = LocalDate.of(1900, 1, 1).toEpochDay
  private val maxDay = LocalDate.of(2200, 12, 31).toEpochDay

  private val deliveryDates: Gen[LocalDate] = Gen.choose(minDay, maxDay).map(LocalDate.ofEpochDay)

  // article:begin ship-date-property
  test("INV-02: 任意の届け日について、出荷日の日数は届け日の日数より 1 小さい") {
    forAll(deliveryDates) { delivery =>
      val day = toDay(delivery)
      assert(Shipping.shipDate(DeliveryDate(day)).day.value == day.value - 1)
    }
  }

  test("INV-02: 日数モデルで求めた出荷日は、暦の上で届け日の前日（LocalDate.minusDays(1)）と一致する") {
    forAll(deliveryDates) { delivery =>
      assert(shipDateOf(delivery) == delivery.minusDays(1))
    }
  }
  // article:end ship-date-property
