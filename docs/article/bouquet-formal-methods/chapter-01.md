# 第 1 章 環境と最初の証明：出荷日は届け日の前日

最初の約束事 INV-02「出荷日は届け日の前日である」を、Stainless で証明します。1 つの関数、1 行の事後条件です。小さな題材で、**仕様を先に書き、壊して失敗を見て、直して通す**流れを体験します。

## この章の地図

```plantuml
@startuml
title 第 1 章で作るもの

rectangle "domain（Stainless が証明する）" {
  [Day\nDeliveryDate\nShipDate] as M
  [Shipping.shipDate\n事後条件 = INV-02] as S
}
rectangle "domain-test（証明の外）" {
  [DaySupport\nLocalDate との変換] as D
  [ShipDateSpec\nShipDatePropertySpec] as T
}
M --> S
S <-- D
D <-- T
@enduml
```

| 概念 | コード |
| :-- | :-- |
| 要求 INV-02（出典 BR-02） | `Shipping.shipDate` の `ensuring` |
| 日付 | `Day`（1970-01-01 からの日数、`BigInt`） |
| 暦との橋渡し | `DaySupport`（証明の外） |

前提：Scala の基本構文と sbt が読めること。Stainless は前提にしません。

## 準備

先に次を入れておきます（実装の確認に使った版です）。

| 道具 | 版 | 用途 |
| :-- | :-- | :-- |
| JDK | 21 | sbt と Stainless |
| sbt | 1.13.2 | ビルド（版は `apps/bouquet/project/build.properties` が決める） |
| z3 | 4.8.12 | Stainless のソルバ（`apt install z3` など） |
| Node.js | 26 以上（全体レビューでは 22 でも `gulp` が動きました） | Stainless の配布物の取得（`gulp`） |
| `curl`・`unzip` | — | `gulp stainless:setup` が配布物を取得・展開する |

リポジトリを複製し、Stainless の配布物を取得して、検証とテストを実行します。版の組み合わせには落とし穴があるので、詰まったら付録 A を見てください。

```bash
git clone https://github.com/k2works/getting-started-formal-methods.git
cd getting-started-formal-methods
npm ci
npx gulp stainless:setup
cd apps/bouquet
sbt domain/compile domainTest/test
```

> ロケールが未設定（`C`）だと、sbt のテスト名の日本語が `???` になり、「答え合わせ」で名前を読めません。その場合は、`export LC_ALL=C.UTF-8 LANG=C.UTF-8` を付けて実行してください。

`domain/compile` の中で Stainless が走ります。出力は長く、`[warn]` が数百行出ます（`.holds` に関する警告などで、結果には影響しません）。次の 2 行を探すには、`sbt domain/compile domainTest/test 2>&1 | grep -E "total:|Tests:"` が便利です。期待する結果は、次の 2 行です（件数は記録ファイルの値です）。`total:` の行は、Stainless が 2 回走るため 2 回出ることがあります。どちらも同じ件数です。

```text
total: 428  valid: 428 ... invalid: 0    unknown: 0
Tests: succeeded 97, failed 0
```

この章で見るのは、そのうち `shipDate` の 1 件と、`ShipDateSpec`・`ShipDatePropertySpec` の 5 件です。

## 予想する

手を動かす前に、次を紙に書いてください。答えはこの章の最後の「予想の答え合わせ」にあります。

1. 届け日が 2026-12-25 のとき、出荷日は何日ですか
2. 届け日が 2027-01-01 のとき、出荷日は何日ですか
3. 届け日が 2028-03-01 のとき、出荷日は何日ですか
4. 実装の `- 1` をうっかり `+ 1` に書き換えたとします。Stainless は何と言うでしょう。「通る」「落ちる」のどちらで、落ちるなら**反例の届け日は何日目**でしょう（日付は 1970-01-01 からの日数で表します）
5. 4 のとき、ScalaTest のテストは赤になるでしょうか

## 考え方

### 約束事を 1 行で言う

BR-02 は「出荷日 = 届け日の前日」です。これを関数の**事後条件**（`ensuring`）で言います。関数の中身（`- 1`）と事後条件（`+ 1 == 届け日`）は同じことを別の形で言っているので、片方が間違えば Stainless が気づきます。

### なぜ日付を日数にするのか

Stainless は `java.time.LocalDate` を扱えません。そこで `domain` の中では、日付を 1970-01-01 からの日数（`BigInt`）で表します。暦との対応は証明の外（`domain-test`）に置き、性質テストで確かめます。**証明が保証するのは日数の上の話まで**、という線引きが、この連載で何度も出てきます。

## プログラミング

### 1. 日付のモデル

```scala
/** ドメインの日付。1970-01-01 からの日数で表す（Stainless が java.time を扱えないため）。 */
final case class Day(value: BigInt)

/** 届け日：得意先が花束を受け取る日 */
final case class DeliveryDate(day: Day)

/** 出荷日：花束を結束して出荷する日 */
final case class ShipDate(day: Day)
```

`Day` は日数、`DeliveryDate` は届け日、`ShipDate` は出荷日です。型を分けてあるので、届け日と出荷日を取り違えるとコンパイルが通りません。

### 2. 仕様を先に書く（Red）

TDD と同じく、実装より先に失敗を見ます。事後条件はそのままにして、実装を `+ 1`（誤り）にしてみます。

```scala
def shipDate(delivery: DeliveryDate): ShipDate = {
  ShipDate(Day(delivery.day.value + 1))   // 誤り
}.ensuring(res => res.day.value + 1 == delivery.day.value)
```

`sbt domain/compile` を実行すると、コンパイルの途中で Stainless が証明に失敗し、ビルドが止まります。実際の出力は次のとおりです。

```text
-- Error: domain/src/main/scala/bouquet/order/Shipping.scala:23:6 
23 |  def shipDate(delivery: DeliveryDate): ShipDate = {
   |      ^
   |      VC 'postcondition' @ 23:7: INVALID
   |      Found counter-example:
   |        delivery: DeliveryDate -> DeliveryDate(Day(BigInt("0")))
```

失敗しているのは `shipDate` の `postcondition`（検証条件）で、Stainless は**反例**を返します。ここで検証条件は 428 件中 1 件が invalid になります。

### 3. 最小の実装で通す（Green）

`+ 1` を `- 1` に直します。これが実装の全部です。

```scala
/** 届け日から出荷日を求める。
  *
  * INV-02（出典 BR-02）: 出荷日は届け日の前日である。
  */
def shipDate(delivery: DeliveryDate): ShipDate = {
  ShipDate(Day(delivery.day.value - 1))
}.ensuring(res => res.day.value + 1 == delivery.day.value)
```

再び `sbt domain/compile` を実行すると、`shipDate` の `postcondition` は Valid になります。リファクタリングする所はありません。

### 4. 暦との橋渡しを、証明の外で確かめる

日数モデルは暦と本当に合っているでしょうか。これは Stainless では言えません（`java.time` を扱えないため）。`domain-test` の中で、`LocalDate` と日数を行き来する小さな関数を作ります。

```scala
def toDay(date: LocalDate): Day = Day(BigInt(date.toEpochDay))

def toLocalDate(day: Day): LocalDate = LocalDate.ofEpochDay(day.value.toLong)

def shipDateOf(delivery: LocalDate): LocalDate = toLocalDate(Shipping.shipDate(DeliveryDate(toDay(delivery))).day)
```

これを使って、例示テストと性質テストを書きます。まず、手計算できる例です。

```scala
test("INV-02: 届け日 2026-12-25 の出荷日は 2026-12-24") {
  assert(shipDateOf(LocalDate.of(2026, 12, 25)) == LocalDate.of(2026, 12, 24))
}
```

次に、1900-01-01 から 2200-12-31 までの任意の届け日について、日数モデルの出荷日が暦の「前日」と一致することを、ScalaCheck で確かめます。

```scala
test("INV-02: 任意の届け日について、出荷日の日数は届け日の日数より 1 小さい") {
  forAll(deliveryDates) { delivery =>
    val day = toDay(delivery)
    assert(Shipping.shipDate(DeliveryDate(day)).day.value == day.value - 1)
  }
}

test("INV-02: 日数モデルで求めた出荷日は、暦の上で届け日の前日（LocalDate.minusDays(1)）と一致する") {
  forAll(deliveryDates) { delivery =>
    assert(shipDateOf(delivery) == delivery.minusDays(1))
  }
}
```

### 予想の答え合わせ

次を実行します。

```bash
sbt "domainTest/testOnly bouquet.order.ShipDateSpec bouquet.order.ShipDatePropertySpec"
```

出力は次のとおりです。

```text
ShipDateSpec:
- INV-02: 届け日 2026-12-25 の出荷日は 2026-12-24
- INV-02: 月と年をまたぐ（2027-01-01 の出荷日は 2026-12-31）
- INV-02: うるう年（2028-03-01 の出荷日は 2028-02-29）
ShipDatePropertySpec:
- INV-02: 任意の届け日について、出荷日の日数は届け日の日数より 1 小さい
- INV-02: 日数モデルで求めた出荷日は、暦の上で届け日の前日（LocalDate.minusDays(1)）と一致する
Tests: succeeded 5, failed 0, canceled 0, ignored 0, pending 0
```

| 予想 | 答え |
| :-- | :-- |
| 1 | 2026-12-24（上の 1 つ目のテスト名） |
| 2 | 2026-12-31（月と年をまたぐ） |
| 3 | 2028-02-29（うるう年） |
| 4 | **落ちる**。`postcondition` が INVALID。反例は `DeliveryDate(Day(BigInt("0")))`、つまり届け日が 0 日目（1970-01-01）のとき。`+ 1` なら出荷日は 1 日目で、前日の -1 日目にならないため |
| 5 | 赤になる**前に**ビルドが止まる。Stainless が `domain/compile` の一部として走るので、テストは実行されない |

予想 5 は、証明とテストの役割の違いを表しています。テストは「調べた入力」で確かめますが、Stainless は「どんな入力でも」確かめるので、先に落ちます。

## 規則で言うと

| 項目 | 証明（Stainless）が保証すること | 保証しないこと |
| :-- | :-- | :-- |
| 日数の上の関係 | どんな `Day` でも、出荷日の日数 + 1 = 届け日の日数 | — |
| 暦との一致 | — | 日数と `LocalDate` の対応。性質テストで 1900〜2200 年だけ確かめた |
| 休業日 | — | 休業日の前倒しはしない（仮定 A-1）。要件が変われば事後条件も変わる |
| `BigInt` と実際の日付 | 日数に上限はない | `LocalDate` は上限がある。範囲外の日付の扱いは未検証 |

**このモデルが成り立たない場面**：店の休業日（たとえば日曜日）に出荷できない運用になったら、「前日」ではなく「前日以前の直近の営業日」になり、事後条件も実装も変わります。証明が通ったことは、**要件が正しいこと**を意味しません。

## 練習問題

1. 実装を `- 2` に変えて `sbt domain/compile` を実行し、Stainless の出力を確かめてください。反例の届け日は何日目になりますか
2. 性質テストの日付の範囲を 1900 年より前に広げると、テストは通りますか。通る・通らないにかかわらず、保証される範囲はどう変わりますか
3. 「届け日の前日が日曜日なら、前々日（土曜日）に出荷する」という規則を足すとき、事後条件はどう書き換えますか。日数モデルで曜日を表すにはどうしますか

<details>
<summary>ヒント</summary>

1. 事後条件が成り立たない入力（どの届け日でも成り立たない）なので、反例は Stainless が選びます。筆者が測ったところ、INVALID で、反例の届け日は 0 日目でした。出力の値を読んでください
2. 筆者が測ったところ、1000 年まで広げても、2 件とも成功しました（全体レビューでの実測）。通っても、保証が広がるのは「調べた入力」だけです
3. 1970-01-01 は木曜日です。`(日数 + 4) % 7` で曜日が出ます。事後条件は「出荷日 + 1 == 届け日、または出荷日 + 2 == 届け日（前日が日曜のとき）」の形になります。ただし、実装まで直して試すと、第 3 章で扱う `Order` の `require` などが INVALID になります（全体レビューでの実測では 3 件）。第 1 章では、事後条件を書くところまでで十分です

</details>

## まとめ

- 約束事（INV-02）を事後条件として書き、Stainless が**どんな入力でも**成り立つことを証明しました
- 実装を壊すと、ビルドが止まり、反例が出ます。これが形式検証の Red です
- 証明が及ぶのは日数の上まで。暦との一致は性質テストが受け持ち、休業日や範囲外の日付は保証されません

次の第 2 章では、日付だけでなく**数量や ID を値オブジェクトにし**、不正な値を作れないようにします。エラーは `Either` で返し、Stainless が `Either` をどう扱うかを見ます。
