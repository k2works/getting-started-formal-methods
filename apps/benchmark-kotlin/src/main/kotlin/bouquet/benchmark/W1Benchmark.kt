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
