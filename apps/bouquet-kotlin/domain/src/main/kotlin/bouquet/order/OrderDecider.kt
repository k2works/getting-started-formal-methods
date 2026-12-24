package bouquet.order

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import bouquet.order.OrderCommand.ChangeDeliveryDate
import bouquet.order.OrderCommand.PlaceOrder
import bouquet.order.OrderCommand.Ship
import bouquet.order.OrderError.AlreadyPlaced
import bouquet.order.OrderError.AlreadyShipped
import bouquet.order.OrderError.InsufficientStock
import bouquet.order.OrderError.NotPlaced
import bouquet.order.OrderError.OrderIdMismatch
import bouquet.order.OrderEvent.DeliveryDateChanged
import bouquet.order.OrderEvent.OrderPlaced
import bouquet.order.OrderEvent.OrderShipped
import bouquet.order.OrderState.Initial
import bouquet.order.OrderState.Placed
import bouquet.order.OrderState.Shipped

/** 受注の Decider。 */
object OrderDecider {
    // article:begin can-apply
    /** event を state に適用できるか（evolve の事前条件）。 */
    fun canApply(state: OrderState, event: OrderEvent): Boolean = when (state) {
        Initial -> event is OrderPlaced
        is Placed -> when (event) {
            is OrderShipped -> event.orderId == state.order.id
            is DeliveryDateChanged ->
                event.orderId == state.order.id && event.newShipDate.day.value == event.newDate.day.value - 1
            else -> false
        }
        is Shipped -> false
    }
    // article:end can-apply

    // article:begin applicable
    /** events を順に適用できるか。 */
    fun applicable(state: OrderState, events: List<OrderEvent>): Boolean {
        var current = state
        for (event in events) {
            if (!canApply(current, event)) return false
            current = evolve(current, event)
        }
        return true
    }
    // article:end applicable

    fun decide(state: OrderState, command: OrderCommand): Either<OrderError, List<OrderEvent>> = when (command) {
        // article:begin decide-place
        is PlaceOrder -> when (state) {
            Initial -> listOf<OrderEvent>(
                OrderPlaced(
                    Order(
                        command.orderId, command.customer, command.product, command.quantity,
                        command.destination, command.deliveryDate, Shipping.shipDate(command.deliveryDate),
                    ),
                ),
            ).right()
            else -> AlreadyPlaced(command.orderId).left()
        }
        // article:end decide-place
        // article:begin decide-ship
        is Ship -> when (state) {
            Initial -> NotPlaced(command.orderId).left()
            is Placed ->
                if (state.order.id == command.orderId) listOf<OrderEvent>(OrderShipped(command.orderId)).right()
                else OrderIdMismatch(state.order.id, command.orderId).left()
            is Shipped ->
                if (state.order.id == command.orderId) AlreadyShipped(command.orderId).left()
                else OrderIdMismatch(state.order.id, command.orderId).left()
        }
        // article:end decide-ship
        is ChangeDeliveryDate -> when (state) {
            Initial -> NotPlaced(command.orderId).left()
            is Placed -> when {
                state.order.id != command.orderId -> OrderIdMismatch(state.order.id, command.orderId).left()
                !command.stockEnough -> InsufficientStock(command.orderId, Shipping.shipDate(command.newDate)).left()
                else -> listOf<OrderEvent>(
                    DeliveryDateChanged(command.orderId, command.newDate, Shipping.shipDate(command.newDate)),
                ).right()
            }
            is Shipped ->
                if (state.order.id == command.orderId) AlreadyShipped(command.orderId).left()
                else OrderIdMismatch(state.order.id, command.orderId).left()
        }
    }

    // article:begin evolve
    fun evolve(state: OrderState, event: OrderEvent): OrderState {
        require(canApply(state, event)) { "適用できないイベントです" }
        return when {
            state is Initial && event is OrderPlaced -> Placed(event.order)
            state is Placed && event is OrderShipped -> Shipped(state.order)
            state is Placed && event is DeliveryDateChanged -> {
                val o = state.order
                Placed(Order(o.id, o.customer, o.product, o.quantity, o.destination, event.newDate, event.newShipDate))
            }
            else -> state
        }
    }
    // article:end evolve

    /** 履歴の再生。証明とテストのためだけに置く。 */
    fun replay(state: OrderState, events: List<OrderEvent>): OrderState {
        require(applicable(state, events)) { "適用できないイベント列です" }
        var current = state
        for (event in events) current = evolve(current, event)
        return current
    }
}
