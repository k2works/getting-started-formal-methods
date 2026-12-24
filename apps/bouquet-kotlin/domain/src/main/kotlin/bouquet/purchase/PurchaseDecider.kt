package bouquet.purchase

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import bouquet.order.Day
import bouquet.product.Item
import bouquet.product.PurchaseUnit
import bouquet.product.Quantity

sealed interface PurchaseCommand {
    /** 発注の登録。[item] は呼び出し側が引いて渡す（A-24）。数量・日付は値オブジェクトで受ける。 */
    data class PlaceOrder(
        val id: PurchaseOrderId,
        val item: Item,
        val quantity: Quantity,
        val orderedOn: Day,
        val expectedOn: Day,
    ) : PurchaseCommand

    data class RegisterArrival(val orderId: PurchaseOrderId, val arrivedOn: Day) : PurchaseCommand
}

sealed interface PurchaseEvent {
    data class OrderPlaced(val order: PurchaseOrder) : PurchaseEvent

    data class ArrivalRegistered(val orderId: PurchaseOrderId, val arrivedOn: Day, val quantity: Quantity) : PurchaseEvent
}

sealed interface PurchaseError {
    data class DuplicateOrder(val id: PurchaseOrderId) : PurchaseError

    data class QuantityNotMultipleOfUnit(val unit: PurchaseUnit, val quantity: Quantity) : PurchaseError

    data class ExpectedBeforeLeadTime(val earliest: Day) : PurchaseError

    /** 発注日 + リードタイムが `Long` で表せない（最短の入荷予定日を日として作れない）。 */
    data object LeadTimeBeyondCalendar : PurchaseError

    data class UnknownOrder(val id: PurchaseOrderId) : PurchaseError

    data class AlreadyReceived(val id: PurchaseOrderId) : PurchaseError

    data class ArrivalBeforeOrder(val orderedOn: Day, val arrivedOn: Day) : PurchaseError
}

/** 発注と入荷の Decider。evolve は全域関数（不変条件は [PurchaseOrder] の require が守る）。 */
object PurchaseDecider {
    // article:begin place-order
    /** 発注の登録の検査。INV-04・05 を満たすときだけ受理し、満たすなら必ず受理する（過剰に拒否しない）。 */
    fun placeOrder(c: PurchaseCommand.PlaceOrder): Either<PurchaseError, PurchaseOrder> {
        val item = c.item
        if (!PurchaseRules.isMultiple(c.quantity, item.purchaseUnit)) {
            return PurchaseError.QuantityNotMultipleOfUnit(item.purchaseUnit, c.quantity).left()
        }
        if (!PurchaseRules.meetsLeadTime(c.orderedOn, c.expectedOn, item.leadTime)) {
            val earliest = PurchaseRules.earliestExpected(c.orderedOn, item.leadTime)
                ?: return PurchaseError.LeadTimeBeyondCalendar.left()
            return PurchaseError.ExpectedBeforeLeadTime(earliest).left()
        }
        return PurchaseOrder(
            c.id, item.id, item.supplier, c.quantity, item.purchaseUnit, item.leadTime,
            c.orderedOn, c.expectedOn, PurchaseStatus.Ordered,
        ).right()
    }
    // article:end place-order

    fun decide(state: List<PurchaseOrder>, command: PurchaseCommand): Either<PurchaseError, List<PurchaseEvent>> =
        when (command) {
            is PurchaseCommand.PlaceOrder ->
                if (state.any { it.id == command.id }) PurchaseError.DuplicateOrder(command.id).left()
                else placeOrder(command).map { listOf<PurchaseEvent>(PurchaseEvent.OrderPlaced(it)) }
            is PurchaseCommand.RegisterArrival -> {
                val order = state.firstOrNull { it.id == command.orderId }
                when {
                    order == null -> PurchaseError.UnknownOrder(command.orderId).left()
                    order.status is PurchaseStatus.Received -> PurchaseError.AlreadyReceived(command.orderId).left()
                    command.arrivedOn.value < order.orderedOn.value ->
                        PurchaseError.ArrivalBeforeOrder(order.orderedOn, command.arrivedOn).left()
                    else -> listOf<PurchaseEvent>(
                        PurchaseEvent.ArrivalRegistered(command.orderId, command.arrivedOn, order.quantity),
                    ).right()
                }
            }
        }

    fun evolve(state: List<PurchaseOrder>, event: PurchaseEvent): List<PurchaseOrder> = when (event) {
        is PurchaseEvent.OrderPlaced -> listOf(event.order) + state
        is PurchaseEvent.ArrivalRegistered -> state.map {
            if (it.id == event.orderId && it.status is PurchaseStatus.Ordered) {
                it.copy(status = PurchaseStatus.Received(event.arrivedOn))
            } else {
                it
            }
        }
    }

    /** 発注数量の合計（evolve で数量が変わらないことの確認に使う）。 */
    fun totalQuantity(orders: List<PurchaseOrder>): Long = orders.sumOf { it.quantity.value }
}
