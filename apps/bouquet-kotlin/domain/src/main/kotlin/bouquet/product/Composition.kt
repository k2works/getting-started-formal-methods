package bouquet.product

import arrow.core.Either
import arrow.core.left
import arrow.core.right

/** 商品構成の 1 行：単品と、花束 1 個に必要な数量。 */
data class CompositionLine(val item: ItemId, val quantity: Quantity)

/**
 * 商品構成。BR-04: 商品（花束）は、単品と数量の組合せとして事前に定義する。
 * 仮定 A-4・A-5: 構成は空にできず、同じ単品は 1 回だけ出る。
 */
data class Composition(val product: ProductId, val lines: List<CompositionLine>) {
    init {
        require(lines.isNotEmpty() && findDuplicate(lines) == null)
    }

    companion object {
        /** 最初に重複して現れる単品。無ければ null。 */
        fun findDuplicate(lines: List<CompositionLine>): ItemId? {
            for (i in lines.indices) {
                for (j in i + 1 until lines.size) {
                    if (lines[j].item == lines[i].item) return lines[i].item
                }
            }
            return null
        }

        fun from(product: ProductId, lines: List<CompositionLine>): Either<ProductError, Composition> {
            if (lines.isEmpty()) return ProductError.EmptyComposition.left()
            val duplicate = findDuplicate(lines)
            return if (duplicate != null) ProductError.DuplicateItem(duplicate).left() else Composition(product, lines).right()
        }

        /** 構成の行の数量の合計。 */
        fun totalQuantity(lines: List<CompositionLine>): Long {
            var total = 0L
            for (line in lines) total += line.quantity.value
            return total
        }

        // article:begin scale
        /**
         * 各行の数量を花束の個数倍にする。倍にした数量が [Quantity.MAX] を超える行があれば、その単品を添えて Left を返す。
         * 数量は [Quantity.MAX] 以下なので、積は `Long` に収まる（桁あふれしない）。
         */
        fun scale(lines: List<CompositionLine>, bouquets: Quantity): Either<ProductError, List<CompositionLine>> {
            val scaled = ArrayList<CompositionLine>(lines.size)
            for (line in lines) {
                val product = line.quantity.value * bouquets.value
                if (product > Quantity.MAX) return ProductError.ScaledQuantityTooLarge(line.item).left()
                scaled.add(CompositionLine(line.item, Quantity(product)))
            }
            return scaled.right()
        }
        // article:end scale

        /** 花束を bouquets 個作るために必要な単品ごとの数量。 */
        fun requiredItems(composition: Composition, bouquets: Quantity): Either<ProductError, List<CompositionLine>> =
            scale(composition.lines, bouquets)
    }
}
