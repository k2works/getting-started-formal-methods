package bouquet.benchmark

import org.openjdk.jmh.annotations.*

@State(Scope.Benchmark)
class W1Benchmark:
  // 100000 は、再帰が深すぎて実用外（W1HashSpec の注を参照）なので、Scala は 10000 まで
  @Param(Array("10", "1000", "10000"))
  var n: Int = 0

  private var input: W1.Input = null

  @Setup
  def setUp(): Unit = input = W1.load(n)

  /** ドメインの `Allocation.allocate` を 1 回呼ぶ（結果は JMH が捨てないよう返す） */
  @Benchmark
  def allocate(): W1.Output = W1.run(input)
