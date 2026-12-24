package bouquet.inventory

import bouquet.inventory.InventoryFixtures.lot
import bouquet.inventory.InventoryFixtures.stock
import bouquet.order.Day
import bouquet.product.Quantity
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.bind
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.map
import io.kotest.property.checkAll

/**
 * INV-12：予定在庫 = 現在の在庫 + 入荷予定 − 出庫予定 − 廃棄予定。
 * 式を二重に書くだけにしないため、日ごとの畳み込み（0 日目の総量から、毎日の入荷・出庫・廃棄を足し引きする）と突き合わせる。
 * 生成範囲：ロット 0〜6 個（利用可能 0〜20、引当済 0〜20、品質維持期限 0〜50）、入荷・出庫予定 0〜6 件（日 1〜60、数量 1〜20）、確認する日 0〜60。
 * bmc4j では証明しない（日付をまたぐ総和は、ループの展開で膨らむため）。
 */
class ProjectionPropertySpec : FunSpec({
    data class L(val a: Int, val r: Int, val e: Int)

    val lots: Arb<List<Lot>> =
        Arb.list(Arb.bind(Arb.int(0..20), Arb.int(0..20), Arb.int(0..50)) { a, r, e -> L(a, r, e) }, 0..6)
            .map { rs -> rs.mapIndexed { i, x -> lot((i + 1).toLong(), x.a.toLong(), x.e.toLong(), reserved = x.r.toLong()) } }
    val plans: Arb<List<Pair<Int, Int>>> = Arb.list(Arb.bind(Arb.int(1..60), Arb.int(1..20)) { d, q -> d to q }, 0..6)

    fun simulate(ls: List<Lot>, inn: List<Pair<Int, Int>>, out: List<Pair<Int, Int>>, day: Int): Long {
        var s = ls.sumOf { it.available + it.reserved }
        for (t in 1..day) {
            s += inn.filter { it.first == t }.sumOf { it.second.toLong() } -
                out.filter { it.first == t }.sumOf { it.second.toLong() } -
                ls.filter { it.expiresOn.value == (t - 1).toLong() }.sumOf { it.available }
        }
        return s
    }

    test("INV-12: 任意の日の予定在庫は、日ごとの畳み込みと一致する") {
        checkAll(lots, plans, plans, Arb.int(0..60)) { ls, inn, out, day ->
            val projected = Projection.projectedStock(
                Stock(ls),
                inn.map { Incoming(Day(it.first.toLong()), Quantity(it.second.toLong())) },
                out.map { Outgoing(Day(it.first.toLong()), Quantity(it.second.toLong())) },
                Day(day.toLong()),
            )
            projected shouldBe simulate(ls, inn, out, day)
        }
    }

    test("A-19: 予定在庫は負になりうる（非負を要求しない）") {
        val p = Projection.projectedStock(stock(lot(1, 3, 100)), emptyList(), listOf(Outgoing(Day(10), Quantity(5))), Day(10))
        p shouldBe -2L
    }

    test("A-20: 廃棄予定は期限の翌日から数え、引当済は含めない") {
        val s = stock(lot(1, 4, 10, reserved = 6))
        Projection.plannedExpiry(s.lots, Day(10)) shouldBe 0L
        Projection.plannedExpiry(s.lots, Day(11)) shouldBe 4L
    }
})
