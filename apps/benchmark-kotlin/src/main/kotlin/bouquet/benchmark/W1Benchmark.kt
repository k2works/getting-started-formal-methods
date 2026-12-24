package bouquet.benchmark

import org.openjdk.jmh.annotations.Benchmark
import org.openjdk.jmh.annotations.Param
import org.openjdk.jmh.annotations.Scope
import org.openjdk.jmh.annotations.Setup
import org.openjdk.jmh.annotations.State

@State(Scope.Benchmark)
class W1Benchmark {
    @Param("10", "1000", "10000", "100000")
    var n: Int = 0

    private lateinit var input: W1.Input

    @Setup
    fun setUp() {
        input = W1.load(n)
    }

    /** ドメインの `Allocation.allocate` を 1 回呼ぶ（結果は JMH が捨てないよう返す） */
    @Benchmark
    fun allocate(): W1.Output = W1.run(input)
}

@State(Scope.Benchmark)
class W2Benchmark {
    /** 注文の件数（コマンドは 3 倍） */
    @Param("1000", "30000", "300000")
    var n: Int = 0

    private lateinit var rows: List<W2.Row>

    @Setup
    fun setUp() {
        rows = W2.load(n)
    }

    /** ドメインの `OrderDecider.decide`・`evolve` を、3n 個のコマンドぶん呼ぶ */
    @Benchmark
    fun orders(): List<W2.Result> = W2.run(rows)
}

@State(Scope.Benchmark)
class W4Benchmark {
    /** ロットの件数_イベントの件数 */
    @Param("100_10000", "1000_10000")
    var size: String = ""

    private lateinit var input: W4.Input

    @Setup
    fun setUp() {
        val (l, m) = size.split("_").map { it.toInt() }
        input = W4.load(l, m)
    }

    /** ドメインの `InventoryDecider.replay` で、StockAllocated を再生する */
    @Benchmark
    fun replay(): bouquet.inventory.Stock = W4.run(input)
}

@State(Scope.Benchmark)
class W5Benchmark {
    @Param("1", "4", "16")
    var threads: Int = 0

    @Benchmark
    fun locked(): Int = W5.runLocked(threads)
}
