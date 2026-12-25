package bouquet.benchmark

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

import stainless.collection.{Cons, Nil, List as SList}

import bouquet.inventory.{Allocation, Lot, LotId, Pick}
import bouquet.order.Day
import bouquet.product.ItemId

/** 三言語比較編の W1（FEFO 引当）。ドメインの `Allocation.allocate` を、共通入力で呼ぶだけの薄い殻。 */
object W1:
  final class Input(val day: Day, val need: BigInt, val lots: SList[Lot])
  final class Output(val lots: SList[Lot], val picks: SList[Pick])

  /** 共通入力の置き場（apps/benchmark-data）。sbt は apps/bouquet で動くので、親をたどって探す */
  def dataDir(): File =
    Iterator.iterate(File("").getAbsoluteFile)(_.getParentFile).takeWhile(_ != null)
      .map(File(_, "benchmark-data")).find(_.isDirectory)
      .getOrElse(sys.error("apps/benchmark-data が見つかりません（node ops/scripts/benchmark/generate.js で作る）"))

  /** `w1_<n>.json` を読む。形は固定なので、整数を順に取り出す：n, day, need のあとに、ロットごとに 6 個。 */
  def load(n: Int): Input =
    val text    = String(Files.readAllBytes(File(dataDir(), s"w1_$n.json").toPath), "UTF-8")
    val numbers = "-?\\d+".r.findAllIn(text).map(BigInt(_)).toVector
    val lots = (3 until numbers.size by 6).map { i =>
      Lot(LotId(numbers(i)), ItemId(numbers(i + 1)), numbers(i + 2), numbers(i + 3), Day(numbers(i + 4)), Day(numbers(i + 5)))
    }
    Input(Day(numbers(1)), numbers(2), lots.foldRight(Nil[Lot](): SList[Lot])((l, acc) => Cons(l, acc)))

  /** 参考値：`require`・`ensuring` を外した同じアルゴリズム（[[W1NoEnsuring]]） */
  def runNoEnsuring(input: Input): Output =
    val (lots, picks) = W1NoEnsuring.allocate(input.lots, input.day, input.need)
    Output(lots, picks)

  def run(input: Input): Output =
    val (lots, picks) = Allocation.allocate(input.lots, input.day, input.need)
    Output(lots, picks)

  /** 出力の正規形：`id:available:reserved` をカンマでつなぎ、`|` のあとに `lot:quantity` をつなぐ */
  def canonical(out: Output): String =
    out.lots.toScala.map(l => s"${l.id.value}:${l.available}:${l.reserved}").mkString(",") + "|" +
      out.picks.toScala.map(p => s"${p.lot.value}:${p.quantity.value}").mkString(",")

  def outputHash(out: Output): String =
    MessageDigest.getInstance("SHA-256").digest(canonical(out).getBytes("UTF-8")).map("%02x".format(_)).mkString

  /** expected.json から、n ごとの outputSha256 を取り出す */
  def expectedOutputHashes(): Map[Int, String] =
    val text = String(Files.readAllBytes(File(dataDir(), "expected.json").toPath), "UTF-8")
    "\"(\\d+)\":\\s*\\{[^}]*\"outputSha256\":\\s*\"([0-9a-f]+)\"".r
      .findAllMatchIn(text).map(m => m.group(1).toInt -> m.group(2)).toMap
