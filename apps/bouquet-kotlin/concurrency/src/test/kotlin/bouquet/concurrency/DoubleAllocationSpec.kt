package bouquet.concurrency

import bouquet.inventory.InventoryCommand.Allocate
import bouquet.inventory.InventoryEvent.LotReceived
import bouquet.inventory.InventoryDecider
import bouquet.inventory.Lot
import bouquet.inventory.LotId
import bouquet.inventory.Stock
import bouquet.order.Day
import bouquet.order.OrderId
import bouquet.product.ItemId
import bouquet.product.Quantity
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import org.jetbrains.kotlinx.lincheck.LincheckAssertionError
import org.jetbrains.kotlinx.lincheck.annotations.Operation
import org.jetbrains.kotlinx.lincheck.check
import org.jetbrains.kotlinx.lincheck.strategy.managed.modelchecking.ModelCheckingOptions

/** 在庫 1 個のロットが 1 つ。2 つの注文が、それぞれ 1 個を引き当てる。両方が成功してはいけない（INV-10）。 */
internal fun oneLot(): Stock = InventoryDecider.evolve(
    Stock(emptyList()),
    LotReceived(Lot(LotId(1), ItemId(1), 1, 0, Day(0), Day(10))),
)

internal fun order(n: Long) = Allocate(OrderId(n), Day(5), Quantity(1))

class NaiveStockTest {
    private val store = NaiveStockStore(oneLot())

    @Operation fun orderA(): Boolean = store.allocate(order(1))

    @Operation fun orderB(): Boolean = store.allocate(order(2))
}

class LockedStockTest {
    private val store = LockedStockStore(oneLot())

    @Operation fun orderA(): Boolean = store.allocate(order(1))

    @Operation fun orderB(): Boolean = store.allocate(order(2))
}

// article:begin lincheck-options
private fun options() = ModelCheckingOptions().threads(2).actorsPerThread(1).actorsBefore(0).actorsAfter(0).iterations(20).invocationsPerIteration(1000)
// article:end lincheck-options

class DoubleAllocationSpec : FunSpec({
    // article:begin lincheck-finds
    test("S-01: 排他なしの引当は、Lincheck が二重引当を見つける") {
        val e = shouldThrow<LincheckAssertionError> { options().check(NaiveStockTest::class.java) }
        e.message shouldContain "orderA"
    }
    // article:end lincheck-finds

    // article:begin lincheck-passes
    test("S-01（修正）: 排他ありの引当は、Lincheck が二重引当を見つけない") {
        options().check(LockedStockTest::class.java)
    }
    // article:end lincheck-passes
})

class OrderedLocksTest {
    private val store = TwoItemStore(oneLot(), oneLot(), ordered = true)

    @Operation fun first(): Boolean = store.allocateAThenB(order(1), order(1))

    @Operation fun second(): Boolean = store.allocateOtherOrder(order(2), order(2))
}

class UnorderedLocksTest {
    private val store = TwoItemStore(oneLot(), oneLot(), ordered = false)

    @Operation fun first(): Boolean = store.allocateAThenB(order(1), order(1))

    @Operation fun second(): Boolean = store.allocateOtherOrder(order(2), order(2))
}

class LockOrderSpec : FunSpec({
    // article:begin lincheck-deadlock
    test("S-03: ロックの順序が食い違うと、Lincheck が行き詰まりを見つける") {
        val e = shouldThrow<LincheckAssertionError> { options().check(UnorderedLocksTest::class.java) }
        e.message?.lowercase() shouldContain "deadlock"
    }
    // article:end lincheck-deadlock

    test("S-03（修正）: ロックの順序をそろえると、行き詰まらず、二重引当もない") {
        options().check(OrderedLocksTest::class.java)
    }
})
