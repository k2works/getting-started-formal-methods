package bouquet.order

import arrow.core.Either
import bouquet.order.OrderCommand.ChangeDeliveryDate
import bouquet.order.OrderCommand.PlaceOrder
import bouquet.order.OrderCommand.Ship
import bouquet.order.OrderEvent.OrderPlaced
import bouquet.order.OrderEvent.OrderShipped
import bouquet.order.OrderState.Initial
import bouquet.order.OrderState.Placed
import bouquet.order.OrderState.Shipped
import bouquet.product.ProductId
import bouquet.product.Quantity
import org.bmc4j.Bmc.anyBoolean
import org.bmc4j.Bmc.anyInt
import org.bmc4j.Bmc.anyLong
import org.bmc4j.Bmc.assume
import org.bmc4j.Bmc.check
import org.bmc4j.BmcProof
import org.bmc4j.kotlin.assumeValid

class OrderProofs {
    // article:begin order-symbolic
    /** 値がどれも任意（不変条件を満たす）の受注。出荷日は届け日の前日。 */
    private fun symbolicOrder(): Order {
        val delivery = assumeValid { DeliveryDate(Day(anyLong())) }
        return Order(
            OrderId(anyLong()), CustomerId(anyLong()), ProductId(anyLong()),
            assumeValid { Quantity(anyLong()) }, DestinationId(anyLong()),
            delivery, Shipping.shipDate(delivery),
        )
    }

    /** 初期・受注済・出荷済のどれか（受注の中身は任意）。 */
    private fun symbolicState(): OrderState {
        val kind = anyInt()
        assume(kind in 0..2)
        return if (kind == 0) Initial else if (kind == 1) Placed(symbolicOrder()) else Shipped(symbolicOrder())
    }

    /** 受付・出荷・届け日変更のどれか（値は任意）。 */
    private fun symbolicCommand(): OrderCommand {
        val kind = anyInt()
        assume(kind in 0..2)
        return if (kind == 0) {
            PlaceOrder(
                OrderId(anyLong()), CustomerId(anyLong()), ProductId(anyLong()),
                assumeValid { Quantity(anyLong()) }, DestinationId(anyLong()),
                assumeValid { DeliveryDate(Day(anyLong())) },
            )
        } else if (kind == 1) {
            Ship(OrderId(anyLong()))
        } else {
            ChangeDeliveryDate(OrderId(anyLong()), assumeValid { DeliveryDate(Day(anyLong())) }, anyBoolean())
        }
    }
    // article:end order-symbolic

    // article:begin place-proof
    /** INV-02・INV-03・BR-01: 受付が通ったとき、受注はコマンドの値を 1 つずつ持ち、出荷日は届け日の前日。 */
    @BmcProof
    fun `INV-02 受付が通ると出荷日は届け日の前日`() {
        val state = symbolicState()
        val c = symbolicCommand()
        if (c !is PlaceOrder) return
        val result = OrderDecider.decide(state, c)
        if (result is Either.Right) {
            check(state == Initial)
            check(result.value.size == 1)
            val event = result.value[0]
            check(event is OrderPlaced)
            val o = (event as OrderPlaced).order
            check(o.product == c.product && o.quantity == c.quantity && o.destination == c.destination)
            check(o.shipDate.day.value == o.deliveryDate.day.value - 1)
        }
    }
    // article:end place-proof

    // article:begin only-placed-can-ship
    /** INV-09（前半）: 出荷できるのは受注済の受注だけ。 */
    @BmcProof
    fun `INV-09 出荷できるのは受注済だけ`() {
        val state = symbolicState()
        val result = OrderDecider.decide(state, Ship(OrderId(anyLong())))
        if (result is Either.Right) check(state is Placed)
    }
    // article:end only-placed-can-ship

    // article:begin shipped-rejects-date-change
    /** INV-08: 出荷済の受注には、どの届け日変更も通らない（足りる場合でも）。 */
    @BmcProof
    fun `INV-08 出荷済には届け日変更が通らない`() {
        val order = symbolicOrder()
        val c = ChangeDeliveryDate(OrderId(anyLong()), assumeValid { DeliveryDate(Day(anyLong())) }, anyBoolean())
        check(OrderDecider.decide(Shipped(order), c).isLeft())
    }
    // article:end shipped-rejects-date-change

    // article:begin date-change-proof
    /** INV-11: 届け日変更が通るのは、変更後の出荷日に花材が足りる場合だけ。通ったあとの出荷日は新しい届け日の前日。 */
    @BmcProof
    fun `INV-11 届け日変更が通るのは足りるときだけ`() {
        val state = symbolicState()
        val c = ChangeDeliveryDate(OrderId(anyLong()), assumeValid { DeliveryDate(Day(anyLong())) }, anyBoolean())
        val result = OrderDecider.decide(state, c)
        if (result is Either.Right) {
            check(c.stockEnough)
            check(result.value.size == 1)
            val event = result.value[0]
            check(event is OrderEvent.DeliveryDateChanged)
            val e = event as OrderEvent.DeliveryDateChanged
            check(e.newDate == c.newDate && e.newShipDate.day.value == e.newDate.day.value - 1)
        }
    }
    // article:end date-change-proof

    // article:begin decide-applicable-proof
    /** decide が返すイベント列は、必ず、その状態に適用できる（evolve の事前条件を満たす）。 */
    @BmcProof
    fun `decide が返すイベントは、適用できる`() {
        val state = symbolicState()
        val result = OrderDecider.decide(state, symbolicCommand())
        if (result is Either.Right) check(OrderDecider.applicable(state, result.value))
    }
    // article:end decide-applicable-proof

    // article:begin shipped-at-most-once-proof
    /**
     * INV-09（履歴全体）: 初期状態から、任意のコマンドを 3 手まで送っても、OrderShipped は 1 回を超えて出ない。
     * 拒否されたコマンドは状態を変えない。手数 3 の範囲での証明で、それより長い列は性質テストで確かめる。
     */
    @BmcProof(unwind = 5, timeoutSeconds = 200)
    fun `INV-09 3 手までのコマンド列で OrderShipped は 1 回以下`() {
        var state: OrderState = Initial
        var shipped = 0
        for (step in 0 until 3) {
            val result = OrderDecider.decide(state, symbolicCommand())
            if (result is Either.Right) {
                for (event in result.value) {
                    if (event is OrderShipped) shipped += 1
                    state = OrderDecider.evolve(state, event)
                }
            }
        }
        check(shipped <= 1)
    }

    // article:end shipped-at-most-once-proof
}
