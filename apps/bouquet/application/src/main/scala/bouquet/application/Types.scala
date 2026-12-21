package bouquet.application

import bouquet.inventory.InventoryEvent
import bouquet.order.{OrderEvent, OrderId}
import bouquet.product.ItemId

/** イベントストリームの名前。 */
final case class StreamId(value: String)

object StreamId:
  def order(id: OrderId): StreamId  = StreamId(s"order-${id.value}")
  def stock(item: ItemId): StreamId = StreamId(s"stock-${item.value}")

/** コマンドの識別子。呼び出し側が付け、再送でも同じ値にする（INV-14、仮定 A-39）。 */
final case class CommandId(value: String)

/** ストアに入るイベント。集約ごとの domain のイベントを 1 つの型にまとめる。 */
sealed trait StoredEvent
object StoredEvent:
  final case class OrderEv(event: OrderEvent)     extends StoredEvent
  final case class StockEv(event: InventoryEvent) extends StoredEvent

/** 1 つのストリームへの追記。expected は、判断のもとにした（読んだ）バージョン。events が空なら検査だけ行う。 */
final case class Append(stream: StreamId, expected: Int, events: List[StoredEvent])

sealed trait AppendError
object AppendError:
  final case class VersionConflict(stream: StreamId, expected: Int, actual: Int) extends AppendError
  final case class DuplicateCommand(commandId: CommandId)                        extends AppendError
