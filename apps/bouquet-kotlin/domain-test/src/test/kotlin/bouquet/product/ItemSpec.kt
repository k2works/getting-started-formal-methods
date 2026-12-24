package bouquet.product

import arrow.core.left
import arrow.core.right
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class ItemSpec : FunSpec({
    test("BR-05: すべての属性が正しい単品は作れ、仕入先を 1 つ持つ") {
        Item.from(1, 5, 10, 2, 7) shouldBe
            Item(ItemId(1), ShelfLifeDays(5), PurchaseUnit(10), LeadTimeDays(2), SupplierId(7)).right()
    }

    test("BR-04: 属性のどれか 1 つが不正なら単品は作れず、その理由が返る") {
        Item.from(1, 0, 10, 2, 7) shouldBe ProductError.NonPositiveShelfLife.left()
        Item.from(1, 5, 0, 2, 7) shouldBe ProductError.NonPositivePurchaseUnit.left()
        Item.from(1, 5, 10, -1, 7) shouldBe ProductError.NegativeLeadTime.left()
    }
})
