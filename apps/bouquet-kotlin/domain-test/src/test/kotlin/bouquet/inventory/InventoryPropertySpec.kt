package bouquet.inventory

import bouquet.inventory.InventoryCommand.Allocate
import bouquet.inventory.InventoryCommand.ReceiveLot
import bouquet.inventory.InventoryEvent.LotReceived
import bouquet.inventory.InventoryEvent.StockAllocated
import bouquet.inventory.InventoryFixtures.allocate
import bouquet.inventory.InventoryFixtures.lot
import bouquet.inventory.InventoryFixtures.runCommands
import bouquet.inventory.InventoryFixtures.total
import bouquet.order.Day
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.bind
import io.kotest.property.arbitrary.choice
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.map
import io.kotest.property.checkAll

/**
 * 在庫の性質テスト。bmc4j が証明するのは、ロット 1 つの 1 手（引当・解放・消費）の性質。
 * ここでは、ロット数・コマンド数の多い列でも成り立つことと、証明していない並び（FEFO）を確かめる。
 * 生成範囲：LotId 1〜5、利用可能 0〜20、品質維持期限 0〜50、入荷日 0〜期限、コマンド 0〜12 手、出荷日 0〜60、数量 1〜30。
 */
class InventoryPropertySpec : FunSpec({
    val receive: Arb<InventoryCommand> =
        Arb.bind(Arb.int(1..5), Arb.int(0..20), Arb.int(0..50), Arb.int(0..50)) { id, a, e, arr ->
            ReceiveLot(lot(id.toLong(), a.toLong(), e.toLong(), arrivedOn = minOf(arr, e).toLong()))
        }
    val alloc: Arb<InventoryCommand> =
        Arb.bind(Arb.int(1..3), Arb.int(0..60), Arb.int(1..30)) { o, d, q -> allocate(o.toLong(), d.toLong(), q.toLong()) }
    val commands: Arb<List<InventoryCommand>> = Arb.list(Arb.choice(receive, alloc), 0..12)

    test("INV-01: 任意のコマンド列で、ロットの数量は負にならず、LotId は重複しない") {
        checkAll(commands) { cs ->
            val (s, _) = runCommands(cs)
            s.lots.all { it.available >= 0 && it.reserved >= 0 } shouldBe true
            s.lots.map { it.id }.distinct().size shouldBe s.lots.size
        }
    }

    test("INV-06: 引当で選ばれたロットは、すべて出荷日に使え、利用可能数量が足りている") {
        checkAll(commands) { cs ->
            var state = Stock(emptyList())
            for (c in cs) {
                val r = InventoryDecider.decide(state, c).getOrNull() ?: continue
                for (e in r) {
                    if (e is StockAllocated) {
                        e.picks.all { p ->
                            val l = state.lots.single { it.id == p.lot }
                            Allocation.usableOn(l, e.shipDate) && p.quantity.value <= l.available
                        } shouldBe true
                    }
                    state = InventoryDecider.evolve(state, e)
                }
            }
        }
    }

    test("INV-07: 総量は、受け入れた入荷の合計に等しい（引当では増減しない）") {
        checkAll(commands) { cs ->
            val (s, events) = runCommands(cs)
            val received = events.filterIsInstance<LotReceived>().sumOf { it.lot.available + it.lot.reserved }
            total(s) shouldBe received
        }
    }

    test("INV-07: 引当に成功すると、出荷日に使える利用可能数量はちょうど要求数量だけ減る") {
        checkAll(commands, Arb.int(0..60), Arb.int(1..30)) { cs, day, q ->
            val (s, _) = runCommands(cs)
            val c = allocate(9, day.toLong(), q.toLong())
            val events = InventoryDecider.decide(s, c).getOrNull()
            if (events != null) {
                val after = events.fold(s) { x, e -> InventoryDecider.evolve(x, e) }
                Allocation.usableAvailable(after.lots, Day(day.toLong())) shouldBe
                    Allocation.usableAvailable(s.lots, Day(day.toLong())) - q
            }
        }
    }

    test("A-15: 引当の選び方は期限の昇順（FEFO）") {
        checkAll(commands, Arb.int(0..60), Arb.int(1..30)) { cs, day, q ->
            val (s, _) = runCommands(cs)
            val events = InventoryDecider.decide(s, allocate(9, day.toLong(), q.toLong())).getOrNull() ?: return@checkAll
            val expiries = events.filterIsInstance<StockAllocated>().flatMap { e ->
                e.picks.map { p -> s.lots.single { it.id == p.lot }.expiresOn.value }
            }
            expiries shouldBe expiries.sorted()
        }
    }

    test("解放（性質）: 任意の状態で引当に成功したあと、その pick を解放すると、引当前の状態に戻る") {
        checkAll(commands, Arb.int(0..60), Arb.int(1..30)) { cs, day, q ->
            val (s, _) = runCommands(cs)
            val e = InventoryDecider.decide(s, allocate(9, day.toLong(), q.toLong())).getOrNull()?.single() as? StockAllocated
            if (e != null) {
                val after = InventoryDecider.evolve(s, e)
                InventoryDecider.evolve(after, InventoryEvent.StockReleased(e.orderId, e.picks)) shouldBe s
            }
        }
    }

    test("A-16: 足りないときだけ拒否し、拒否は不足の数量を返す。拒否したコマンドは状態を変えない") {
        checkAll(commands, Arb.int(0..60), Arb.int(1..30)) { cs, day, q ->
            val (s, _) = runCommands(cs)
            val c = allocate(9, day.toLong(), q.toLong())
            val usable = Allocation.usableAvailable(s.lots, Day(day.toLong()))
            val decided = InventoryDecider.decide(s, c)
            if (usable < q) {
                decided.leftOrNull() shouldBe InventoryError.InsufficientStock(c.orderId, c.shipDate, q - usable)
                runCommands(listOf(c), s) shouldBe (s to emptyList())
            } else {
                decided.isRight() shouldBe true
            }
        }
    }

    test("INV-13（予行）: 同じ初期状態とイベント列から replay した状態は、実際の状態と一致し、何度やっても同じ") {
        checkAll(commands) { cs ->
            val (s, events) = runCommands(cs)
            InventoryDecider.replay(Stock(emptyList()), events) shouldBe s
            InventoryDecider.replay(Stock(emptyList()), events) shouldBe InventoryDecider.replay(Stock(emptyList()), events)
        }
    }
})
