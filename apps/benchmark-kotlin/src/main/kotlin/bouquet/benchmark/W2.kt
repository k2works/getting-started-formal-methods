package bouquet.benchmark

import arrow.core.Either
import bouquet.order.CustomerId
import bouquet.order.DeliveryDate
import bouquet.order.Day
import bouquet.order.DestinationId
import bouquet.order.OrderCommand
import bouquet.order.OrderDecider
import bouquet.order.OrderId
import bouquet.order.OrderState
import bouquet.product.ProductId
import bouquet.product.Quantity
import java.io.File
import java.security.MessageDigest

/**
 * 三言語比較編の W2（受注の状態遷移）。ドメインの `OrderDecider.decide`・`evolve` を共通入力で呼ぶ。
 * 全注文の Place、全注文の Change、全注文の Ship の順にコマンドを与え、イベントを適用する。
 */
object W2 {
    class Row(
        val id: Long, val customer: Long, val product: Long, val quantity: Long,
        val destination: Long, val delivery: Long, val newDate: Long, val stockEnough: Boolean,
    )

    /** 1 注文の最終状態：印（I・P・S）と出荷日 */
    class Result(val id: Long, val tag: Char, val shipDate: Long)

    fun load(n: Int): List<Row> {
        val text = File(W1.dataDir(), "w2_$n.json").readText()
        val numbers = Regex("-?\\d+").findAll(text).map { it.value.toLong() }.toList()
        // 先頭の 1 個は n。そのあと、1 行 8 個
        return (1 until numbers.size step 8).map { i ->
            Row(numbers[i], numbers[i + 1], numbers[i + 2], numbers[i + 3], numbers[i + 4], numbers[i + 5], numbers[i + 6], numbers[i + 7] == 1L)
        }
    }

    fun run(rows: List<Row>): List<Result> {
        val states = Array<OrderState>(rows.size) { OrderState.Initial }
        fun apply(i: Int, command: OrderCommand) {
            val decided = OrderDecider.decide(states[i], command)
            if (decided is Either.Right) for (e in decided.value) states[i] = OrderDecider.evolve(states[i], e)
        }
        for ((i, r) in rows.withIndex()) {
            val quantity = (Quantity.from(r.quantity) as Either.Right).value
            apply(i, OrderCommand.PlaceOrder(OrderId(r.id), CustomerId(r.customer), ProductId(r.product), quantity, DestinationId(r.destination), DeliveryDate(Day(r.delivery))))
        }
        for ((i, r) in rows.withIndex()) apply(i, OrderCommand.ChangeDeliveryDate(OrderId(r.id), DeliveryDate(Day(r.newDate)), r.stockEnough))
        for ((i, r) in rows.withIndex()) apply(i, OrderCommand.Ship(OrderId(r.id)))
        return rows.mapIndexed { i, r ->
            when (val s = states[i]) {
                OrderState.Initial -> Result(r.id, 'I', 0)
                is OrderState.Placed -> Result(r.id, 'P', s.order.shipDate.day.value)
                is OrderState.Shipped -> Result(r.id, 'S', s.order.shipDate.day.value)
            }
        }
    }

    fun hash(out: List<Result>): String =
        MessageDigest.getInstance("SHA-256")
            .digest(out.joinToString(",") { "${it.id}:${it.tag}:${it.shipDate}" }.toByteArray())
            .joinToString("") { "%02x".format(it) }

    fun expectedHashes(): Map<Int, String> {
        val text = File(W1.dataDir(), "expected_w2.json").readText()
        return Regex("\"(\\d+)\":\\s*\\{[^}]*\"outputSha256\":\\s*\"([0-9a-f]+)\"")
            .findAll(text).associate { it.groupValues[1].toInt() to it.groupValues[2] }
    }
}
