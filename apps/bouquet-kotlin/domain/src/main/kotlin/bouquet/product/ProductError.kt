package bouquet.product

/** unit-product で外部入力を拒否する理由。 */
sealed interface ProductError {
    data object NonPositiveQuantity : ProductError
    data object QuantityTooLarge : ProductError
    data class ScaledQuantityTooLarge(val item: ItemId) : ProductError
    data object NonPositiveShelfLife : ProductError
    data object NonPositivePurchaseUnit : ProductError
    data object NegativeLeadTime : ProductError
    data object EmptyComposition : ProductError
    data class DuplicateItem(val item: ItemId) : ProductError
}
