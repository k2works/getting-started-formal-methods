package bouquet.product

import stainless.lang.*

// 識別子。永続化の採番はドメインの外で行うので、値の制約は置かない。
final case class ItemId(value: BigInt)
final case class ProductId(value: BigInt)
final case class SupplierId(value: BigInt)

// article:begin quantity
/** 数量。INV-03: 数量は正である。生成は from を通す（外部入力は Either で受ける）。 */
final case class Quantity(value: BigInt):
  require(value > 0)

object Quantity:
  def from(value: BigInt): Either[ProductError, Quantity] =
    if value > 0 then Right(Quantity(value)) else Left(ProductError.NonPositiveQuantity)
// article:end quantity

/** 品質維持日数：入荷後に花束へ使える日数（1 以上）。 */
final case class ShelfLifeDays(value: BigInt):
  require(value > 0)

object ShelfLifeDays:
  def from(value: BigInt): Either[ProductError, ShelfLifeDays] =
    if value > 0 then Right(ShelfLifeDays(value)) else Left(ProductError.NonPositiveShelfLife)

/** 購入単位：発注できる数量の単位（1 以上）。 */
final case class PurchaseUnit(value: BigInt):
  require(value > 0)

object PurchaseUnit:
  def from(value: BigInt): Either[ProductError, PurchaseUnit] =
    if value > 0 then Right(PurchaseUnit(value)) else Left(ProductError.NonPositivePurchaseUnit)

/** リードタイム：発注から入荷までの日数（0 以上。当日入荷を許す）。 */
final case class LeadTimeDays(value: BigInt):
  require(value >= 0)

object LeadTimeDays:
  def from(value: BigInt): Either[ProductError, LeadTimeDays] =
    if value >= 0 then Right(LeadTimeDays(value)) else Left(ProductError.NegativeLeadTime)
