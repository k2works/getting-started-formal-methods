package bouquet.product

import org.scalatest.funsuite.AnyFunSuite
import stainless.lang.{Left, Right}

/** 単品・商品構成の値オブジェクトの検証。外部入力は from で Either にして受ける。 */
class ValueObjectSpec extends AnyFunSuite:

  // article:begin quantity-tests
  test("INV-03: 数量は 1 以上なら作れる") {
    assert(Quantity.from(BigInt(1)) == Right(Quantity(BigInt(1))))
    assert(Quantity.from(BigInt(30)) == Right(Quantity(BigInt(30))))
  }

  test("INV-03: 数量は 0 と負の値を拒否する（境界値 0・-1）") {
    assert(Quantity.from(BigInt(0)) == Left(ProductError.NonPositiveQuantity))
    assert(Quantity.from(BigInt(-1)) == Left(ProductError.NonPositiveQuantity))
  }
  // article:end quantity-tests

  test("BR-04: 品質維持日数は 1 以上なら作れ、0 と負の値は拒否する") {
    assert(ShelfLifeDays.from(BigInt(1)) == Right(ShelfLifeDays(BigInt(1))))
    assert(ShelfLifeDays.from(BigInt(0)) == Left(ProductError.NonPositiveShelfLife))
    assert(ShelfLifeDays.from(BigInt(-1)) == Left(ProductError.NonPositiveShelfLife))
  }

  test("BR-04: 購入単位は 1 以上なら作れ、0 と負の値は拒否する") {
    assert(PurchaseUnit.from(BigInt(10)) == Right(PurchaseUnit(BigInt(10))))
    assert(PurchaseUnit.from(BigInt(0)) == Left(ProductError.NonPositivePurchaseUnit))
    assert(PurchaseUnit.from(BigInt(-1)) == Left(ProductError.NonPositivePurchaseUnit))
  }

  test("BR-04: リードタイムは 0 以上なら作れ（当日入荷を許す）、負の値は拒否する") {
    assert(LeadTimeDays.from(BigInt(0)) == Right(LeadTimeDays(BigInt(0))))
    assert(LeadTimeDays.from(BigInt(3)) == Right(LeadTimeDays(BigInt(3))))
    assert(LeadTimeDays.from(BigInt(-1)) == Left(ProductError.NegativeLeadTime))
  }
