package bouquet.inventory

import arrow.core.right
import bouquet.inventory.InventoryCommand.Consume
import bouquet.inventory.InventoryCommand.Release
import bouquet.inventory.InventoryEvent.StockConsumed
import bouquet.inventory.InventoryEvent.StockReleased
import bouquet.inventory.InventoryFixtures.allocate
import bouquet.inventory.InventoryFixtures.lot
import bouquet.inventory.InventoryFixtures.stock
import bouquet.inventory.InventoryFixtures.total
import bouquet.order.OrderId
import bouquet.product.Quantity
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class ReleaseConsumeSpec : FunSpec({
    fun allocated(s: Stock, qty: Long): Pair<Stock, List<Pick>> {
        val e = InventoryDecider.decide(s, allocate(1, 100, qty)).fold({ error("$it") }, { it }).single() as InventoryEvent.StockAllocated
        return InventoryDecider.evolve(s, e) to e.picks
    }

    test("解放：引当した pick を解放すると、引当前の在庫に戻る") {
        val s = stock(lot(1, 5, 120), lot(2, 4, 130))
        val (after, picks) = allocated(s, 7)
        InventoryDecider.evolve(after, StockReleased(OrderId(1), picks)) shouldBe s
    }

    test("INV-07（言い換え）消費：引当した pick を消費すると、総量が消費した数量だけ減り、利用可能は変わらない") {
        val s = stock(lot(1, 5, 120), lot(2, 4, 130))
        val (after, picks) = allocated(s, 7)
        val consumed = InventoryDecider.evolve(after, StockConsumed(OrderId(1), picks))
        total(consumed) shouldBe total(s) - 7
        consumed.lots.map { it.available } shouldBe after.lots.map { it.available }
        consumed.lots.map { it.reserved } shouldBe listOf(0L, 0L)
    }

    test("消費・解放は全域関数：引当済より多い pick でも、数量は負にならない") {
        val s = stock(lot(1, 5, 120, reserved = 2))
        val big = listOf(Pick(LotId(1), Quantity(100)))
        val released = InventoryDecider.evolve(s, StockReleased(OrderId(1), big))
        released.lots.map { it.available to it.reserved } shouldBe listOf(7L to 0L)
        val consumed = InventoryDecider.evolve(s, StockConsumed(OrderId(1), big))
        consumed.lots.map { it.available to it.reserved } shouldBe listOf(5L to 0L)
    }

    test("デシジョン：Release・Consume コマンドはそのイベントを返す") {
        val picks = listOf(Pick(LotId(1), Quantity(2)))
        InventoryDecider.decide(stock(), Release(OrderId(1), picks)) shouldBe listOf<InventoryEvent>(StockReleased(OrderId(1), picks)).right()
        InventoryDecider.decide(stock(), Consume(OrderId(1), picks)) shouldBe listOf<InventoryEvent>(StockConsumed(OrderId(1), picks)).right()
    }
})
