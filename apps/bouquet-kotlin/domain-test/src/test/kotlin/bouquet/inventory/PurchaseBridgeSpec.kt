package bouquet.inventory

import bouquet.order.Day
import bouquet.product.ShelfLifeDays
import bouquet.purchase.PurchaseFixtures.arrive
import bouquet.purchase.PurchaseFixtures.item
import bouquet.purchase.PurchaseFixtures.place
import bouquet.purchase.PurchaseFixtures.runAll
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class PurchaseBridgeSpec : FunSpec({
    val it1 = item(unit = 10, leadTime = 2)

    test("入荷予定：発注済の発注だけが入荷予定になる") {
        val orders = runAll(listOf(place(1, it1, 30, 0, 5), place(2, it1, 20, 1, 6), arrive(1, 5)))
        PurchaseBridge.incomingOf(orders) shouldBe listOf(Incoming(Day(6), bouquet.product.Quantity(20)))
    }

    // article:begin bridge-test
    test("ロット：入荷した発注から、数量と、入荷日 + 日持ち日数の期限をもつロットができる") {
        val orders = runAll(listOf(place(1, it1, 30, 0, 5), arrive(1, 6)))
        val lot = PurchaseBridge.lotOf(orders.single(), Day(6), LotId(1), ShelfLifeDays(5))!!
        lot.available shouldBe 30L
        lot.reserved shouldBe 0L
        lot.arrivedOn shouldBe Day(6)
        lot.expiresOn shouldBe Day(11)
    }
    // article:end bridge-test

    test("ロット：期限が Long を超える日になるときは作らない") {
        val orders = runAll(listOf(place(1, it1, 30, 0, 5)))
        PurchaseBridge.lotOf(orders.single(), Day(Long.MAX_VALUE), LotId(1), ShelfLifeDays(1)) shouldBe null
    }

    test("発注の数量の上限（A-K1）は、ロットの総量の上限（A-K4）を満たす") {
        val big = item(unit = 1, leadTime = 0)
        val orders = runAll(listOf(place(1, big, 1_000_000, 0, 0)))
        PurchaseBridge.lotOf(orders.single(), Day(0), LotId(1), ShelfLifeDays(3))!!.available shouldBe 1_000_000L
    }
})
