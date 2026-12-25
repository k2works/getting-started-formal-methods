package bouquet.benchmark

import java.util.concurrent.atomic.AtomicInteger

/** W5：並行の引当。全スレッドの試行の合計と在庫は、三言語で同じ（在庫は試行の半分）。
  * ベンチ側のコードで、公開コードの Scala 版には並行実装がない（記事の第 4 章）。
  */
object W5:
  val Attempts = 400_000
  val Stock    = 200_000

  private def runThreads(threads: Int)(body: => Unit): Unit =
    val ts = List.fill(threads)(Thread(() => for _ <- 1 to Attempts / threads do body))
    ts.foreach(_.start())
    ts.foreach(_.join())

  /** 1 つのロックで守る。引当の合計を返す（Stock になるはず）。 */
  // article:begin w5-locked
  def runLocked(threads: Int): Int =
    val lock    = Object()
    var avail   = Stock
    var granted = 0
    runThreads(threads):
      lock.synchronized:
        if avail >= 1 then
          avail -= 1
          granted += 1
    lock.synchronized(granted)
  // article:end w5-locked

  /** 排他なし（読む → 判断 → 書くが別々）。Stock を超えた分が二重引当。 */
  def runUnlocked(threads: Int): Int =
    val avail   = AtomicInteger(Stock)
    val granted = AtomicInteger(0)
    runThreads(threads):
      if avail.get() >= 1 then
        avail.decrementAndGet()
        granted.incrementAndGet()
    granted.get()
