package bouquet.benchmark

import org.scalatest.funsuite.AnyFunSuite

/** W1：Scala の `Allocation.allocate` の出力が、共通入力の期待ハッシュ（apps/benchmark-data/expected.json）と一致する。
  * 三言語が同じ文字列から同じハッシュを作れることが、計測の前提条件。
  *
  * Scala 版の `allocate`・`usableAvailable` は、Stainless で証明するために `List` の再帰で書かれている（末尾再帰ではない）。
  * そのため、ロットが多いと標準のスタックでは StackOverflowError になる。標準のスタックで足りる最大の規模は
  * 「標準のスタックでの限界」のテストが記録する。ハッシュの一致は、大きなスタック（1 GB）のスレッドで確かめる。
  * n = 100000 は、1 GB のスタックでも 10 分以上かかり（再帰が深いと GC がスタックを何度もたどる）、打ち切ったので、Scala は 10000 までにする。
  */
class W1HashSpec extends AnyFunSuite:
  /** sbt の出力が詰まっても結果が残るよう、ファイルにも書く */
  private def log(line: String): Unit =
    println(line)
    java.nio.file.Files.writeString(
      java.nio.file.Path.of("/tmp/w1_probe.txt"), line + "\n",
      java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND)

  private def withStack[A](bytes: Long)(f: => A): A =
    var result: Either[Throwable, A] = Left(IllegalStateException("not run"))
    val t = Thread(null, () => result = scala.util.Try(f).toEither, "w1", bytes)
    t.start(); t.join()
    result.fold(throw _, identity)

  test("W1 の出力ハッシュは、期待ハッシュと一致する（スタック 1 GB）") {
    val expected = W1.expectedOutputHashes()
    for n <- Seq(10, 1000, 10000) do
      val t0   = System.nanoTime()
      val hash = withStack(1L << 30)(W1.outputHash(W1.run(W1.load(n))))
      log(s"[W1 hash] n=$n ${(System.nanoTime() - t0) / 1000000} ms")
      assert(hash == expected(n), s"n = $n")
      // 記録（gulp article:record --series=compare）が読む行。三言語で同じ形式
      println(s"[W1 hash match] scala n=$n")
  }

  test("参考値：require・ensuring を外した実装も、期待ハッシュと一致する（スタック 1 GB）") {
    val expected = W1.expectedOutputHashes()
    for n <- Seq(10, 1000, 10000, 100000) do
      val t0   = System.nanoTime()
      val hash = withStack(1L << 30)(W1.outputHash(W1.runNoEnsuring(W1.load(n))))
      log(s"[W1 hash noensuring] n=$n ${(System.nanoTime() - t0) / 1000000} ms")
      assert(hash == expected(n), s"n = $n")
      println(s"[W1 hash match] scala-noensuring n=$n")
  }

  test("標準のスタックでの限界（記録用。結果は標準出力に出す）") {
    for n <- Seq(10, 1000, 10000) do
      val input = W1.load(n)
      val ok    = try { W1.run(input); true } catch case _: StackOverflowError => false
      log(s"[W1 default-stack] n=$n ${if ok then "ok" else "StackOverflowError"}")
  }

class W2HashSpec extends AnyFunSuite:
  test("W2 の出力ハッシュは、期待ハッシュと一致する") {
    val expected = W2.expectedHashes()
    for n <- Seq(1000, 30000, 300000) do
      assert(W2.hash(W2.run(W2.load(n))) == expected(n), s"n = $n")
      println(s"[W2 hash match] scala n=$n")
  }

class W4HashSpec extends AnyFunSuite:
  test("W4 の出力ハッシュは、期待ハッシュと一致する（スタック 1 GB。replay はイベント列の再帰）") {
    val expected = W4.expectedHashes()
    // 1000 ロット × 10000 イベントは 7 分以上かかり打ち切ったので、Scala は 100 ロットだけ（W4_SIZES、記事の第 5 章）
    for (l, m) <- Seq((100, 10000)) do
      var result = ""
      val t      = Thread(null, () => result = W4.hash(W4.run(W4.load(l, m))), "w4", 1L << 30)
      t.start(); t.join()
      assert(result == expected(s"${l}_$m"), s"l = $l, m = $m")
      println(s"[W4 hash match] scala n=${l}_$m")
  }

class W5Spec extends AnyFunSuite:
  test("W5 ロック付きの引当の合計は、在庫ちょうどになる") {
    for t <- Seq(1, 4, 16) do
      assert(W5.runLocked(t) == W5.Stock, s"threads = $t")
      println(s"[W5 hash match] scala n=$t")
      println(s"[W5 unlocked over-grant] scala threads=$t over=${W5.runUnlocked(t) - W5.Stock}")
  }
