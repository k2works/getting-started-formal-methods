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
})
