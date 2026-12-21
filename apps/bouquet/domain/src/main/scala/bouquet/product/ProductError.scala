package bouquet.product

/** unit-product で外部入力を拒否する理由。 */
sealed trait ProductError
object ProductError:
  case object NonPositiveQuantity        extends ProductError
  case object NonPositiveShelfLife       extends ProductError
  case object NonPositivePurchaseUnit    extends ProductError
  case object NegativeLeadTime           extends ProductError
  case object EmptyComposition           extends ProductError
  case class DuplicateItem(item: ItemId) extends ProductError
