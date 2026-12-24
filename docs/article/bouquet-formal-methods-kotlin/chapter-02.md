# 第 2 章 値オブジェクトと Either：作れない値を作らない

数量は正でなければなりません（INV-03）。この約束事を、**型そのものに持たせます**。不正な値は、そもそも作れないようにします。外部から来る値は `Either` で受け、失敗を値として返します。この章にも、Scala 編にない発見があります。**花束を何個も作るための掛け算が、`Long` を溢れさせます。** bmc4j が、その入力を見つけます。

## この章の地図

```plantuml
@startuml
title 第 2 章：外部入力から値オブジェクトまで

[外部入力\n（Long）] --> [Quantity.from] : 検査
[Quantity.from] --> [Right(Quantity)] : 通る場合
[Quantity.from] --> [Left(エラー)] : 通らない場合
[Right(Quantity)] --> [Composition.scale] : 花束の個数倍
[Composition.scale] --> [Left(ScaledQuantityTooLarge)] : 上限を超える行がある
@enduml
```

| 概念 | コード |
| :-- | :-- |
| 要求 INV-03（数量は正） | `Quantity` の `require` と `from` |
| 失敗を値で返す | Arrow の `Either<ProductError, Quantity>` |
| 商品構成 | `Composition`（この章では `scale` の事後条件を見る） |
| 数量の上限（仮定 A-K1） | `Quantity.MAX`（1,000,000） |

前提：第 1 章を読んでいること（`./gradlew :domain-test:test :domain-proofs:test` が通る環境）。

## 準備

第 1 章と同じです。この章の範囲のテストと証明だけを実行するには、次を使います。

```bash
cd apps/bouquet-kotlin
./gradlew :domain-test:test --tests 'bouquet.product.*'
./gradlew :domain-proofs:test --tests 'bouquet.product.*'
```

## 予想する

答えはこの章の最後の「予想の答え合わせ」にあります。

1. `Quantity.from(0)` は何を返しますか。`Quantity.from(-1)` は。`Quantity.from(1_000_001)` は
2. `fun zeroQuantity(): Quantity = Quantity(0)` と書いた関数を `domain` に足すと、コンパイルは通りますか。通るなら、いつ、何が起きますか。Scala 編では Stainless が止めた場面です
3. 構成が「バラ 3 本、カスミソウ 1 本」の花束を 2 個作るとき、必要な単品の数量はそれぞれいくつですか。総和はいくつですか
4. 「各行の数量 × 花束の個数」を、何の工夫もなく `Long` で計算して `Quantity` に包む `scale` を書いたとします。bmc4j は「検証済み」「反駁」のどちらを返すでしょう。反駁なら、反例は何でしょう

## 考え方

### 二重の守り

数量が正であることを、2 か所で守ります。

1. **型の不変条件**：`Quantity` の `init` に `require` を置きます。`Quantity(...)` を呼んで条件に反すると、`IllegalArgumentException` になります。bmc4j は、`assumeValid { Quantity(anyLong()) }` で「`require` を満たす全ての数量」を入力の範囲にし、`Quantity(...)` を呼ぶ側が条件を満たしているかを、**反例つきで**確かめます
2. **外部入力の入り口**：`from` が、受け取った値を検査して `Either` で返します。失敗しても例外を投げず、`Left` という値になります

型の不変条件は「内部の呼び出しの誤り」を、`from` は「外部からの不正な入力」を受け持ちます。

### Scala 編との違い

Scala 編では、不変条件を破る呼び出しを、Stainless が**コンパイル時に**止めました。Kotlin のコンパイラは `require` の中身を調べないので、`Quantity(0)` はコンパイルが通り、**実行したときに**落ちます。この差を埋めるのが bmc4j の証明です。呼び出しを含む関数を証明の対象にすれば、不変条件に反する入力が、反例として見つかります（本章の `scale`）。ただし、証明に書かなかった呼び出しは、見つかりません。

もう 1 つの違いは、標準のものがそのまま使えることです。Scala 編では `scala.util.Either` と標準の `List` を使えず、証明の外で変換しました（ADR 0002）。Kotlin 編の bmc4j は、Arrow の `Either` と Kotlin の `List` を、そのまま扱えました（Bolt K0 で確かめた範囲です）。

### 数量に上限を置く（仮定 A-K1）

要件定義は、数量の**上限**を決めていません。ところが `Long` には端があり、`Quantity` を 2 つ掛け合わせると溢れる値があります。Scala 編の `BigInt` には、この問題はありませんでした。そこで、この連載では**仮定 A-K1**として、数量の上限を **1,000,000** に置きます。

> A-K1 は、要件ではなく、筆者が置いた**暫定の仮定**です。業務として妥当な上限（たとえば、1 回の受注で 1,000,000 本は注文されない）が別にあるなら、そちらに合わせて変えます。変えるのは `Quantity.MAX` の 1 か所です。

## プログラミング

### 1. 数量の値オブジェクト

```kotlin
/**
 * 数量。INV-03: 数量は正である。生成は from を通す（外部入力は Either で受ける）。
 * 上限 [MAX]（仮定 A-K1）を持つ。`Long` の掛け算が桁あふれしないようにするため（第 2 章）。
 */
@JvmInline
value class Quantity(val value: Long) {
    init {
        require(value in 1..MAX) { "数量は 1 以上 $MAX 以下でなければなりません" }
    }

    companion object {
        const val MAX: Long = 1_000_000L

        fun from(value: Long): Either<ProductError, Quantity> =
            when {
                value <= 0 -> ProductError.NonPositiveQuantity.left()
                value > MAX -> ProductError.QuantityTooLarge.left()
                else -> Quantity(value).right()
            }
    }
}
```

`init` の `require` が型の不変条件です。`from` は外部入力の入り口で、0 以下は `NonPositiveQuantity`、上限超えは `QuantityTooLarge` の `Left` になります。`Either` は Arrow のものです。

### 2. 性質を先に書く（Red）

TDD と同じく、実装より先に失敗を見ます。「`from` が `Right` を返すのは、数量が範囲内のときだけ。返った値は、不変条件を満たす」を、証明として書きます。

```kotlin
/** INV-03: `from` が Right を返すのは、数量が 1 以上 [Quantity.MAX] 以下のときだけ。返った値は、`Quantity` の不変条件を満たす。 */
@BmcProof
fun `INV-03 from accepts exactly the values in range`() {
    val n = anyLong()
    val r = Quantity.from(n)
    check(r.isRight() == (n in 1..Quantity.MAX))
    check(r.fold({ true }, { it.value == n && it.value in 1..Quantity.MAX }))
}
```

`from` の本体を `TODO()` にして実行すると、反駁されます。

```text
org.bmc4j.engine.BmcVerificationError: JBMC refuted bouquet.product.QuantityProofs.INV-03 from accepts exactly the positive values
  ✗ kotlin.NotImplementedError at QuantityProofs.kt  (QuantityProofs.kt:0)
    counterexample: n = 0L
    replay:
      // n: could not express integer value as a literal — inspect the counterexample above
      // then run the body of QuantityProofs.INV-03 from accepts exactly the positive values with these value(s)
    replay test written to: build/bmc4j/replays/QuantityProofs_INV_03_from_accepts_exactly_the_positive_valuesReplay.kt
----
```

> この出力は、証明の名前が「…exactly the positive values」だった、上限を置く前の版のものです。最初の版は数量の上限を持たず、正であることだけを性質にしていました。

### 3. 外部入力は from を通す（Green）

`from` を実装すると、証明は通ります（結果は、この章の最後にまとめて載せます）。次に、Kotest のテストで、境界の値を押さえます。

```kotlin
test("INV-03: 数量は 1 以上なら作れる") {
    Quantity.from(1) shouldBe Quantity(1).right()
    Quantity.from(30) shouldBe Quantity(30).right()
}

test("INV-03: 数量は 0 と負の値を拒否する（境界値 0・-1）") {
    Quantity.from(0) shouldBe ProductError.NonPositiveQuantity.left()
    Quantity.from(-1) shouldBe ProductError.NonPositiveQuantity.left()
}

test("A-K1: 数量は上限（1,000,000）を超えると拒否する（境界値 1,000,000・1,000,001）") {
    Quantity.from(1_000_000) shouldBe Quantity(1_000_000).right()
    Quantity.from(1_000_001) shouldBe ProductError.QuantityTooLarge.left()
}
```

0 と -1（正でない側の境界）、1 と 1,000,000（範囲の端）、1,000,001（上の境界の外）を確かめます。

### 4. 事後条件で性質を言う：商品構成の数量

商品構成 `Composition` は、単品と数量の行の並びです。花束を `n` 個作るために必要な単品の数量は、各行の数量の `n` 倍です。これを `scale` で計算します。**最初に書いた版**は、次のとおりでした。

```kotlin
fun scale(lines: List<CompositionLine>, bouquets: Quantity): List<CompositionLine> =
    lines.map { CompositionLine(it.item, Quantity(it.quantity.value * bouquets.value)) }
```

性質は「行数・単品の並び・各行の数量（× 個数）が期待どおりになる」です。この性質を証明にして実行すると、反駁されます。

```text
org.bmc4j.engine.BmcVerificationError: JBMC refuted bouquet.product.CompositionProofs.INV-03 scale keeps the size the items and the total
  ✗ java.lang.IllegalArgumentException at CompositionProofs.kt  (CompositionProofs.kt:0)
    counterexample: CompositionProofs_2en = 1L, bouquets = 4611686018427387904L
    replay:
      // CompositionProofs_2en: could not express integer value as a literal — inspect the counterexample above
      // bouquets: could not express integer value as a literal — inspect the counterexample above
      // then run the body of CompositionProofs.INV-03 scale keeps the size the items and the total with these value(s)
    replay test written to: build/bmc4j/replays/CompositionProofs_INV_03_scale_keeps_the_size_the_items_and_the_totalReplay.kt
----
```

個数が 4611686018427387904（2 の 62 乗）のとき、数量が 2 以上の行では、積が `Long` の上限（2 の 63 乗 − 1）を超えます。溢れた値は負の数に化けて、`Quantity` の `require` が落ちます。テストの標本（個数が 1〜100）では、**絶対に当たらない値**です。bmc4j は、`Long` の全値を調べるので、見つけます。

直し方は 2 つあります。(a) `Quantity.MAX` を置き、`scale` は、上限を超える行があれば `Left` を返す、(b) 溢れない型（`BigInteger`）を使う。ここでは (a) を選びました。上限があれば、積は `1,000,000 × 1,000,000` までで、`Long` に収まります。

```kotlin
/**
 * 各行の数量を花束の個数倍にする。倍にした数量が [Quantity.MAX] を超える行があれば、その単品を添えて Left を返す。
 * 数量は [Quantity.MAX] 以下なので、積は `Long` に収まる（桁あふれしない）。
 */
fun scale(lines: List<CompositionLine>, bouquets: Quantity): Either<ProductError, List<CompositionLine>> {
    val scaled = ArrayList<CompositionLine>(lines.size)
    for (line in lines) {
        val product = line.quantity.value * bouquets.value
        if (product > Quantity.MAX) return ProductError.ScaledQuantityTooLarge(line.item).left()
        scaled.add(CompositionLine(line.item, Quantity(product)))
    }
    return scaled.right()
}
```

事後条件は、「結果が `Right` なら、行数・単品の並び・各行の数量が期待どおり。`Left` なら、本当に上限を超える行がある」になりました。

```kotlin
/**
 * INV-03: 数量を個数倍にして Right なら、行数・単品の並び・各行の数量（× 個数）は、期待どおりになる。
 * Left なら、本当に上限を超える行がある。範囲は、行数 1〜2、花束の個数 64 個以下（数量は全値）。
 * 個数の範囲を広げると、64 ビットの掛け算が重くなり、150 秒でも終わらなかった（256 個以下で UNKNOWN）。
 * 個数の全範囲と 3 行以上は、性質テスト（Kotest）で確かめる。
 */
@BmcProof(unwind = 3, timeoutSeconds = 150)
fun `INV-03 scale keeps the size the items and the total`() {
    val lines = symbolicLines()
    val bouquets = assumeValid { Quantity(anyLong()) }
    assume(bouquets.value <= 64)
    val result = Composition.scale(lines, bouquets)
    result.fold(
        { error ->
            check(error is ProductError.ScaledQuantityTooLarge)
            var exceeded = false
            for (line in lines) if (line.quantity.value * bouquets.value > Quantity.MAX) exceeded = true
            check(exceeded)
        },
        { scaled ->
            check(scaled.size == lines.size)
            for (i in lines.indices) check(scaled[i].item == lines[i].item)
            for (i in lines.indices) check(scaled[i].quantity.value == lines[i].quantity.value * bouquets.value)
        },
    )
}
```

> 範囲に注意してください。この証明は、**行数 1〜2、花束の個数 64 個以下**（数量は全値）の範囲です。個数の範囲を広げると、64 ビットの掛け算の検査が重くなり、150 秒の制限で終わりませんでした（256 個以下で `UNKNOWN`）。数量の総和（× 個数）の性質も、証明にすると 8 分以上かかっても終わらなかったので、証明から外しました。範囲の外は、性質テスト（次の節）が受け持ちます。**証明が及ぶ範囲を、約束事の一部として書き残します**。

### 5. 壊して確かめる

上限の確認（`product > Quantity.MAX` の行）を消すと、証明は再び反駁されます。

```text
org.bmc4j.engine.BmcVerificationError: JBMC refuted bouquet.product.CompositionProofs.INV-03 scale keeps the size the items and the total
  ✗ java.lang.IllegalArgumentException at CompositionProofs.kt  (CompositionProofs.kt:0)
    counterexample: CompositionProofs_2en = 2L, bouquets = 37L
    replay:
      // CompositionProofs_2en: could not express integer value as a literal — inspect the counterexample above
      // bouquets: could not express integer value as a literal — inspect the counterexample above
      // then run the body of CompositionProofs.INV-03 scale keeps the size the items and the total with these value(s)
    replay test written to: build/bmc4j/replays/CompositionProofs_INV_03_scale_keeps_the_size_the_items_and_the_totalReplay.kt
----
```

今度の反例は、個数が 37 のような**小さい値**です。上限を超える数量が `Quantity` に包まれ、`require` が落ちます。この証明は、上限の確認がなければ成り立たない、つまり**確認の存在を保証している**ことが分かります。

### 6. テストで押さえる

証明の範囲の外を、Kotest の性質テストで確かめます。構成を `from` で作り、その `scale` の総和が「構成の総和 × 個数」になることを、行数 1〜8、個数 1〜100 で確かめます。上限を超える例は、例示テストで押さえます。

```kotlin
test("INV-03: 花束 2 個に必要な単品数量は、構成の数量の 2 倍になる") {
    val c = Composition(product, listOf(line(rose, 3), line(babies, 1)))
    Composition.requiredItems(c, Quantity(2)) shouldBe listOf(line(rose, 6), line(babies, 2)).right()
}

test("INV-03: 花束 1 個に必要な単品数量は、構成と同じになる") {
    val lines = listOf(line(rose, 3), line(babies, 1))
    Composition.requiredItems(Composition(product, lines), Quantity(1)) shouldBe lines.right()
}

test("A-K1: 倍にした数量が上限を超える行があれば、その単品を添えて拒否する") {
    val c = Composition(product, listOf(line(rose, 3), line(babies, 600_000)))
    Composition.requiredItems(c, Quantity(2)) shouldBe ProductError.ScaledQuantityTooLarge(babies).left()
}

test("A-K1: 倍にした数量が、ちょうど上限なら作れる") {
    val c = Composition(product, listOf(line(rose, 500_000)))
    Composition.requiredItems(c, Quantity(2)) shouldBe listOf(line(rose, 1_000_000)).right()
}
```

### 予想の答え合わせ

```bash
./gradlew :domain-test:test :domain-proofs:test
```

```text
[domain-test] Tests: succeeded 23, failed 0
bmc4j: verifying proofs with JBMC (unwind=auto (cap 16), parallelism=4)
[domain-proofs] Tests: succeeded 5, failed 0
bmc4j: 5 proofs -> 5 verified, 0 refuted, 0 unknown (1.8s)
BUILD SUCCESSFUL in 34s
```

| 予想 | 答え |
| :-- | :-- |
| 1 | `Left(NonPositiveQuantity)`、`Left(NonPositiveQuantity)`、`Left(QuantityTooLarge)`（上の `ValueObjectSpec` の境界値テスト） |
| 2 | **コンパイルは通る**。実行したとき、`IllegalArgumentException` で落ちる。Kotlin のコンパイラは `require` を調べない。証明の中で呼べば、bmc4j が反例を示す（Scala 編との違い） |
| 3 | バラ 6 本、カスミソウ 2 本、総和 8（`CompositionSpec` の 1 つ目の `scale` のテスト） |
| 4 | **反駁**される。個数 4611686018427387904 で、積が `Long` を超える（上の `scale_overflow` の出力） |

## 規則で言うと

| 項目 | 保証すること | 保証しないこと |
| :-- | :-- | :-- |
| 数量 | 範囲内（1〜1,000,000）の値だけが `Quantity` になる。`from` は、範囲内のときだけ `Right`（`Long` の全値で証明） | 外部の値の意味（本当に注文したい数量か）。**上限そのものが仮定 A-K1** |
| `scale` | 行数 1〜2・個数 64 個以下の範囲で、`Right` なら行数・単品の並び・各行の数量が期待どおり。`Left` なら、本当に上限を超える行がある | 3 行以上、個数 65 個以上は、性質テスト（行数 1〜8、個数 1〜100）で確かめただけ。総和の性質は、証明していない |
| 呼び出しの誤り | 証明の中の呼び出しの `require` 違反は、反例になる | 証明に書かなかった呼び出し。Scala 編のように、全呼び出しを静的に止めることはできない |
| 検査エンジン | — | JBMC を信頼する。bmc4j は 0.x なので、版を固定している |

**このモデルが成り立たない場面**：商品名や住所のような**文字列**を持つ場合です。Scala 編では、Stainless が `String.length` を扱えないため、文字列を持たない選択（ADR 0002）をしました。Kotlin 編は、この制約を**まだ確かめていません**。`require(name.isNotBlank())` のような条件を `assumeValid` で扱えるかは、Bolt K0 の範囲に入っていません。

## 練習問題

1. `LeadTimeDays`（リードタイム）は 0 を許し、負の値だけを拒否します。`from` の条件が `Quantity` と違う理由を、要件（当日入荷）から説明してください
2. `Composition` は、空の構成と、同じ単品が 2 回出る構成を拒否します。`Quantity` の `from` と同じ「二重の守り」になっていますか。型の不変条件にあたる箇所を探してください
3. `Quantity.MAX` を 1,000,000 から 3,000,000,000 に変えると、`scale` の証明はどうなるでしょう。実行して確かめてください（**終わらないことがあります**。制限時間を 5 分ほどに決めて、止めてください）

<details>
<summary>ヒント</summary>

1. `LeadTimeDays` の `init` の `require` と `from` の条件を読み比べてください
2. `Composition` の `init` を見てください
3. 3,000,000,000 の 2 乗は、`Long` の上限（約 9.2 × 10 の 18 乗）に近づきます。上限の置き方が、桁あふれを防ぐ前提になっていることを確かめるための問題です。筆者は、この変更を試していません

</details>

## まとめ

- 約束事を型の不変条件（`require`）に持たせ、外部入力は `from` で `Either` に受けました
- `Long` の掛け算の桁あふれを、bmc4j が反例で見つけました。直し方として、数量の上限（仮定 A-K1）を置きました。上限は筆者の仮定で、変更できます
- 証明が及ぶ範囲（行数・個数）は限られます。範囲の外は性質テストの標本で、その区別を書き残しました
- Kotlin のコンパイラは `require` を調べません。Scala 編で Stainless が静的に止めた誤りは、Kotlin 編では、証明に書いた呼び出しの中でだけ、見つかります

次の第 3 章では、受注の**状態遷移**を Decider で書き、「出荷は多くて 1 回」を、コマンドの列について調べます。
