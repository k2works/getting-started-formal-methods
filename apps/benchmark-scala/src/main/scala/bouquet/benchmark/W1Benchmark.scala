package bouquet.benchmark

import org.openjdk.jmh.annotations.*

@State(Scope.Benchmark)
class W1Benchmark:
  // 公開済みのコード（allocate）は、10000 より大きいと実用外（W1HashSpec の注を参照）。100000 は、allocateNoEnsuring だけ測る
  @Param(Array("10", "1000", "10000", "100000"))
  var n: Int = 0

  private var input: W1.Input = null

  @Setup
  def setUp(): Unit = input = W1.load(n)

  /** ドメインの `Allocation.allocate` を 1 回呼ぶ（結果は JMH が捨てないよう返す） */
  @Benchmark
  def allocate(): W1.Output = W1.run(input)

  /** 参考値：`require`・`ensuring` を外した同じアルゴリズム。`ensuring` が原因かを確かめる */
  @Benchmark
  def allocateNoEnsuring(): W1.Output = W1.runNoEnsuring(input)

@State(Scope.Benchmark)
class W2Benchmark:
  /** 注文の件数（コマンドは 3 倍） */
  @Param(Array("1000", "30000", "300000"))
  var n: Int = 0

  private var rows: Vector[W2.Row] = Vector.empty

  @Setup
  def setUp(): Unit = rows = W2.load(n)

  /** ドメインの `OrderDecider.decide`・`evolve` を、3n 個のコマンドぶん呼ぶ */
  @Benchmark
  def orders(): Vector[W2.Result] = W2.run(rows)

@State(Scope.Benchmark)
class W4Benchmark:
  /** ロットの件数_イベントの件数 */
  @Param(Array("100_10000", "1000_10000"))
  var size: String = ""

  private var input: W4.Input = null

  @Setup
  def setUp(): Unit =
    val Array(l, m) = size.split("_").map(_.toInt)
    input = W4.load(l, m)

  /** ドメインの `InventoryDecider.replay` で、StockAllocated を再生する */
  @Benchmark
  def replay(): bouquet.inventory.Stock = W4.run(input)

@State(Scope.Benchmark)
class W5Benchmark:
  @Param(Array("1", "4", "16"))
  var threads: Int = 0

  @Benchmark
  def locked(): Int = W5.runLocked(threads)
