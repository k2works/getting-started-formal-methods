package bouquet.order

import bouquet.order.OrderCommand.ChangeDeliveryDate
import bouquet.order.OrderState.Placed
import bouquet.order.OrderState.Shipped
import bouquet.order.OrderCommand.Ship
import bouquet.order.OrderEvent.DeliveryDateChanged
import bouquet.order.OrderEvent.OrderPlaced
import bouquet.order.OrderEvent.OrderShipped
import bouquet.order.OrderFixtures.orderOf
import bouquet.order.OrderFixtures.place
import bouquet.order.OrderFixtures.runCommands
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * TLC が見つけた反例の道筋を、人が手で写したテスト。
 * 反例の道筋（状態の列）は、コマンドの列として書き直す。TLC と Kotlin は、機械では結ばれていない。
 */
class TlaTraceSpec : FunSpec({
    val c = place(deliveryDay = 20000)
    val id = c.orderId
    val later = DeliveryDate(Day(20005))

    // article:begin trace-c01
    test("C-01 の道筋: 受付 → 出荷 → 届け日変更。変更は拒否され、受注は出荷済のまま") {
        val (state, events) = runCommands(listOf(c, Ship(id), ChangeDeliveryDate(id, later, stockEnough = true)))
        state shouldBe Shipped(orderOf(c))
        events shouldBe listOf(OrderPlaced(orderOf(c)), OrderShipped(id))
    }
    // article:end trace-c01

    // article:begin trace-c02
    test("C-02 の道筋: 受付 → 足りない日への届け日変更。変更は拒否され、受注は受付のまま") {
        val (state, events) = runCommands(listOf(c, ChangeDeliveryDate(id, later, stockEnough = false)))
        state shouldBe Placed(orderOf(c))
        events shouldBe listOf(OrderPlaced(orderOf(c)))
    }
    // article:end trace-c02

    // article:begin trace-c05
    test("C-05 の入口: Decider は、届け日変更の回数を数えない。何度でも受け付ける（上限は殻の仕事）") {
        val commands = listOf<OrderCommand>(c) +
            (1..10).map { ChangeDeliveryDate(id, DeliveryDate(Day(20000L + it)), stockEnough = true) }
        val (_, events) = runCommands(commands)
        events.count { it is DeliveryDateChanged } shouldBe 10
    }
    // article:end trace-c05
})
