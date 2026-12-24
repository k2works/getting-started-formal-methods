package bouquet.purchase

import arrow.core.left
import bouquet.order.Day
import bouquet.purchase.PurchaseCommand.RegisterArrival
import bouquet.purchase.PurchaseFixtures.arrive
import bouquet.purchase.PurchaseFixtures.item
import bouquet.purchase.PurchaseFixtures.place
import bouquet.purchase.PurchaseFixtures.runAll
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
 * 発注の性質テスト。bmc4j が証明するのは、1 件の発注の検査（placeOrder：受理 ⇔ INV-04・05）。
 * ここでは、コマンド列の後でも不変条件が保たれることを確かめる。
 * 生成範囲：購入単位 1〜12、リードタイム 0〜10、数量の倍率 1〜8（拒否用に端数）、発注日 0〜60、入荷予定日のずれ -3〜5。
 */
class PurchasePropertySpec : FunSpec({
    data class Spec(val unit: Int, val lead: Int, val k: Int, val fraction: Int, val orderedOn: Int, val slack: Int)

    val spec: Arb<Spec> = Arb.bind(
        Arb.int(1..12), Arb.int(0..10), Arb.int(1..8), Arb.int(0..11), Arb.int(0..60), Arb.int(-3..5),
    ) { unit, lead, k, f, o, s -> Spec(unit, lead, k, f % unit, o, s) }

    test("INV-04・05: 受理されるのは、数量が購入単位の倍数で、入荷予定日が発注日 + リードタイム以降のときだけ") {
        checkAll(spec) { s ->
            val quantity = s.k.toLong() * s.unit + s.fraction
            val expected = (s.orderedOn + s.lead + s.slack).toLong()
            val result = PurchaseDecider.decide(
                emptyList(), place(1, item(s.unit.toLong(), s.lead.toLong()), quantity, s.orderedOn.toLong(), expected),
            )
            val multiple = quantity % s.unit == 0L
            val timely = s.slack >= 0
            when {
                multiple && timely -> result.isRight() shouldBe true
                !multiple -> (result.leftOrNull() is PurchaseError.QuantityNotMultipleOfUnit) shouldBe true
                else -> result shouldBe PurchaseError.ExpectedBeforeLeadTime(Day((s.orderedOn + s.lead).toLong())).left()
            }
        }
    }

    val command: Arb<PurchaseCommand> = Arb.choice(
        Arb.bind(Arb.int(1..4), spec) { id, s ->
            place(id.toLong(), item(s.unit.toLong(), s.lead.toLong()), s.k.toLong() * s.unit + s.fraction,
                s.orderedOn.toLong(), (s.orderedOn + s.lead + s.slack).toLong())
        },
        Arb.bind(Arb.int(1..4), Arb.int(0..80)) { id, on -> arrive(id.toLong(), on.toLong()) },
    )
    val commands: Arb<List<PurchaseCommand>> = Arb.list(command, 0..12)

    test("INV-04・05: 任意のコマンド列の後でも、すべての発注が購入単位の倍数・リードタイム以降を満たし、ID は重複しない") {
        checkAll(commands) { cs ->
            val orders = runAll(cs)
            orders.all { PurchaseRules.isMultiple(it.quantity, it.unit) } shouldBe true
            orders.all { PurchaseRules.meetsLeadTime(it.orderedOn, it.expectedOn, it.leadTime) } shouldBe true
            orders.map { it.id }.distinct().size shouldBe orders.size
        }
    }

    test("入荷は 1 件の発注だけを入荷済にし、数量の合計を変えない") {
        checkAll(commands, Arb.int(1..4), Arb.int(0..80)) { cs, id, on ->
            val before = runAll(cs)
            val after = runAll(listOf<PurchaseCommand>(RegisterArrival(PurchaseOrderId(id.toLong()), Day(on.toLong()))), before)
            PurchaseDecider.totalQuantity(after) shouldBe PurchaseDecider.totalQuantity(before)
            after.size shouldBe before.size
            (before.zip(after).count { (a, b) -> a != b } <= 1) shouldBe true
        }
    }
})
