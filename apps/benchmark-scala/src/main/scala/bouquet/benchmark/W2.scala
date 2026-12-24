package bouquet.benchmark

import java.nio.file.Files
import java.security.MessageDigest

import stainless.lang.{Left, Right}

import bouquet.order.*
import bouquet.product.{ProductId, Quantity}

/** 三言語比較編の W2（受注の状態遷移）。ドメインの `OrderDecider.decide`・`evolve` を共通入力で呼ぶ。
  * 全注文の Place、全注文の Change、全注文の Ship の順にコマンドを与え、イベントを適用する。
  */
object W2:
  final class Row(
      val id: BigInt, val customer: BigInt, val product: BigInt, val quantity: BigInt,
      val destination: BigInt, val delivery: BigInt, val newDate: BigInt, val stockEnough: Boolean
  )

  /** 1 注文の最終状態：印（I・P・S）と出荷日 */
  final class Result(val id: BigInt, val tag: Char, val shipDate: BigInt)

  def load(n: Int): Vector[Row] =
    val text    = String(Files.readAllBytes(W1.dataDir().toPath.resolve(s"w2_$n.json")), "UTF-8")
    val numbers = "-?\\d+".r.findAllIn(text).map(BigInt(_)).toVector
    // 先頭の 1 個は n。そのあと、1 行 8 個
    (1 until numbers.size by 8).map { i =>
      Row(numbers(i), numbers(i + 1), numbers(i + 2), numbers(i + 3), numbers(i + 4), numbers(i + 5), numbers(i + 6), numbers(i + 7) == 1)
    }.toVector

  def run(rows: Vector[Row]): Vector[Result] =
    val states = Array.fill[OrderState](rows.size)(OrderState.Initial)
    def apply(i: Int, command: OrderCommand): Unit =
      OrderDecider.decide(states(i), command) match
        case Right(events) => events.toScala.foreach(e => states(i) = OrderDecider.evolve(states(i), e))
        case Left(_)       => ()
    for (r, i) <- rows.zipWithIndex do
      apply(i, OrderCommand.PlaceOrder(OrderId(r.id), CustomerId(r.customer), ProductId(r.product), Quantity(r.quantity), DestinationId(r.destination), DeliveryDate(Day(r.delivery))))
    for (r, i) <- rows.zipWithIndex do
      apply(i, OrderCommand.ChangeDeliveryDate(OrderId(r.id), DeliveryDate(Day(r.newDate)), r.stockEnough))
    for (r, i) <- rows.zipWithIndex do apply(i, OrderCommand.Ship(OrderId(r.id)))
    rows.zipWithIndex.map { (r, i) =>
      states(i) match
        case OrderState.Initial    => Result(r.id, 'I', 0)
        case OrderState.Placed(o)  => Result(r.id, 'P', o.shipDate.day.value)
        case OrderState.Shipped(o) => Result(r.id, 'S', o.shipDate.day.value)
    }

  def hash(out: Vector[Result]): String =
    MessageDigest.getInstance("SHA-256")
      .digest(out.map(r => s"${r.id}:${r.tag}:${r.shipDate}").mkString(",").getBytes("UTF-8"))
      .map("%02x".format(_)).mkString

  def expectedHashes(): Map[Int, String] =
    val text = String(Files.readAllBytes(W1.dataDir().toPath.resolve("expected_w2.json")), "UTF-8")
    "\"(\\d+)\":\\s*\\{[^}]*\"outputSha256\":\\s*\"([0-9a-f]+)\"".r
      .findAllMatchIn(text).map(m => m.group(1).toInt -> m.group(2)).toMap
