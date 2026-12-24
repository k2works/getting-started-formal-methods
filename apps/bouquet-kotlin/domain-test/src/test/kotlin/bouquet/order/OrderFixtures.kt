package bouquet.order

import arrow.core.Either
import bouquet.order.OrderCommand.PlaceOrder
import bouquet.order.OrderState.Initial
import bouquet.order.OrderState.Placed
import bouquet.product.ProductId
import bouquet.product.Quantity

/** 受注のテストで使う値と、コマンド列の適用。 */
object OrderFixtures {
    fun place(orderId: Long = 1, quantity: Long = 3, deliveryDay: Long = 20000): PlaceOrder = PlaceOrder(
        OrderId(orderId),
        CustomerId(5),
        ProductId(7),
        Quantity(quantity),
        DestinationId(9),
        DeliveryDate(Day(deliveryDay)),
    )

    fun orderOf(c: PlaceOrder): Order = Order(
        c.orderId, c.customer, c.product, c.quantity, c.destination, c.deliveryDate,
        ShipDate(Day(c.deliveryDate.day.value - 1)),
    )

    fun placed(c: PlaceOrder = place()): OrderState = Placed(orderOf(c))

    /** コマンド列を順に decide → evolve で適用し、状態と、これまでに出たイベントを返す。拒否されたコマンドは無視する。 */
    fun runCommands(commands: List<OrderCommand>, start: OrderState = Initial): Pair<OrderState, List<OrderEvent>> {
        var state = start
        val events = ArrayList<OrderEvent>()
        for (command in commands) {
            when (val result = OrderDecider.decide(state, command)) {
                is Either.Right -> for (e in result.value) {
                    state = OrderDecider.evolve(state, e)
                    events.add(e)
                }
                is Either.Left -> Unit
            }
        }
        return state to events
    }
}
