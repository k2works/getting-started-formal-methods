package bouquet.product

import arrow.core.Either
import arrow.core.raise.either

/** 単品（花の材料）。BR-05: 仕入先は 1 つだけ持つ（型で表す）。 */
data class Item(
    val id: ItemId,
    val shelfLife: ShelfLifeDays,
    val purchaseUnit: PurchaseUnit,
    val leadTime: LeadTimeDays,
    val supplier: SupplierId,
) {
    companion object {
        /** 外部入力（数値）から単品を作る。最初に見つかった不正で Left を返す。 */
        fun from(id: Long, shelfLife: Long, purchaseUnit: Long, leadTime: Long, supplier: Long): Either<ProductError, Item> =
            either {
                val s = ShelfLifeDays.from(shelfLife).bind()
                val p = PurchaseUnit.from(purchaseUnit).bind()
                val l = LeadTimeDays.from(leadTime).bind()
                Item(ItemId(id), s, p, l, SupplierId(supplier))
            }
    }
}
