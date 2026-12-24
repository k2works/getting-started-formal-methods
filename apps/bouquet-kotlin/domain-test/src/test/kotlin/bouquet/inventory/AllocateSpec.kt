package bouquet.inventory

import arrow.core.left
import bouquet.inventory.InventoryCommand.ReceiveLot
import bouquet.inventory.InventoryError.DuplicateLot
import bouquet.inventory.InventoryError.InsufficientStock
import bouquet.inventory.InventoryEvent.StockAllocated
import bouquet.inventory.InventoryFixtures.allocate
import bouquet.inventory.InventoryFixtures.lot
import bouquet.inventory.InventoryFixtures.stock
import bouquet.inventory.InventoryFixtures.total
import bouquet.order.Day
import bouquet.order.OrderId
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class AllocateSpec : FunSpec({
    fun picksOf(es: List<InventoryEvent>): List<Pair<Long, Long>> =
        es.filterIsInstance<StockAllocated>().flatMap { e -> e.picks.map { it.lot.value to it.quantity.value } }

    fun decideOk(s: Stock, c: InventoryCommand): List<InventoryEvent> =
        InventoryDecider.decide(s, c).fold({ error("拒否された: $it") }, { it })

    // article:begin fefo-test
    test("INV-07: 引当は期限の近いロットから先に使う（FEFO）") {
        val s = stock(lot(1, 5, 120), lot(2, 5, 110))
        picksOf(decideOk(s, allocate(1, 100, 3))) shouldBe listOf(2L to 3L)
    }
    // article:end fefo-test

    test("INV-07: 1 つのロットで足りなければ、次のロットへまたがって引き当てる") {
        val s = stock(lot(1, 5, 110), lot(2, 5, 120))
        picksOf(decideOk(s, allocate(1, 100, 8))) shouldBe listOf(1L to 5L, 2L to 3L)
    }

    test("INV-06: 品質維持期限を過ぎたロットは引き当てない") {
        val s = stock(lot(1, 5, 99), lot(2, 5, 120))
        picksOf(decideOk(s, allocate(1, 100, 4))) shouldBe listOf(2L to 4L)
    }

    // article:begin usable-boundary-test
    test("INV-06（A-13）: 出荷日が品質維持期限と同じ日のロットは使える") {
        val s = stock(lot(1, 5, 100))
        picksOf(decideOk(s, allocate(1, 100, 5))) shouldBe listOf(1L to 5L)
        InventoryDecider.decide(s, allocate(1, 101, 1)) shouldBe InsufficientStock(OrderId(1), Day(101), 1).left()
    }
    // article:end usable-boundary-test

    test("INV-06（A-17）: 出荷日より後に入荷したロットは使わない") {
        val s = stock(lot(1, 5, 200, arrivedOn = 101))
        InventoryDecider.decide(s, allocate(1, 100, 1)).isLeft() shouldBe true
    }

    test("A-16: 足りないときは InsufficientStock で不足数量を返し、何も引かない") {
        val s = stock(lot(1, 3, 120))
        InventoryDecider.decide(s, allocate(7, 100, 5)) shouldBe InsufficientStock(OrderId(7), Day(100), 2).left()
        s.lots.map { it.available } shouldBe listOf(3L)
    }

    test("INV-07: evolve は利用可能から引当済へ移し、総量は変わらない") {
        val s = stock(lot(1, 5, 120), lot(2, 4, 130))
        val s2 = decideOk(s, allocate(1, 100, 7)).fold(s) { x, e -> InventoryDecider.evolve(x, e) }
        s2.lots.map { it.available to it.reserved } shouldBe listOf(0L to 5L, 2L to 2L)
        total(s2) shouldBe total(s)
    }

    test("INV-01: 入荷日が品質維持期限より後のロットは作れない（期限の日と同じ日は作れる）") {
        shouldThrow<IllegalArgumentException> { lot(1, 5, 100, arrivedOn = 101) }
        lot(1, 5, 100, arrivedOn = 100).arrivedOn shouldBe Day(100)
    }

    // article:begin lot-cap-test
    test("INV-01（A-K4）: ロットの総量は上限（1,000,000）を超えられない") {
        lot(1, 600_000, 100, reserved = 400_000).available shouldBe 600_000L
        shouldThrow<IllegalArgumentException> { lot(1, 600_000, 100, reserved = 400_001) }
        shouldThrow<IllegalArgumentException> { lot(1, -1, 100) }
    }
    // article:end lot-cap-test

    test("INV-01（A-K4）: 極端に大きい値の足し算で桁あふれしても、総量の上限をすり抜けない") {
        shouldThrow<IllegalArgumentException> { lot(1, Long.MAX_VALUE, 100, reserved = Long.MAX_VALUE) }
        shouldThrow<IllegalArgumentException> { lot(1, Long.MAX_VALUE, 100, reserved = 2) }
        shouldThrow<IllegalArgumentException> { lot(1, 2, 100, reserved = Long.MAX_VALUE) }
    }

    test("入荷：同じ LotId を 2 回入荷すると DuplicateLot") {
        val s = stock(lot(1, 5, 120))
        InventoryDecider.decide(s, ReceiveLot(lot(1, 9, 150))) shouldBe DuplicateLot(LotId(1)).left()
    }

    test("入荷：LotReceived でロットが加わり、期限の昇順に並ぶ") {
        stock(lot(1, 5, 130), lot(2, 5, 110), lot(3, 5, 120)).lots.map { it.id.value } shouldBe listOf(2L, 3L, 1L)
    }
})
