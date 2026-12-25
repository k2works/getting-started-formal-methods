package bouquet.benchmark

import java.nio.file.Files
import java.security.MessageDigest

import stainless.collection.{Cons, Nil, List as SList}

import bouquet.inventory.*
import bouquet.order.{Day, OrderId}
import bouquet.product.{ItemId, Quantity}

/** 三言語比較編の W4（在庫のイベント再生）。ロット l 件の在庫に、StockAllocated を m 件、`InventoryDecider.replay` で再生する。 */
object W4:
  final class Input(val stock: Stock, val events: SList[InventoryEvent])

  private def toList[A](xs: Seq[A]): SList[A] = xs.foldRight(Nil[A](): SList[A])((a, acc) => Cons(a, acc))

  def load(l: Int, m: Int): Input =
    val text    = String(Files.readAllBytes(W1.dataDir().toPath.resolve(s"w4_${l}_$m.json")), "UTF-8")
    val numbers = "-?\\d+".r.findAllIn(text).map(BigInt(_)).toVector
    // 先頭の 2 個は l, m。そのあと、1 イベント 2 個（lotId, quantity）
    val lots = (1 to l).map(i => Lot(LotId(BigInt(i)), ItemId(1), 100000, 0, Day(0), Day(1000)))
    val events = (2 until numbers.size by 2).map { i =>
      InventoryEvent.StockAllocated(OrderId(i / 2), Day(100), SList(Pick(LotId(numbers(i)), Quantity(numbers(i + 1)))))
    }
    Input(Stock(toList(lots)), toList(events))

  def run(input: Input): Stock = InventoryDecider.replay(input.stock, input.events)

  def hash(stock: Stock): String =
    MessageDigest.getInstance("SHA-256")
      .digest(stock.lots.toScala.map(l => s"${l.id.value}:${l.available}:${l.reserved}").mkString(",").getBytes("UTF-8"))
      .map("%02x".format(_)).mkString

  def expectedHashes(): Map[String, String] =
    val text = String(Files.readAllBytes(W1.dataDir().toPath.resolve("expected_w4.json")), "UTF-8")
    "\"(\\d+_\\d+)\":\\s*\\{[^}]*\"outputSha256\":\\s*\"([0-9a-f]+)\"".r
      .findAllMatchIn(text).map(m => m.group(1) -> m.group(2)).toMap
