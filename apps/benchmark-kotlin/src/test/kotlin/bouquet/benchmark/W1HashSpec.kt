package bouquet.benchmark

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

/**
 * W1：Kotlin の `allocate` の出力が、共通入力の期待ハッシュ（apps/benchmark-data/expected.json）と一致する。
 * 三言語が同じ文字列から同じハッシュを作れることが、計測の前提条件。
 */
class W1HashSpec : StringSpec({
    "W1 の出力ハッシュは、期待ハッシュと一致する" {
        val expected = W1.expectedOutputHashes()
        for (n in listOf(10, 1000, 10000, 100000)) {
            W1.outputHash(W1.run(W1.load(n))) shouldBe expected.getValue(n)
            // 記録（gulp article:record --series=compare）が読む行。三言語で同じ形式
            println("[W1 hash match] kotlin n=$n")
        }
    }

    "W2 の出力ハッシュは、期待ハッシュと一致する" {
        val expected = W2.expectedHashes()
        for (n in listOf(1000, 30000, 300000)) {
            W2.hash(W2.run(W2.load(n))) shouldBe expected.getValue(n)
            println("[W2 hash match] kotlin n=$n")
        }
    }

    "W4 の出力ハッシュは、期待ハッシュと一致する" {
        val expected = W4.expectedHashes()
        for ((l, m) in listOf(100 to 10000, 1000 to 10000)) {
            W4.hash(W4.run(W4.load(l, m))) shouldBe expected.getValue("${l}_$m")
            println("[W4 hash match] kotlin n=${l}_$m")
        }
    }

    "W5 ロック付きの引当の合計は、在庫ちょうどになる" {
        for (t in listOf(1, 4, 16)) {
            W5.runLocked(t) shouldBe W5.STOCK
            println("[W5 hash match] kotlin n=$t")
            println("[W5 unlocked over-grant] kotlin threads=$t over=${W5.runUnlocked(t) - W5.STOCK}")
        }
    }
})
