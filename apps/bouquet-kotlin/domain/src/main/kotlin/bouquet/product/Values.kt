package bouquet.product

import arrow.core.Either
import arrow.core.left
import arrow.core.right

// 識別子。永続化の採番はドメインの外で行うので、値の制約は置かない。
@JvmInline value class ItemId(val value: Long)

@JvmInline value class ProductId(val value: Long)

@JvmInline value class SupplierId(val value: Long)

// article:begin quantity
/**
 * 数量。INV-03: 数量は正である。生成は from を通す（外部入力は Either で受ける）。
 * 上限 [MAX]（仮定 A-K1）を持つ。`Long` の掛け算が桁あふれしないようにするため（第 2 章）。
 */
@JvmInline
value class Quantity(val value: Long) {
    init {
        require(value in 1..MAX) { "数量は 1 以上 $MAX 以下でなければなりません" }
    }

    companion object {
        const val MAX: Long = 1_000_000L

        fun from(value: Long): Either<ProductError, Quantity> =
            when {
                value <= 0 -> ProductError.NonPositiveQuantity.left()
                value > MAX -> ProductError.QuantityTooLarge.left()
                else -> Quantity(value).right()
            }
    }
}
// article:end quantity

/** 品質維持日数：入荷後に花束へ使える日数（1 以上）。 */
@JvmInline
value class ShelfLifeDays(val value: Long) {
    init {
        require(value > 0)
    }

    companion object {
        fun from(value: Long): Either<ProductError, ShelfLifeDays> =
            if (value > 0) ShelfLifeDays(value).right() else ProductError.NonPositiveShelfLife.left()
    }
}

/** 購入単位：発注できる数量の単位（1 以上）。 */
@JvmInline
value class PurchaseUnit(val value: Long) {
    init {
        require(value > 0)
    }

    companion object {
        fun from(value: Long): Either<ProductError, PurchaseUnit> =
            if (value > 0) PurchaseUnit(value).right() else ProductError.NonPositivePurchaseUnit.left()
    }
}

/** リードタイム：発注から入荷までの日数（0 以上。当日入荷を許す）。 */
@JvmInline
value class LeadTimeDays(val value: Long) {
    init {
        require(value >= 0)
    }

    companion object {
        fun from(value: Long): Either<ProductError, LeadTimeDays> =
            if (value >= 0) LeadTimeDays(value).right() else ProductError.NegativeLeadTime.left()
    }
}
