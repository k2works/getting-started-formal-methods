package bouquet.order

import java.time.LocalDate

import org.scalatest.funsuite.AnyFunSuite

class ShipDateSpec extends AnyFunSuite:

  import DaySupport.*

  // article:begin ship-date-example
  test("INV-02: 届け日 2026-12-25 の出荷日は 2026-12-24") {
    assert(shipDateOf(LocalDate.of(2026, 12, 25)) == LocalDate.of(2026, 12, 24))
  }
  // article:end ship-date-example

  test("INV-02: 月と年をまたぐ（2027-01-01 の出荷日は 2026-12-31）") {
    assert(shipDateOf(LocalDate.of(2027, 1, 1)) == LocalDate.of(2026, 12, 31))
  }

  test("INV-02: うるう年（2028-03-01 の出荷日は 2028-02-29）") {
    assert(shipDateOf(LocalDate.of(2028, 3, 1)) == LocalDate.of(2028, 2, 29))
  }
