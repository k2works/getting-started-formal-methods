# 第 2 章 値オブジェクトと Either：作れない値を作らない

数量は正でなければなりません（INV-03）。この約束事を、**型そのものに持たせます**。不正な値は、そもそも作れないようにします。外部から来る値は `Either` で受け、失敗を値として返します。

## この章の地図

```plantuml
@startuml
title 第 2 章：外部入力から値オブジェクトまで

[外部入力\n（BigInt）] --> [Quantity.from] : 検査
[Quantity.from] --> [Right(Quantity)] : 通る場合
[Quantity.from] --> [Left(エラー)] : 通らない場合
[Right(Quantity)] --> [Composition.scale] : 花束の個数倍
@enduml
```

| 概念 | コード |
| :-- | :-- |
| 要求 INV-03（数量は正） | `Quantity` の `require` と `from` |
| 失敗を値で返す | `Either[ProductError, Quantity]` |
| 商品構成 | `Composition`（この章では `scale` の事後条件だけ見る） |

前提：第 1 章を読んでいること（`sbt domain/compile` が通る環境）。

## 準備

第 1 章と同じです。この章の範囲のテストだけを実行するには、次を使います。

```bash
cd apps/bouquet
sbt "domainTest/testOnly bouquet.product.ValueObjectSpec bouquet.product.CompositionSpec"
```

## 予想する

答えはこの章の最後の「予想の答え合わせ」にあります。

1. `Quantity.from(BigInt(0))` は何を返しますか。`Quantity.from(BigInt(-1))` は
2. `def zeroQuantity(): Quantity = Quantity(BigInt(0))` と書いた関数を `domain` に足して `sbt domain/compile` を実行すると、何が起きますか。コンパイルエラー、Stainless の失敗、何も起きない、のどれでしょう
3. `from` の戻り値を、Scala 標準の `scala.util.Either` で書いたらどうなりますか
4. 構成が「バラ 3 本、カスミソウ 1 本」の花束を 2 個作るとき、必要な単品の数量はそれぞれいくつですか。総和はいくつですか

## 考え方

### 二重の守り

数量が正であることを、2 か所で守ります。

1. **型の不変条件**：`Quantity` のコンストラクタに `require(value > 0)` を置きます。Stainless は、`Quantity(...)` を呼ぶすべての場所で「引数が正であること」を証明しようとします。証明できなければ検証エラーです
2. **外部入力の入り口**：`from` が、受け取った値を検査して `Either` で返します。失敗しても例外を投げず、`Left` という値になります

型の不変条件は「内部の呼び出しの誤り」を、`from` は「外部からの不正な入力」を受け持ちます。

### 標準ライブラリとの違い

Stainless は `scala.util.Either` と標準の `List` を扱えません。`domain` の中では `stainless.lang.Either`・`stainless.collection.List` を使い、標準のものへの変換は証明の外（境界）で行います（ADR 0002）。

## プログラミング

### 1. 数量の値オブジェクト

```scala
/** 数量。INV-03: 数量は正である。生成は from を通す（外部入力は Either で受ける）。 */
final case class Quantity(value: BigInt):
  require(value > 0)

object Quantity:
  def from(value: BigInt): Either[ProductError, Quantity] =
    if value > 0 then Right(Quantity(value)) else Left(ProductError.NonPositiveQuantity)
```

### 2. 型の守りを見る（Red）

`Quantity(BigInt(0))` を直接呼ぶ関数を足してみます。

```scala
def zeroQuantity(): Quantity = Quantity(BigInt(0))
```

`sbt domain/compile` の出力は次のとおりです。

```text
-- Error: domain/src/main/scala/bouquet/product/Values.scala:43:52 
43 |  def zeroQuantity(): Quantity = Quantity(BigInt(0))
   |                                 ^
   |                              VC 'class invariant: inv' @ 43:34: INVALID
   |                              Found counter-example:
   |                                (Empty model)
```

`Quantity` の `require` が成り立たない呼び出しを、Stainless が `class invariant` の検証条件として INVALID にしました。

### 3. 外部入力は from を通す（Green）

不正な値を作れない代わりに、外部入力を受ける入り口が要ります。それが上の `from` です。0 以下なら `Left(NonPositiveQuantity)` を返し、`Quantity` を作りません。

### 4. Scala 標準の Either は使えない

`from` の戻り値を `scala.util.Either` にすると、次のようになります。

```text
-- Error: domain/src/main/scala/bouquet/product/Values.scala:44:110 
44 |  def fromScala(value: BigInt): scala.util.Either[ProductError, Quantity] =
   |  ^
   |Scala API `scala.util.Either` is not directly supported, please use `stainless.lang.Either` instead.
```

`domain` の中は `stainless.lang.Either` を使います。標準の `Either` が要る場所（`application` やテスト）では、境界で変換します。

### 5. 事後条件で性質を言う：商品構成の数量

`Composition.scale` は、各行の数量を花束の個数倍にします。事後条件で「行数が変わらない」「単品の並びが変わらない」「数量の総和が個数倍になる」を言っています。

```scala
/** 各行の数量を花束の個数倍にする。 */
def scale(lines: List[CompositionLine], bouquets: Quantity): List[CompositionLine] = {
  lines match
    case Nil()      => Nil[CompositionLine]()
    case Cons(h, t) => Cons(CompositionLine(h.item, Quantity(h.quantity.value * bouquets.value)), scale(t, bouquets))
}.ensuring(res =>
  res.size == lines.size &&
    itemIds(res) == itemIds(lines) &&
    totalQuantity(res) == totalQuantity(lines) * bouquets.value
)
```

「各数量が正」は、事後条件には書いていません。`Quantity` の型の不変条件が保っているからです。型に持たせた約束事は、事後条件を軽くします。

### 6. テストで押さえる

```scala
test("INV-03: 数量は 1 以上なら作れる") {
  assert(Quantity.from(BigInt(1)) == Right(Quantity(BigInt(1))))
  assert(Quantity.from(BigInt(30)) == Right(Quantity(BigInt(30))))
}

test("INV-03: 数量は 0 と負の値を拒否する（境界値 0・-1）") {
  assert(Quantity.from(BigInt(0)) == Left(ProductError.NonPositiveQuantity))
  assert(Quantity.from(BigInt(-1)) == Left(ProductError.NonPositiveQuantity))
}
```

境界の値（1 の次の 0、-1）を必ず入れます。

### 予想の答え合わせ

次を実行します。

```bash
sbt "domainTest/testOnly bouquet.product.ValueObjectSpec bouquet.product.CompositionSpec"
```

```text
ValueObjectSpec:
- INV-03: 数量は 1 以上なら作れる
- INV-03: 数量は 0 と負の値を拒否する（境界値 0・-1）
- BR-04: 品質維持日数は 1 以上なら作れ、0 と負の値は拒否する
- BR-04: 購入単位は 1 以上なら作れ、0 と負の値は拒否する
- BR-04: リードタイムは 0 以上なら作れ（当日入荷を許す）、負の値は拒否する
CompositionSpec:
- BR-04: 単品と数量の組合せから商品構成を作れる
- BR-04（仮定 A-5）: 空の商品構成は作れない
- BR-04（仮定 A-4）: 同じ単品が 2 回出る商品構成は作れない
- INV-03: 花束 2 個に必要な単品数量は、構成の数量の 2 倍になる
- INV-03: 花束 1 個に必要な単品数量は、構成と同じになる
```

| 予想 | 答え |
| :-- | :-- |
| 1 | どちらも `Left(NonPositiveQuantity)`（上の「数量は 0 と負の値を拒否する」） |
| 2 | **Stainless の失敗**。`class invariant` の検証条件が INVALID。反例は「空のモデル」 |
| 3 | **Stainless の抽出エラー**。「`scala.util.Either` は直接サポートされないので `stainless.lang.Either` を使うこと」 |
| 4 | バラ 6 本、カスミソウ 2 本、総和 8（上の「花束 2 個に必要な単品数量は、構成の数量の 2 倍になる」と、事後条件の `総和 × 個数`） |

予想 2 の反例は、第 1 章の `Day(0)` のような具体的な値ではなく「空のモデル」でした。この関数には入力がなく、定数 0 を渡しているだけだからです。

## 規則で言うと

| 項目 | 保証すること | 保証しないこと |
| :-- | :-- | :-- |
| 数量 | `Quantity` を作る全ての場所で値が正（型の不変条件） | 外部の値の意味（本当に注文したい数量か） |
| `from` | 0 以下を拒否し、1 以上を通す | 数量の上限（上限は設けていない） |
| `scale` | 行数・単品の並び・総和が個数倍 | 在庫が足りるか（第 4 章） |
| 境界 | — | `stainless.lang.Either`／`List` と標準のものとの変換は証明の外。テストで確かめる |

**このモデルが成り立たない場面**：商品名や住所のような**文字列**は、この章の方法では持てません。Stainless は `String.length` を扱えない（`bigLength()` なら扱える）ため、検証を優先して `domain` には名前を持たせていません（ADR 0002）。名前の長さや形式の検査が要件になったら、方針から考え直します。

## 練習問題

1. `LeadTimeDays`（リードタイム）は 0 を許し、負の値だけを拒否します。`from` の条件が `Quantity` と違う理由を、要件（当日入荷）から説明してください
2. `Composition.from` は空の構成と、同じ単品が 2 回出る構成を拒否します。`Quantity` の `from` と同じ「二重の守り」になっていますか。型の不変条件にあたる箇所を探してください
3. `scale` の事後条件から「総和が個数倍」の行を消すと、Stainless の結果はどうなりますか。実行して確かめてください（**終わらないことがあります**。制限時間を 5 分ほどに決めて、止めてください）

<details>
<summary>ヒント</summary>

1. `LeadTimeDays` の `require(value >= 0)` と `from` の条件を読み比べてください
2. `Composition` の case class の先頭付近にある `require` を見てください
3. 筆者が測ったところ、`sbt domain/compile` は 570 秒で打ち切りました。進捗は `Verified: 21 / 428` のまま動かず、Valid も INVALID も出ませんでした。つまり、約束を減らしたのに、570 秒の範囲では、証明が**終わりませんでした**。終わらない証明の扱いは、第 4 章で扱います。この問いは、結果が出なかったことを確かめる問いです

</details>

## まとめ

- 約束事を型の不変条件（`require`）に持たせ、外部入力は `from` で `Either` に受けました
- 型の守りを破る呼び出しは、Stainless が INVALID にします
- `scala.util.Either` は `domain` では使えません。境界での変換は証明の外にあります

次の第 3 章では、受注の**状態遷移**を Decider で書き、「出荷は多くて 1 回」を履歴全体で証明します。
