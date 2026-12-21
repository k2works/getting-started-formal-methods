package bouquet.application

import bouquet.inventory.InventoryError
import bouquet.order.{Day, OrderError, OrderId}
import bouquet.product.ProductId

/** application が返すエラー。業務ルールの拒否は domain のエラーをそのまま包む。 */
sealed trait AppError
object AppError:
  final case class OrderRejected(error: OrderError)         extends AppError
  final case class StockRejected(error: InventoryError)     extends AppError
  final case class UnknownProduct(product: ProductId)       extends AppError
  /** 再試行しても期待バージョンが合わなかった。呼び出し側（人や上位の仕組み）が判断する。 */
  final case class Conflict(error: AppendError.VersionConflict) extends AppError
  /** 同じ commandId は処理済（INV-14）。 */
  final case class Duplicate(commandId: CommandId)          extends AppError
  /** 届け日変更の回数の上限（仮定 A-35。上限が無いと L-01 に反例）。 */
  final case class ChangeLimitReached(orderId: OrderId, limit: Int) extends AppError
  /** 変更後の出荷日が現在日より前（仮定 A-30）。 */
  final case class ShipDateInPast(orderId: OrderId, shipDate: Day, today: Day) extends AppError
