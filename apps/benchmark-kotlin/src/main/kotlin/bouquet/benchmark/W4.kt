package bouquet.benchmark

import arrow.core.Either
import bouquet.inventory.InventoryDecider
import bouquet.inventory.InventoryEvent
import bouquet.inventory.Lot
import bouquet.inventory.LotId
import bouquet.inventory.Pick
import bouquet.inventory.Stock
import bouquet.order.Day
import bouquet.order.OrderId
import bouquet.product.ItemId
import bouquet.product.Quantity
import java.io.File
import java.security.MessageDigest

/**
 * 三言語比較編の W4（在庫のイベント再生）。ロット l 件の在庫に、StockAllocated を m 件、`InventoryDecider.replay` で再生する。
 * ロットは利用可能 100000・引当済 0・入荷日 0・期限 1000。各イベントは、出荷日 100 で 1 ロットから引き当てる。
 */
object W4 {
    class Input(val stock: Stock, val events: List<InventoryEvent>)

    fun load(l: Int, m: Int): Input {
        val text = File(W1.dataDir(), "w4_${l}_$m.json").readText()
        val numbers = Regex("-?\\d+").findAll(text).map { it.value.toLong() }.toList()
        // 先頭の 2 個は l, m。そのあと、1 イベント 2 個（lotId, quantity）
        val lots = (1..l).map { Lot(LotId(it.toLong()), ItemId(1), 100000, 0, Day(0), Day(1000)) }
        val events = (2 until numbers.size step 2).map { i ->
            val quantity = (Quantity.from(numbers[i + 1]) as Either.Right).value
            InventoryEvent.StockAllocated(OrderId((i / 2).toLong()), Day(100), listOf(Pick(LotId(numbers[i]), quantity)))
        }
        return Input(Stock(lots), events)
    }

    fun run(input: Input): Stock = InventoryDecider.replay(input.stock, input.events)

    fun hash(stock: Stock): String =
        MessageDigest.getInstance("SHA-256")
            .digest(stock.lots.joinToString(",") { "${it.id.value}:${it.available}:${it.reserved}" }.toByteArray())
            .joinToString("") { "%02x".format(it) }

    fun expectedHashes(): Map<String, String> {
        val text = File(W1.dataDir(), "expected_w4.json").readText()
        return Regex("\"(\\d+_\\d+)\":\\s*\\{[^}]*\"outputSha256\":\\s*\"([0-9a-f]+)\"")
            .findAll(text).associate { it.groupValues[1] to it.groupValues[2] }
    }
}
