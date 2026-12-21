package bouquet.product

import stainless.lang.*

/** 単品（花の材料）。BR-05: 仕入先は 1 つだけ持つ（型で表す）。 */
final case class Item(
    id: ItemId,
    shelfLife: ShelfLifeDays,
    purchaseUnit: PurchaseUnit,
    leadTime: LeadTimeDays,
    supplier: SupplierId
)

object Item:
  /** 外部入力（数値）から単品を作る。最初に見つかった不正で Left を返す。 */
  def from(
      id: BigInt,
      shelfLife: BigInt,
      purchaseUnit: BigInt,
      leadTime: BigInt,
      supplier: BigInt
  ): Either[ProductError, Item] = ShelfLifeDays.from(shelfLife) match
    case Left(e)  => Left(e)
    case Right(s) => PurchaseUnit.from(purchaseUnit) match
        case Left(e)  => Left(e)
        case Right(p) => LeadTimeDays.from(leadTime) match
            case Left(e)  => Left(e)
            case Right(l) => Right(Item(ItemId(id), s, p, l, SupplierId(supplier)))
