package bouquet.inventory

import bouquet.order.Day
import bouquet.product.ItemId
import bouquet.product.Quantity

@JvmInline value class LotId(val value: Long)

// article:begin lot
/**
 * ロット：同じ入荷で入った単品の数量のまとまり。
 *
 * INV-01: 数量（利用可能・引当済）は負にならない。入荷日は品質維持期限を超えない。
 * 仮定 A-K4: 1 つのロットの総量（利用可能 + 引当済）は [Quantity.MAX] 以下。1 回の発注の数量が上限（A-K1）以下なので、
 * その入荷でできるロットも上限以下になる。これで、引当で動かす数量が `Quantity` に収まり、足し算が溢れない。
 */
data class Lot(
    val id: LotId,
    val item: ItemId,
    val available: Long,
    val reserved: Long,
    val arrivedOn: Day,
    val expiresOn: Day,
) {
    init {
        // 足さずに比べる（`available + reserved` は、極端な値で桁あふれして、上限をすり抜ける）
        require(available in 0..Quantity.MAX && reserved in 0..(Quantity.MAX - available) && arrivedOn.value <= expiresOn.value) {
            "ロットの数量は負にならず、総量は上限以下で、入荷日は品質維持期限以前でなければなりません"
        }
    }
}
// article:end lot

/** どのロットから何個引き当てたか。 */
data class Pick(val lot: LotId, val quantity: Quantity)
