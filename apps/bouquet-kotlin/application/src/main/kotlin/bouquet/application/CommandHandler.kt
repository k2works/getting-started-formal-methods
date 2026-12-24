package bouquet.application

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.left
import arrow.core.right
import bouquet.application.StoredEvent.OrderEv
import bouquet.application.StoredEvent.StockEv
import bouquet.inventory.InventoryCommand
import bouquet.inventory.InventoryDecider
import bouquet.inventory.InventoryError
import bouquet.inventory.InventoryEvent
import bouquet.inventory.Lot
import bouquet.order.Day
import bouquet.order.DeliveryDate
import bouquet.order.OrderCommand
import bouquet.order.OrderDecider
import bouquet.order.OrderError
import bouquet.order.OrderEvent
import bouquet.order.OrderId
import bouquet.order.OrderState
import bouquet.order.Shipping
import bouquet.product.Composition
import bouquet.product.CompositionLine
import bouquet.product.ProductId

/**
 * コマンドハンドラ：読む → 判断（Decider）→ 追記 → 競合なら再試行。業務ルールは Decider にだけある。
 * 受注と単品ごとの在庫は別のストリームで、1 回の判断で変わる分を、1 回の追記にまとめる。
 * 届け日変更の回数の上限（A-35）は、ここ（殻）に置く。Decider は回数を数えない。
 */
class CommandHandler(
    private val store: EventStore,
    private val catalog: Map<ProductId, Composition>,
    private val maxRetries: Int = 3,
    private val maxDeliveryChanges: Int = 3,
) {
    /** 単品 1 つ分の読み取り結果：構成の行、ストリームのバージョン、イベント、復元した在庫。 */
    private class Loaded(
        val line: CompositionLine,
        val version: Int,
        val events: List<StoredEvent>,
        val stock: bouquet.inventory.Stock,
    )

    fun receiveLot(commandId: CommandId, lot: Lot): Result = retrying(commandId) {
        val (version, events) = store.load(StreamId.OfStock(lot.item))
        val stock = Projections.stock(events)
        val plan = InventoryDecider.decide(stock, InventoryCommand.ReceiveLot(lot))
            .stockRejected()
            .map { listOf(Append(StreamId.OfStock(lot.item), version, it.map(::StockEv))) }
        run(commandId, plan)
    }

    // article:begin place-order
    fun placeOrder(commandId: CommandId, command: OrderCommand.PlaceOrder): Result = retrying(commandId) {
        val composition = catalog[command.product] ?: return@retrying AppError.UnknownProduct(command.product).left()
        val lines = Composition.requiredItems(composition, command.quantity).fold(
            { return@retrying AppError.ProductRejected(it).left() },
            { it },
        )
        val (orderVersion, orderEvents) = store.load(StreamId.OfOrder(command.orderId))
        val shipDay = Shipping.shipDate(command.deliveryDate).day
        val plan = OrderDecider.decide(Projections.order(orderEvents), command)
            .orderRejected()
            .flatMap { events ->
                allocations(loadStocks(lines), command.orderId, shipDay, release = false).map { stockAppends ->
                    listOf(Append(StreamId.OfOrder(command.orderId), orderVersion, events.map(::OrderEv))) + stockAppends
                }
            }
        run(commandId, plan)
    }
    // article:end place-order

    /** 出荷：受注を出荷済にし、引当済を消費する（在庫から出ていく）。 */
    // article:begin ship
    fun ship(commandId: CommandId, orderId: OrderId): Result = retrying(commandId) {
        val (version, events) = store.load(StreamId.OfOrder(orderId))
        val state = Projections.order(events)
        val plan = OrderDecider.decide(state, OrderCommand.Ship(orderId))
            .orderRejected()
            .flatMap { orderEvents ->
                val order = (state as OrderState.Placed).order
                val composition = catalog[order.product] ?: return@flatMap AppError.UnknownProduct(order.product).left()
                val lines = Composition.requiredItems(composition, order.quantity).fold(
                    { return@flatMap AppError.ProductRejected(it).left() },
                    { it },
                )
                consumptions(loadStocks(lines), orderId).map { stockAppends ->
                    listOf(Append(StreamId.OfOrder(orderId), version, orderEvents.map(::OrderEv))) + stockAppends
                }
            }
        run(commandId, plan)
    }
    // article:end ship

    // article:begin change-delivery-date
    /** 届け日変更：旧い引当を解放してから、新しい出荷日で引き当て直す。回数の上限（A-35）は、ここで検査する。 */
    fun changeDeliveryDate(commandId: CommandId, orderId: OrderId, newDate: DeliveryDate, today: Day): Result = retrying(commandId) {
        val (version, events) = store.load(StreamId.OfOrder(orderId))
        val state = Projections.order(events)
        if (state !is OrderState.Placed) {
            // 受付済でなければ、Decider が NotPlaced・AlreadyShipped などを返す（在庫は見ない）
            val plan = OrderDecider.decide(state, OrderCommand.ChangeDeliveryDate(orderId, newDate, false))
                .orderRejected()
                .map { listOf(Append(StreamId.OfOrder(orderId), version, it.map(::OrderEv))) }
            return@retrying run(commandId, plan)
        }
        val changes = events.count { it is OrderEv && it.event is OrderEvent.DeliveryDateChanged }
        if (changes >= maxDeliveryChanges) return@retrying AppError.ChangeLimitReached(orderId, maxDeliveryChanges).left()
        val composition = catalog[state.order.product] ?: return@retrying AppError.UnknownProduct(state.order.product).left()
        val lines = Composition.requiredItems(composition, state.order.quantity).fold(
            { return@retrying AppError.ProductRejected(it).left() },
            { it },
        )
        val newShip = Shipping.shipDate(newDate).day
        // A-30：出荷日が現在日より前には変更できない（現在日と同じ日は通る）
        if (newShip.value < today.value) return@retrying AppError.ShipDateInPast(orderId, newShip, today).left()
        val reallocations = allocations(loadStocks(lines), orderId, newShip, release = true)
        // 足りるか（stockEnough）は、在庫の Decider が引当を認めるかで導出する
        val command = OrderCommand.ChangeDeliveryDate(orderId, newDate, reallocations.isRight())
        val plan = OrderDecider.decide(state, command)
            .orderRejected()
            .flatMap { orderEvents ->
                reallocations.map { stockAppends ->
                    listOf(Append(StreamId.OfOrder(orderId), version, orderEvents.map(::OrderEv))) + stockAppends
                }
            }
        run(commandId, plan)
    }
    // article:end change-delivery-date

    /** 単品ごとに、（必要なら旧引当を解放して）引き当てる追記を作る。 */
    private fun allocations(
        loaded: List<Loaded>,
        orderId: OrderId,
        shipDay: bouquet.order.Day,
        release: Boolean,
    ): Either<AppError, List<Append>> {
        val appends = ArrayList<Append>()
        for (l in loaded) {
            val picks = if (release) Projections.activePicks(l.events, orderId) else emptyList()
            val releaseEvents: List<InventoryEvent> =
                if (picks.isEmpty()) emptyList() else listOf(InventoryEvent.StockReleased(orderId, picks))
            val released = releaseEvents.fold(l.stock) { s, e -> InventoryDecider.evolve(s, e) }
            val decided = InventoryDecider.decide(released, InventoryCommand.Allocate(orderId, shipDay, l.line.quantity))
            when (decided) {
                is Either.Left -> return AppError.StockRejected(decided.value).left()
                is Either.Right -> appends.add(
                    Append(StreamId.OfStock(l.line.item), l.version, (releaseEvents + decided.value).map(::StockEv)),
                )
            }
        }
        return appends.right()
    }

    /** 単品ごとに、受注の現在の引当を消費する追記を作る。 */
    private fun consumptions(loaded: List<Loaded>, orderId: OrderId): Either<AppError, List<Append>> {
        val appends = ArrayList<Append>()
        for (l in loaded) {
            val picks = Projections.activePicks(l.events, orderId)
            if (picks.isEmpty()) continue
            val decided = InventoryDecider.decide(l.stock, InventoryCommand.Consume(orderId, picks))
            when (decided) {
                is Either.Left -> return AppError.StockRejected(decided.value).left()
                is Either.Right -> appends.add(Append(StreamId.OfStock(l.line.item), l.version, decided.value.map(::StockEv)))
            }
        }
        return appends.right()
    }

    // article:begin retrying
    /** 処理済なら Duplicate。競合のときだけ、上限まで最初から読み直して再試行する。 */
    private fun retrying(commandId: CommandId, attempt: () -> Result): Result {
        var left = maxRetries
        while (true) {
            // 処理済の commandId は判断し直さない（INV-14）。追記の側でも検査しているので、すれ違っても二重にはならない
            val result = if (store.processed(commandId)) AppError.Duplicate(commandId).left() else attempt()
            if (result is Either.Left && result.value is AppError.Conflict && left > 0) left-- else return result
        }
    }
    // article:end retrying

    private fun run(commandId: CommandId, plan: Either<AppError, List<Append>>): Result = when (plan) {
        is Either.Left -> plan
        is Either.Right -> when (val r = store.append(commandId, plan.value)) {
            is Either.Right -> Unit.right()
            is Either.Left -> when (val e = r.value) {
                is AppendError.VersionConflict -> AppError.Conflict(e).left()
                is AppendError.DuplicateCommand -> AppError.Duplicate(e.commandId).left()
            }
        }
    }

    private fun <T> Either<OrderError, T>.orderRejected(): Either<AppError, T> = mapLeft { AppError.OrderRejected(it) }

    private fun <T> Either<InventoryError, T>.stockRejected(): Either<AppError, T> = mapLeft { AppError.StockRejected(it) }

    private fun loadStocks(lines: List<CompositionLine>): List<Loaded> = lines.map { line ->
        val (version, events) = store.load(StreamId.OfStock(line.item))
        Loaded(line, version, events, Projections.stock(events))
    }
}
