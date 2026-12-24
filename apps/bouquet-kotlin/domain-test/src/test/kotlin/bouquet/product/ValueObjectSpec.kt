package bouquet.product

import arrow.core.left
import arrow.core.right
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** 単品・商品構成の値オブジェクトの検証。外部入力は from で Either にして受ける。 */
class ValueObjectSpec : FunSpec({
    // article:begin quantity-tests
    test("INV-03: 数量は 1 以上なら作れる") {
        Quantity.from(1) shouldBe Quantity(1).right()
        Quantity.from(30) shouldBe Quantity(30).right()
    }

    test("INV-03: 数量は 0 と負の値を拒否する（境界値 0・-1）") {
        Quantity.from(0) shouldBe ProductError.NonPositiveQuantity.left()
        Quantity.from(-1) shouldBe ProductError.NonPositiveQuantity.left()
    }

    test("A-K1: 数量は上限（1,000,000）を超えると拒否する（境界値 1,000,000・1,000,001）") {
        Quantity.from(1_000_000) shouldBe Quantity(1_000_000).right()
        Quantity.from(1_000_001) shouldBe ProductError.QuantityTooLarge.left()
    }
    // article:end quantity-tests

    test("BR-04: 品質維持日数は 1 以上なら作れ、0 と負の値は拒否する") {
        ShelfLifeDays.from(1) shouldBe ShelfLifeDays(1).right()
        ShelfLifeDays.from(0) shouldBe ProductError.NonPositiveShelfLife.left()
        ShelfLifeDays.from(-1) shouldBe ProductError.NonPositiveShelfLife.left()
    }

    test("BR-04: 購入単位は 1 以上なら作れ、0 と負の値は拒否する") {
        PurchaseUnit.from(10) shouldBe PurchaseUnit(10).right()
        PurchaseUnit.from(0) shouldBe ProductError.NonPositivePurchaseUnit.left()
        PurchaseUnit.from(-1) shouldBe ProductError.NonPositivePurchaseUnit.left()
    }

    test("BR-04: リードタイムは 0 以上なら作れ（当日入荷を許す）、負の値は拒否する") {
        LeadTimeDays.from(0) shouldBe LeadTimeDays(0).right()
        LeadTimeDays.from(3) shouldBe LeadTimeDays(3).right()
        LeadTimeDays.from(-1) shouldBe ProductError.NegativeLeadTime.left()
    }
})
