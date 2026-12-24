package bouquet.benchmark

import java.util.concurrent.atomic.AtomicInteger

/**
 * W5：並行の引当。全スレッドの試行の合計と在庫は、三言語で同じ（在庫は試行の半分）。
 * ロット 1 つの「残りを見て、減らし、引当を数える」を、排他あり・なしで比べる。
 */
object W5 {
    const val ATTEMPTS = 400_000
    const val STOCK = 200_000

    private fun runThreads(threads: Int, body: () -> Unit) {
        val ts = List(threads) { Thread { repeat(ATTEMPTS / threads) { body() } } }
        ts.forEach { it.start() }
        ts.forEach { it.join() }
    }

    /** 1 つのロックで守る。引当の合計を返す（STOCK になるはず）。 */
    // article:begin w5-locked
    fun runLocked(threads: Int): Int {
        val lock = Any()
        var avail = STOCK
        var granted = 0
        runThreads(threads) {
            synchronized(lock) {
                if (avail >= 1) {
                    avail -= 1
                    granted += 1
                }
            }
        }
        return synchronized(lock) { granted }
    }
    // article:end w5-locked

    /** 排他なし（読む → 判断 → 書くが別々）。STOCK を超えた分が二重引当。 */
    fun runUnlocked(threads: Int): Int {
        val avail = AtomicInteger(STOCK)
        val granted = AtomicInteger(0)
        runThreads(threads) {
            if (avail.get() >= 1) {
                avail.decrementAndGet()
                granted.incrementAndGet()
            }
        }
        return granted.get()
    }
}
