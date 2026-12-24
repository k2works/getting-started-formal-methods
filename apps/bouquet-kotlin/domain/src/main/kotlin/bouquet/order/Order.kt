package bouquet.order

import bouquet.product.ProductId
import bouquet.product.Quantity

// 識別子。届け先の氏名・住所は持たない（文字列は持たない）。
@JvmInline value class OrderId(val value: Long)

@JvmInline value class CustomerId(val value: Long)

@JvmInline value class DestinationId(val value: Long)

// article:begin order-type
/**
 * 受注。
 *
 * BR-01（1 受注 = 1 届け先 = 1 商品）は、product・destination が 1 つずつの型で表す。
 * INV-02（出荷日は届け日の前日）は型の不変条件にする。INV-03（注文数量は正）は [Quantity] の不変条件で保たれる。
 * 届け日は [Day.MIN] より大きいので、`deliveryDate.day.value - 1` は桁あふれしない。
 */
data class Order(
    val id: OrderId,
    val customer: CustomerId,
    val product: ProductId,
    val quantity: Quantity,
    val destination: DestinationId,
    val deliveryDate: DeliveryDate,
    val shipDate: ShipDate,
) {
    init {
        require(shipDate.day.value == deliveryDate.day.value - 1) { "出荷日は届け日の前日でなければなりません" }
    }
}
// article:end order-type

// article:begin order-state
/** 受注の状態。状態モデル：[*] → 受注済 → 出荷済。Initial は [*]（まだ受け付けていない）。 */
sealed interface OrderState {
    data object Initial : OrderState

    data class Placed(val order: Order) : OrderState

    data class Shipped(val order: Order) : OrderState
}
// article:end order-state

sealed interface OrderCommand {
    // article:begin order-commands
    data class PlaceOrder(
        val orderId: OrderId,
        val customer: CustomerId,
        val product: ProductId,
        val quantity: Quantity,
        val destination: DestinationId,
        val deliveryDate: DeliveryDate,
    ) : OrderCommand

    data class Ship(val orderId: OrderId) : OrderCommand
    // article:end order-commands

    // article:begin change-delivery-date
    /**
     * 届け日変更（BUC-04）。[stockEnough] は、変更後の出荷日に花材が足りるか（INV-11）。
     * 在庫の判定は殻（CommandHandler）が行い、結果だけをここに渡す（Scala 版の ADR 0008 と同じ）。
     */
    data class ChangeDeliveryDate(
        val orderId: OrderId,
        val newDate: DeliveryDate,
        val stockEnough: Boolean,
    ) : OrderCommand
    // article:end change-delivery-date
}

sealed interface OrderEvent {
    // article:begin order-events
    data class OrderPlaced(val order: Order) : OrderEvent

    data class OrderShipped(val orderId: OrderId) : OrderEvent
    // article:end order-events

    data class DeliveryDateChanged(
        val orderId: OrderId,
        val newDate: DeliveryDate,
        val newShipDate: ShipDate,
    ) : OrderEvent
}

// article:begin order-errors
/** コマンドを拒否する理由。 */
sealed interface OrderError {
    data class AlreadyPlaced(val orderId: OrderId) : OrderError

    data class NotPlaced(val orderId: OrderId) : OrderError

    data class AlreadyShipped(val orderId: OrderId) : OrderError

    data class OrderIdMismatch(val expected: OrderId, val actual: OrderId) : OrderError

    data class InsufficientStock(val orderId: OrderId, val shipDate: ShipDate) : OrderError
}
// article:end order-errors
