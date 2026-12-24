package bouquet.application

import arrow.core.Either
import bouquet.inventory.InventoryError
import bouquet.inventory.InventoryEvent
import bouquet.order.Day
import bouquet.order.OrderError
import bouquet.order.OrderEvent
import bouquet.order.OrderId
import bouquet.product.ItemId
import bouquet.product.ProductError
import bouquet.product.ProductId

/** コマンドの識別子。再送を見分けるために使う（INV-14）。 */
@JvmInline value class CommandId(val value: Long)

/** イベントの流れ（ストリーム）。受注ごと、単品ごとに 1 つ。 */
sealed interface StreamId {
    data class OfOrder(val id: OrderId) : StreamId
    data class OfStock(val item: ItemId) : StreamId
}

/** ストアに入れるイベント。受注のものと、在庫のものを、1 つの型にまとめる。 */
sealed interface StoredEvent {
    data class OrderEv(val event: OrderEvent) : StoredEvent
    data class StockEv(val event: InventoryEvent) : StoredEvent
}

/** 追記 1 件：ストリームと、読んだときのバージョン（期待バージョン）と、足すイベント。 */
data class Append(val stream: StreamId, val expected: Int, val events: List<StoredEvent>)

sealed interface AppendError {
    data class VersionConflict(val stream: StreamId, val expected: Int, val actual: Int) : AppendError
    data class DuplicateCommand(val commandId: CommandId) : AppendError
}

sealed interface AppError {
    data class OrderRejected(val error: OrderError) : AppError
    data class StockRejected(val error: InventoryError) : AppError
    data class ProductRejected(val error: ProductError) : AppError
    data class UnknownProduct(val product: ProductId) : AppError
    /** 届け日変更の回数が上限に達した（A-35）。 */
    data class ChangeLimitReached(val orderId: OrderId, val limit: Int) : AppError
    /** 変更後の出荷日が、現在日より前（A-30）。 */
    data class ShipDateInPast(val orderId: OrderId, val shipDate: Day, val today: Day) : AppError
    data class Conflict(val error: AppendError.VersionConflict) : AppError
    data class Duplicate(val commandId: CommandId) : AppError
}

typealias Result = Either<AppError, Unit>
