# 第 1 章 環境と最初の検査：出荷日は届け日の前日

最初の約束事 INV-02「出荷日は届け日の前日である」を、bmc4j で調べます。1 つの関数、1 行の性質です。小さな題材で、**性質を先に書き、壊して失敗を見て、直して通す**流れを体験します。この章には、Scala 編にない発見があります。**自分で書いた最初の `Day` の設計に、証明の道具が穴を見つけます。**

## この章の地図

```plantuml
@startuml
title 第 1 章で作るもの

rectangle "domain（調べる対象）" {
  [Day\nDeliveryDate\nShipDate] as M
  [Shipping.shipDate\nINV-02] as S
}
rectangle "domain-proofs（bmc4j。全入力）" {
  [ShipDateProofs] as P
}
rectangle "domain-test（Kotest。標本）" {
  [DaySupport\nLocalDate との変換] as D
  [ShipDateSpec\nShipDatePropertySpec] as T
}
M --> S
S <-- P
S <-- D
D <-- T
@enduml
```

| 概念 | コード |
| :-- | :-- |
| 要求 INV-02（出典 BR-02） | `Shipping.shipDate`、`ShipDateProofs` |
| 日付 | `Day`（1970-01-01 からの日数、`Long`）。`value class` |
| 暦との橋渡し | `DaySupport`（証明の外） |

前提：Kotlin の基本構文と Gradle が読めること。bmc4j は前提にしません。

## 準備

先に次を入れておきます（実装の確認に使った版です）。

| 道具 | 版 | 用途 |
| :-- | :-- | :-- |
| JDK | 21 | Kotlin と Gradle |
| Gradle | 8.14.4（ラッパーが取得） | ビルド |
| Kotlin | 2.4.20 | 言語 |
| Kotest | 6.2.5 | 性質テスト |
| bmc4j | 0.7.0（Gradle プラグイン。**0.x なので版を固定**） | 有界モデル検査（JBMC が検査エンジン） |

リポジトリを複製して、テストと証明を実行します。

```bash
git clone https://github.com/k2works/getting-started-formal-methods.git
cd getting-started-formal-methods/apps/bouquet-kotlin
./gradlew :domain-test:test :domain-proofs:test
```

期待する結果は、次のとおりです（件数は記録ファイルの値です）。

```text
[domain-test] Tests: succeeded 100, failed 0
bmc4j: 17 proofs -> 17 verified, 0 refuted, 0 unknown
```

> 2 つの落とし穴があります。(1) 依存の取得で Maven Central が `429` を返すことがあります。そのときは、付録 A のミラー設定を使ってください。(2) ロケールが `C` のままだと、日本語のテスト名が検査エンジンに渡るときに壊れ、証明が `UNKNOWN: ENGINE_CRASH` になります。`build.gradle.kts` が、テストの実行時に `LC_ALL=C.UTF-8` を設定します。ほかの方法で実行するときは、自分で設定してください。

証明を `domain-test` と別のモジュール（`domain-proofs`）に置いているのは、bmc4j がテストソース全体を走査するからです。Kotest のテストが同じ場所にあると、それも「証明」として数えられ、時間が無駄になります。

## 予想する

手を動かす前に、次を紙に書いてください。答えはこの章の最後の「予想の答え合わせ」にあります。

1. 届け日が 2026-12-25 のとき、出荷日は何日ですか
2. 届け日が 2027-01-01 のとき、出荷日は何日ですか
3. 届け日が 2028-03-01 のとき、出荷日は何日ですか
4. 実装の `- 1` をうっかり `+ 1` に書き換えたとします。bmc4j は「検証済み」「反駁」のどちらを返すでしょう。反駁なら、反例は何でしょう
5. 4 のとき、Kotest のテストは赤になるでしょうか。証明とテストは、どちらが先に実行されるでしょう
6. 日付を `Long` の日数で表すと、**もっとも小さい日**の前日は、何になるでしょう。Scala 編の `BigInt` では、この問いは起きません

## 考え方

### 約束事を 1 行で言う

BR-02 は「出荷日 = 届け日の前日」です。これを、**出力と入力の関係**で言います。「出荷日の日数 + 1 = 届け日の日数」。関数の中身（`- 1`）と性質（`+ 1 == 届け日`）は、同じことを別の形で言っているので、片方が間違えば、bmc4j が気づきます。

### なぜ日付を日数にするのか

`java.time.LocalDate` を検査エンジンで扱えるかは、この連載では確かめていません。確かめなくて済むように、`domain` の中では、日付を 1970-01-01 からの日数で表します。暦との対応は証明の外（`domain-test`）に置き、性質テストで確かめます。**証明が保証するのは日数の上の話まで**、という線引きは、Scala 編と同じです。

### `Long` には端がある

Scala 編の日数は `BigInt`（上限なし）でした。Kotlin の `Long` には端があります。`Long.MIN_VALUE` の `- 1` は、桁あふれして**とても大きい正の数**に化けます。型で「作れない値」を決め、その上で性質を調べる、という順にします。

## プログラミング

### 1. 日付のモデル

```kotlin
/** ドメインの日付。1970-01-01 からの日数で表す。`Long` で表せない端（`Long.MIN_VALUE`）は、日として認めない。 */
@JvmInline
value class Day(val value: Long) {
    init {
        require(value >= MIN) { "日数は $MIN 以上でなければなりません" }
    }

    companion object {
        const val MIN: Long = Long.MIN_VALUE + 1
    }
}

/** 届け日：得意先が花束を受け取る日。前日（出荷日）が作れない最小の日は、届け日にできない。 */
@JvmInline
value class DeliveryDate(val day: Day) {
    init {
        require(day.value > Day.MIN) { "出荷日（前日）が作れない日は、届け日にできません" }
    }
}

/** 出荷日：花束を結束して出荷する日 */
@JvmInline
value class ShipDate(val day: Day)
```

`Day` は日数、`DeliveryDate` は届け日、`ShipDate` は出荷日です。型を分けてあるので、届け日と出荷日を取り違えるとコンパイルが通りません。`init` の `require` が、**作れない値**を決めます。

### 2. 性質を先に書く（Red）

TDD と同じく、実装より先に失敗を見ます。INV-02 を証明として書きます。

```kotlin
/** INV-02: どんな届け日でも、出荷日の日数 + 1 = 届け日の日数。`Day` の `require` が、入力の範囲になる。 */
@BmcProof
fun `INV-02 出荷日は届け日の前日`() {
    val delivery = assumeValid { DeliveryDate(Day(anyLong())) }
    val ship = Shipping.shipDate(delivery)
    check(ship.day.value + 1 == delivery.day.value)
}
```

`anyLong()` は「どんな `Long` でも」を表します。`assumeValid { … }` は、`Day` と `DeliveryDate` の `require` を、入力の範囲として取り込みます。`shipDate` は、まだ `TODO()`（実装なし）にしてあります。実行すると、証明は反駁されます。

```text
org.bmc4j.engine.BmcVerificationError: JBMC refuted bouquet.order.ShipDateProofs.INV-02 出荷日は届け日の前日
  ✗ kotlin.NotImplementedError at ShipDateProofs.kt  (ShipDateProofs.kt:0)
    counterexample: delivery = 0L
    replay:
      // delivery: could not express integer value as a literal — inspect the counterexample above
      // then run the body of ShipDateProofs.INV-02 出荷日は届け日の前日 with these value(s)
    replay test written to: build/bmc4j/replays/ShipDateProofs_INV_02_出荷日は届け日の前日Replay.kt
----
```

`counterexample` が、**破れる具体的な入力**です。テストの失敗と同じように、直す手がかりになります。

### 3. 最小の実装で通す（Green）…と、設計の穴

`TODO()` を、`- 1` に置き換えます。

```kotlin
/** 届け日から出荷日を求める。INV-02（出典 BR-02）: 出荷日は届け日の前日である。 */
fun shipDate(delivery: DeliveryDate): ShipDate = ShipDate(Day(delivery.day.value - 1))
```

ところが、**最初に書いた `Day`** は、次の形でした（`value > Long.MIN_VALUE` だけを要求し、`DeliveryDate` には何も要求しない）。

```kotlin
value class Day(val value: Long) { init { require(value > Long.MIN_VALUE) } }
value class DeliveryDate(val day: Day)   // 何も要求しない
```

この設計で実装を通すと、証明は反駁されます。

```text
org.bmc4j.engine.BmcVerificationError: JBMC refuted bouquet.order.ShipDateProofs.DeliveryDate は前日が作れない日を作らせない
  ✗ assertion failed (Bmc.check) at ShipDateProofs.kt:30  (ShipDateProofs.kt:30)
    counterexample: delivery = -9223372036854775807L
    replay:
      // delivery: could not express integer value as a literal — inspect the counterexample above
      // then run the body of ShipDateProofs.DeliveryDate は前日が作れない日を作らせない with these value(s)
    replay test written to: build/bmc4j/replays/ShipDateProofs_DeliveryDate_は前日が作れない日を作らせないReplay.kt
----
org.bmc4j.engine.BmcVerificationError: JBMC refuted bouquet.order.ShipDateProofs.INV-02 出荷日は届け日の前日
  ✗ java.lang.IllegalArgumentException at ShipDateProofs.kt  (ShipDateProofs.kt:0)
    counterexample: delivery = -9223372036854775807L
    replay:
      // delivery: could not express integer value as a literal — inspect the counterexample above
      // then run the body of ShipDateProofs.INV-02 出荷日は届け日の前日 with these value(s)
    replay test written to: build/bmc4j/replays/ShipDateProofs_INV_02_出荷日は届け日の前日Replay.kt
----
```

届け日が `Long.MIN_VALUE + 1` のとき、出荷日は `Long.MIN_VALUE` になり、`Day` の `require` が落ちます。**もっとも小さい日には、前日がありません**（予想 6）。`BigInt` なら起きない、`Long` の端の問題です。

直し方は 2 つあります。(a) 出荷日を `Either` で返す（作れない場合を型で言う）、(b) 前日が作れない日を、**届け日にできない**ことにする。ここでは (b) を選び、上の `day-model` のとおり、`DeliveryDate` に `require(day.value > Day.MIN)` を足しました。業務で、1970 年より何京年も前の日付を届け日にすることはないので、この制約は実害がありません。

> bmc4j は、設計の穴を**自分の設計に対して**見つけました。これは、テストの標本では見つかりにくい種類の穴です（この章の「予想の答え合わせ」の後ろで、標本との違いを見ます）。

### 4. 暦との橋渡しを、証明の外で確かめる

日数モデルは暦と本当に合っているでしょうか。これは、日数だけを扱う証明では言えません（暦を見ていないため）。`domain-test` の中で、`LocalDate` と日数を行き来する小さな関数を作ります。

```kotlin
fun toDay(date: LocalDate): Day = Day(date.toEpochDay())

fun toLocalDate(day: Day): LocalDate = LocalDate.ofEpochDay(day.value)

fun shipDateOf(delivery: LocalDate): LocalDate =
    toLocalDate(Shipping.shipDate(DeliveryDate(toDay(delivery))).day)
```

これを使って、例示テストと性質テストを書きます。まず、手計算できる例です。

```kotlin
test("INV-02: 届け日 2026-12-25 の出荷日は 2026-12-24") {
    shipDateOf(LocalDate.of(2026, 12, 25)) shouldBe LocalDate.of(2026, 12, 24)
}
```

次に、1900-01-01 から 2200-12-31 までの任意の届け日について、日数モデルの出荷日が暦の「前日」と一致することを、Kotest で確かめます。

```kotlin
test("INV-02: 任意の届け日について、出荷日の日数は届け日の日数より 1 小さい") {
    checkAll(deliveryDates) { delivery ->
        val day = toDay(delivery)
        Shipping.shipDate(DeliveryDate(day)).day.value shouldBe day.value - 1
    }
}

test("INV-02: 日数モデルで求めた出荷日は、暦の上で届け日の前日（LocalDate.minusDays(1)）と一致する") {
    checkAll(deliveryDates) { delivery ->
        shipDateOf(delivery) shouldBe delivery.minusDays(1)
    }
}
```

### 予想の答え合わせ

次を実行します。

```bash
./gradlew :domain-test:test :domain-proofs:test
```

テストの出力は、次のとおりです。

```text
ShipDatePropertySpec > INV-02: 任意の届け日について、出荷日の日数は届け日の日数より 1 小さい
ShipDatePropertySpec > INV-02: 日数モデルで求めた出荷日は、暦の上で届け日の前日（LocalDate.minusDays(1)）と一致する
ShipDateSpec > INV-02: 届け日 2026-12-25 の出荷日は 2026-12-24
ShipDateSpec > INV-02: 月と年をまたぐ（2027-01-01 の出荷日は 2026-12-31）
ShipDateSpec > INV-02: うるう年（2028-03-01 の出荷日は 2028-02-29）
[domain-test] Tests: succeeded 5, failed 0
ShipDateProofs > DeliveryDate は前日が作れない日を作らせない()
ShipDateProofs > Day は Long の最小値を作らせない()
ShipDateProofs > INV-02 出荷日は届け日の前日()
```

証明の出力は、次のとおりです（時間は、結果のキャッシュがあると短くなります）。

```text
bmc4j: verifying proofs with JBMC (unwind=auto (cap 16), parallelism=4)
  bmc4j < OK      ShipDateProofs.DeliveryDate は前日が作れない日を作らせない() (0.9s)
  bmc4j < OK      ShipDateProofs.Day は Long の最小値を作らせない() (0.9s)
  bmc4j < OK      ShipDateProofs.INV-02 出荷日は届け日の前日() (0.9s)
bmc4j: 3 proofs -> 3 verified, 0 refuted, 0 unknown (1.6s)
```

| 予想 | 答え |
| :-- | :-- |
| 1 | 2026-12-24（上の 1 つ目のテスト名） |
| 2 | 2026-12-31（月と年をまたぐ） |
| 3 | 2028-02-29（うるう年） |
| 4 | **反駁**される。`+ 1` にして実行した出力は、次の表のとおり。反例は、ツールが選ぶ値で、実行のたびに同じとは限らない |
| 5 | **テストが先に落ちる必要はない**。`domain-test` と `domain-proofs` は別のモジュールで、**別々に実行する**。`+ 1` にして `./gradlew :domain-test:test --tests 'bouquet.order.ShipDate*'` を実行すると、ShipDate の 5 件とも失敗した（成功 0、失敗 5）。`:domain-test:test :domain-proofs:test` を続けて実行すると、`domain-test` が落ちた時点で止まり、証明は実行されない（`--continue` を付けると、両方動く）。証明が refuted のとき、`:domain-proofs:test` は失敗し、ビルドも赤になる。Scala 編と違うのは、証明がコンパイルを止めない点だけである |
| 6 | 前日が作れない。上の設計の穴のとおり |

`+ 1` にしたときの、証明の出力は次のとおりです。

```text
org.bmc4j.engine.BmcVerificationError: JBMC refuted bouquet.order.ShipDateProofs.INV-02 出荷日は届け日の前日
  ✗ java.lang.IllegalArgumentException at ShipDateProofs.kt  (ShipDateProofs.kt:0)
    counterexample: delivery = 9223372036854775807L
  ✗ assertion failed (Bmc.check) at ShipDateProofs.kt:15  (ShipDateProofs.kt:15)
    counterexample: delivery = -9223372036854775804L, ship = -9223372036854775803L
    replay:
      // delivery: could not express integer value as a literal — inspect the counterexample above
      // then run the body of ShipDateProofs.INV-02 出荷日は届け日の前日 with these value(s)
    replay test written to: build/bmc4j/replays/ShipDateProofs_INV_02_出荷日は届け日の前日Replay.kt
----
```

反例が 2 つ出ます。1 つは、`Long` の上の端で `+ 1` が桁あふれして `Day` が作れない場合、もう 1 つは、普通の値で `ship = delivery + 1` になる場合です。

予想 5 は、Scala 編と**違う**ところです。Stainless は `domain/compile` の一部で、証明に失敗するとビルドが止まりました。bmc4j は、テストとして実行されます。「検査が通らないとビルドが先に進めない」ようにするには、`./gradlew build` に `:domain-proofs:test` を入れる、CI で必ず実行する、のどちらかが要ります。この連載は、CI で実行します（付録 A）。

## 規則で言うと

| 項目 | bmc4j が保証すること | 保証しないこと |
| :-- | :-- | :-- |
| 日数の上の関係 | `Day` と `DeliveryDate` の `require` を満たすどんな入力でも、出荷日の日数 + 1 = 届け日の日数（`Long` の全値） | — |
| 暦との一致 | — | 日数と `LocalDate` の対応。性質テストで 1900〜2200 年だけ確かめた |
| 検査エンジンの前提 | JBMC が、バイトコードの意味を正しく扱うこと。**検査エンジンを信頼する** | Stainless のように、小さな核（証明の検査器）に信頼を絞ってはいない |
| 休業日 | — | 休業日の前倒しはしない（仮定 A-1）。要件が変われば性質も変わる |
| 範囲 | ループのない関数なので、展開の上限は効かない | ループを含む関数（第 4 章以降）は、展開の上限までの保証になる |

**このモデルが成り立たない場面**：店の休業日（たとえば日曜日）に出荷できない運用になったら、「前日」ではなく「前日以前の直近の営業日」になり、性質も実装も変わります。検査が通ったことは、**要件が正しいこと**を意味しません。

## 練習問題

1. 実装を `- 2` に変えて `./gradlew :domain-proofs:test` を実行し、出力を確かめてください。反例は何になりますか
2. 性質テストの日付の範囲を、0001-01-01〜9999-12-31 に広げると、テストは通りますか。通る・通らないにかかわらず、保証される範囲はどう変わりますか
3. 設計の穴の直し方 (a)（出荷日を `Either` で返す）で書き直すと、証明の性質はどう変わりますか

<details>
<summary>ヒント</summary>

1. 筆者が測ったところ、反駁されました。反例の値は、ツールが選びます。出力を読んでください（`results/ship_date_minus2.txt` に、筆者の実行結果があります）
2. 筆者が測ったところ、広げても 2 件とも通りました。通っても、保証が広がるのは「調べた入力」だけです。bmc4j の証明は、この範囲と関係なく `Long` の全値です
3. `shipDate` が `Either<…, ShipDate>` を返すので、性質は「`Right` のときは、出荷日の日数 + 1 = 届け日の日数」になり、`Left` になる入力の範囲を、別の性質（前日が作れない日だけが `Left`）として書く必要があります。第 2 章で `Either` を扱います

</details>

## まとめ

- 約束事（INV-02）を性質として書き、bmc4j が**入力の全部**について調べました。壊すと反例が出ます。これが Kotlin 編の Red です
- `Long` の端という、自分の設計の穴を、検査が見つけました。型の `require` で「作れない値」を決め、その上で性質を調べます
- 保証が及ぶのは日数の上まで。暦との一致は性質テストが受け持ち、休業日や範囲外の日付は保証されません。検査エンジンへの信頼は、Stainless より広くなります

次の第 2 章では、日付だけでなく**数量や ID を値オブジェクトにし**、不正な値を作れないようにします。エラーは `Either`（Arrow）で返し、bmc4j が `Either` をどう扱うかを見ます。
