package bouquet.order

import bouquet.order.OrderCommand.ChangeDeliveryDate
import bouquet.order.OrderCommand.PlaceOrder
import bouquet.order.OrderCommand.Ship
import bouquet.order.OrderEvent.DeliveryDateChanged
import bouquet.order.OrderEvent.OrderPlaced
import bouquet.order.OrderEvent.OrderShipped
import bouquet.order.OrderFixtures.place
import bouquet.order.OrderFixtures.runCommands
import bouquet.order.OrderState.Initial
import bouquet.order.OrderState.Placed
import bouquet.order.OrderState.Shipped
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.bind
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.choice
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.map
import io.kotest.property.checkAll

/**
 * 受注の性質テスト。
 * bmc4j が証明するのは、遷移の性質と、有界な長さのコマンド列（3 手まで）での INV-09。
 * ここでは、decide が拒否したコマンドを含むもっと長い列（0〜10 手）でも成り立つことを確かめる。
 * 生成範囲：受注 ID は 1〜3、数量は 1〜1000、届け日は 1900〜2200 年ごろの日数。これより外は未検証範囲。
 */
class OrderPropertySpec : FunSpec({
    val orderIds = Arb.int(1..3)
    val days = Arb.int(-25567..84006)

    val placeCommands: Arb<OrderCommand> =
        Arb.int(1..1000).let { qs ->
            Arb.bind(orderIds, qs, days) { id, q, day -> place(id.toLong(), q.toLong(), day.toLong()) }
        }
    val shipCommands: Arb<OrderCommand> = orderIds.map { Ship(OrderId(it.toLong())) }
    val changeCommands: Arb<OrderCommand> =
        Arb.bind(orderIds, days, Arb.boolean()) { id, day, enough ->
            ChangeDeliveryDate(OrderId(id.toLong()), DeliveryDate(Day(day.toLong())), enough)
        }

    val commandSequences: Arb<List<OrderCommand>> = Arb.list(Arb.choice(placeCommands, shipCommands), 0..10)
    val commandSequencesWithChange: Arb<List<OrderCommand>> =
        Arb.list(Arb.choice(placeCommands, shipCommands, changeCommands), 0..10)

    test("INV-09: 任意のコマンド列で、OrderShipped は 1 回を超えて出ない") {
        checkAll(commandSequences) { commands ->
            val (_, events) = runCommands(commands)
            (events.count { it is OrderShipped } <= 1) shouldBe true
        }
    }

    test("INV-09: OrderShipped が出るなら、その前に同じ受注の OrderPlaced が出ている") {
        checkAll(commandSequences) { commands ->
            val (_, events) = runCommands(commands)
            events.forEachIndexed { i, e ->
                if (e is OrderShipped) {
                    events.take(i).any { it is OrderPlaced && it.order.id == e.orderId } shouldBe true
                }
            }
        }
    }

    test("INV-02・INV-03・BR-01: 受付が通ったとき、出荷日は届け日の前日で、数量は正で、コマンドの値を 1 つずつ持つ") {
        checkAll(placeCommands) { c ->
            c as PlaceOrder
            val o = (OrderDecider.decide(Initial, c).fold({ error("想定外: $it") }, { it }).single() as OrderPlaced).order
            o.shipDate.day.value shouldBe o.deliveryDate.day.value - 1
            (o.quantity.value > 0) shouldBe true
            o.product shouldBe c.product
            o.destination shouldBe c.destination
        }
    }

    test("決定性: 同じコマンド列を 2 回流すと同じ状態・同じイベントになる（INV-13 の予行）") {
        checkAll(commandSequences) { commands ->
            runCommands(commands) shouldBe runCommands(commands)
        }
    }

    test("INV-08: 任意のコマンド列で、OrderShipped の後に同じ受注の DeliveryDateChanged は出ない") {
        checkAll(commandSequencesWithChange) { commands ->
            val (_, events) = runCommands(commands)
            events.forEachIndexed { i, e ->
                if (e is DeliveryDateChanged) {
                    events.take(i).any { it is OrderShipped && it.orderId == e.orderId } shouldBe false
                }
            }
        }
    }

    test("INV-02: 届け日変更を含む任意のコマンド列で、状態の受注の出荷日は届け日の前日のまま") {
        checkAll(commandSequencesWithChange) { commands ->
            val (state, _) = runCommands(commands)
            when (state) {
                is Placed -> state.order.shipDate.day.value shouldBe state.order.deliveryDate.day.value - 1
                is Shipped -> state.order.shipDate.day.value shouldBe state.order.deliveryDate.day.value - 1
                Initial -> Unit
            }
        }
    }

    test("INV-11: 花材が足りないコマンドだけを送ると、DeliveryDateChanged は 1 つも出ない") {
        val withoutEnough = commandSequencesWithChange.map { cs ->
            cs.map { if (it is ChangeDeliveryDate) it.copy(stockEnough = false) else it }
        }
        checkAll(withoutEnough) { commands ->
            val (_, events) = runCommands(commands)
            events.any { it is DeliveryDateChanged } shouldBe false
        }
    }
})
