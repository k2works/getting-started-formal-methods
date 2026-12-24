# 第 2 章 値オブジェクトと invariant：数量は正

約束事 INV-03「数量は正である」を、Souther の `data` と `invariant` で書きます。Scala 編の第 2 章は、`Quantity` の `require(value > 0)` と、外部入力を受ける `from`（`Either` を返す）を書きました。Souther には `from` に当たるものがありません。そのかわり、**値を作る場所すべてが検査の対象**になり、`invariant` に近づく計算は**警告**されます。この章では、数量を 1 本減らす計算（`removeOne`）を例に、警告が出て、`guard` で直し、**直した `guard` の線の上に例の行が要る**ところまで読みます。

## この章の地図

```plantuml
@startuml
title 第 2 章で作るもの

rectangle "bouquet.product（product.sou）" {
  [ItemId\ninvariant: 1 以上] as I
  [Quantity\ninvariant: 1 以上\nINV-03] as Q
  [CompositionLine\n花材 + 数量] as L
  [scaleLine\nscaleLines] as S
  [removeOne\n数量が 1 のときは行が消える] as R
}
I --> L
Q --> L
L --> S
L --> R
@enduml
```

| 概念 | コード |
| :-- | :-- |
| 要求 INV-03（出典 BR-03） | `Quantity` の `invariant` |
| 花材と数量の 1 行 | `CompositionLine` |
| 花束を n 個に増やす（Scala 編の `scale`） | `scaleLine`・`scaleLines` |
| 数量を 1 本減らす（この章の主役） | `removeOne`（結果は `CompositionLine \| LineRemoved`） |

> この章では、Scala 編の `ShelfLifeDays`・`PurchaseUnit`・`LeadTimeDays` は書きません。書き方は `Quantity` と同じで、第 5 章の発注（購入単位とリードタイム）で、使う場面とあわせて書きます。

前提：第 1 章を読んでいること。

## 準備

```bash
cd getting-started-formal-methods
souther examples apps/bouquet-souther/src/main/souther/bouquet/product.sou --strict
```

期待する結果の最後の 2 行は、次のとおりです。

```text
3 behaviors: 3 implemented, 0 unimplemented, 0 injected; 0 rows waiting for a `let`.
adequacy: satisfied
```

## 予想する

答えはこの章の最後の「予想の答え合わせ」にあります。

1. `Quantity` の `invariant` を消すと、実装も例も変えていないのに、`souther examples --strict` は何か言うでしょうか
2. 数量が 3 の行から 1 本減らすと、数量はいくつですか。数量が 1 の行から 1 本減らすと、どうなるでしょう
3. `Quantity(line.quantity.value - 1)` と書いただけの実装に、コンパイラは何か言うでしょうか
4. `souther run` に、数量 0 の行を渡すと、どうなるでしょう
5. 花束を 2 個に増やす計算（数量どうしの掛け算）には、`removeOne` と同じ警告が出るでしょうか

## 考え方

### 約束事を、型の構築に持たせる

Scala 編は、`Quantity` を `case class` にして、`require(value > 0)` を置きました。外から来た値は `Quantity.from` を通し、不正なら `Left` にしました。Souther では、`data` に `invariant` を書くと、**その型の値を作る場所すべてで**検査されます。

```souther
// INV-03: 数量は正である。構築のたびに検査される
data ItemId = Int
    invariant value >= 1

data Quantity = Int
    invariant value >= 1
```

値を作れる場所は、`behavior` の本体と、外の世界（JSON などの入力の復号）です。本体で `Quantity(…)` と書く behavior は、`constructs Quantity` と宣言しなければなりません。

```text
-- INSUFFICIENT CONSTRUCTION AUTHORITY  E1002 -product.sou:26:1

26| behavior scaleLine : (line: CompositionLine, bouquets: Quantity) -> CompositionLine
    ^

Behavior `scaleLine` constructs `Quantity` but does not declare `constructs Quantity`.
Hint: Add `constructs Quantity` to `scaleLine`, or stop constructing Quantity here.
```

**構築の経路が、宣言として見える**わけです。Scala 編では、`Quantity(...)` はどこからでも書けて、`require` が実行時に守りました。

### 外の世界との境界は、復号が守る

`removeOne` は、あとで書きます。`souther run` に、数量 0 の行を渡します。

```bash
souther run apps/bouquet-souther/src/main/souther/bouquet/product.sou --behavior removeOne --input '{"item":1,"quantity":0}'
```

```text
input #1 could not be decoded — /quantity: must be at least 1
```

入力は、**behavior に届く前に、型の `invariant` で拒まれます**。Scala 編の `from` が `Left` を返す場面に、近いものです。ただし Souther では、この拒否は復号の仕事で、モデルの中に `Either` を書くことはありません。数量 3 と 1 は通り、次の結果になります。

```text
{"item":1,"quantity":2,"type":"CompositionLine"}
{"item":1,"type":"LineRemoved"}
```

## プログラミング

### 1. 計算の中で値を作ると、警告が出る

数量を 1 本減らす計算を、素直に書きます（この節のコードは、この時点の形を手で載せています。最終形は 2 で、実装から差し込みます）。

```souther
behavior removeOne : (line: CompositionLine) -> CompositionLine
    constructs CompositionLine, Quantity

let removeOne (line) = CompositionLine { item = line.item, quantity = Quantity(line.quantity.value - 1) }
```

コンパイルは通りますが、**警告**が出ます（E2011）。

```text
-- INVARIANT (WARNING)  E2011 -------------product.sou:62:71

62| let removeOne (line) = CompositionLine { item = line.item, quantity = Quantity(line.quantity.value - 1) }
                                                                          ^

16|     invariant value >= 1
        ^^^^^^^^^^^^^^^^^^^^
Nothing known at this point shows that this clause holds.

Constructing `Quantity` here may violate its invariant: nothing known at this point shows that it holds.
Hint: If inputs for which the construction fails are ones the behavior accepts, that failure is a business case: guard the construction with `guard`, or attempt it with `... as name else ...`, which checks the invariant once. If those inputs are not admitted by the model, the relation belongs to a data — declare it as an `invariant` on the input that holds these values, introducing such a data where none exists.
```

「`Quantity` をここで作ると、`invariant` を破るかもしれない。ここまでの情報では、成り立つと言えない」という意味です。**数量 1 の行から 1 本減らすと 0** で、`invariant` が破れます。そして、ヒントは直し方まで言います。**その入力が behavior に届くなら、それは業務の場合分け**です。`guard` で場合を分けるか、別の書き方（`... as name else ...`）で検査します。

### 2. `guard` で、業務の結果にする

最後の 1 本を減らしたら、**行が消える**ことにします。これは業務の判断で、仮定ではありません（Scala 編の `scale` には、この判断が現れませんでした）。

```souther
// 1 本減らす。最後の 1 本を減らすと数量が 0 になるので、その入力は業務上の結果（行が消える）にする
data LineRemoved =
    { item: ItemId
    }

behavior removeOne : (line: CompositionLine) -> CompositionLine | LineRemoved
    constructs CompositionLine, Quantity, LineRemoved

let removeOne (line) = {
    guard line.quantity.value > 1 else LineRemoved { item = line.item }
    CompositionLine { item = line.item, quantity = Quantity(line.quantity.value - 1) }
}
```

`guard` の後ろでは、数量が 2 以上と分かるので、警告は消えます。出力の型は、`CompositionLine | LineRemoved` という**裸の和**です。例は 3 つ書きます。

```souther
example removeOne
    | "three become two"
        : (CompositionLine { item = ItemId(1), quantity = Quantity(3) })
        -> CompositionLine { item = ItemId(1), quantity = Quantity(2) }
    | "two become one (the line the guard keeps)"
        : (CompositionLine { item = ItemId(1), quantity = Quantity(2) })
        -> CompositionLine { item = ItemId(1), quantity = Quantity(1) }
    | "the last one removes the line"
        : (CompositionLine { item = ItemId(1), quantity = Quantity(1) })
        -> LineRemoved { item = ItemId(1) }
```

2 行目の「2 本 → 1 本」は、書き足した行です。**最初は、この行を書いていませんでした。**3 本→ 2 本と、1 本→行が消える、の 2 行だけで、報告を読みます。

```text
  removeOne                implemented   rows 2    pending 0
    signature   out specified 2/2  observed 2/2  verified 2/2
    partition   axes 1   equivalence partitions 2/2
    border      borders 1   obligations 2/3
      ! no row is at the ON point (comparison@70:31)
          · read as removeOne/line.quantity: = 2
      · no OUT point is owed at line.quantity = 1 (comparison@70:31): excluded — no value can stand there
    branch      2/2
    decision    rules 2   taken 2
    replacement 2/2
...
adequacy: not satisfied
1 gap marked `!`: what a strict build refuses over.
1 gap(s) marked `!` above: the rows do not cover the model.
```

`guard` の条件 `line.quantity.value > 1` が、**線**を引いています。線の上は、`>` と `>=` を取り違えると結果が変わる値です。この線の ON の点は、数量 2 です。`!` は「その点に、例の行がない」と言い、`--strict` は止まります。**直した `guard` の線の上に、行がいる**のです。2 本 → 1 本の行を足すと、この `!` は消えます。

### 3. `invariant` が、例の義務を減らす

もう 1 つ、確かめます。`Quantity` から `invariant` を消すと、**実装も例も変えていないのに**、報告が変わります。

```text
  removeOne                implemented   rows 3    pending 0
    signature   out specified 2/2  observed 2/2  verified 2/2
    partition   axes 1   equivalence partitions 2/2
    border      borders 1   obligations 3/4
      ! no row is at an OUT point (comparison@69:31)
          · read as removeOne/line.quantity: in line.quantity < 1
    branch      2/2
    decision    rules 2   taken 2
    replacement 2/2
...
adequacy: not satisfied
1 gap marked `!`: what a strict build refuses over.
1 gap(s) marked `!` above: the rows do not cover the model.
```

`invariant` がないと、数量が 1 より小さい入力も `removeOne` に届きます。`guard` の下側（0 以下）に、例の行が要ります。`invariant` があれば、その側は「届かない入力」で、行は要りません。**型の約束事が、テストの数を減らしています。**

### 4. 掛け算の `stops` は、決められない

花束を n 個に増やす `scaleLine` は、数量を掛け算します。

```souther
behavior scaleLine : (line: CompositionLine, bouquets: Quantity) -> CompositionLine
    constructs CompositionLine, Quantity

let scaleLine (line, bouquets) =
    CompositionLine { item = line.item, quantity = Quantity(line.quantity.value * bouquets.value) }
```

警告は出ません。報告には、次のとおり出ます。

```text
  scaleLine                implemented   rows 2    pending 0
    signature   not applicable (this behavior's output is not a sum)
    partition   not applicable (the rules of this behavior divide no position)
    border      borders 0   obligations 0/0
    stops       may stop 0   not resolved 1
      · stop not resolved: 30:81; whether a run stops in bouquets * line.quantity is not determined: the input's types declare invariants or cases, and no input meeting them is built
    branch      not applicable (this body owes no arm)
    decision    rules 1   taken 1
    replacement 2/2
```

「`bouquets * line.quantity` が止まるかは決められない」と言っています。**分かるところは分かる、分からないところは分からないと言う**のが、Souther の報告の姿勢です。Scala 編の `scale` は、行数が変わらないこと、花材の並びが変わらないこと、数量の合計が「元の合計 × 個数」になることを、Stainless が**全入力について証明**しました。Souther の `scaleLines` は、書いた 2 行の例を実行するだけで、その証明はありません。数量の上限は、Scala 編と同じく置いていません。

### 予想の答え合わせ

| 予想 | 答え |
| :-- | :-- |
| 1 | 言う。`removeOne` の `guard` の下側（0 以下）に行がなく、`adequacy: not satisfied`（`--strict` が止まる） |
| 2 | 3 → 2。1 → `LineRemoved`（行が消える）。これは業務の判断 |
| 3 | 警告（E2011）。`invariant` を破るかもしれないと言い、`guard` などの直し方を勧める |
| 4 | 復号の段階で拒まれる（`/quantity: must be at least 1`）。`removeOne` は動かない |
| 5 | 警告は出ない。`stops` が「決められない」と報告する |

## 規則で言うと

| 項目 | Souther が保証すること | 保証しないこと |
| :-- | :-- | :-- |
| `invariant` | 構築のたびに検査される。外の入力は復号で拒まれる。破れうる構築は警告（E2011）で知らされる | 計算の途中で `invariant` が破れない**証明** |
| `constructs` | 値を作れる behavior が、宣言として一覧できる | 宣言された構築が正しいこと |
| 十分性 | `guard` の線の上の行が足りない場合に、`!` で止める | 業務の判断（行が消える）が正しいこと |
| 型と例の分担 | 型が決めた入力は、例の義務から外れる | 型に書いていない約束事は、例が支える |

**Stainless との違い**：Scala 編は、`scale` が行数と花材の並びを保ち、数量の合計が個数倍になることを**証明**しました。Souther は、型の構築に検査を置き、破れうる場所を警告し、**`guard` の線ごとに例を要求**します。`scale` のような掛け算には、証明のかわりに、`stops` の「決められない」という報告が付きます。

## 練習問題

1. `removeOne` の例から、「2 本 → 1 本」の行を消して、`--strict` を実行してください。何と言われますか
2. `Quantity` の `invariant` を消して、同じ実行をしてください。どの線の、どの側の行がないと言われますか
3. `removeOne` の `guard` を使わずに、`Quantity(line.quantity.value - 1)` だけに戻してください。警告は、どこに出ますか

<details>
<summary>ヒント</summary>

1. ON の点（数量 2）の行がない、と言われます（`adequacy: not satisfied`）
2. `guard` の線の OUT の点（`line.quantity < 1`）に、行がない、と言われます
3. `Quantity(…)` の呼び出しの桁位置に、E2011 が出ます。出力の型を `CompositionLine` に戻し、`LineRemoved` の定義と、`constructs` と `exposing` の宣言も外します（残すと E1006 や E1609 で止まります）

</details>

## まとめ

- INV-03 を、`Quantity` の `invariant` で書きました。**構築のたびに検査され、外の入力は復号で拒まれます。**Scala 編の `from` と `Either` は、モデルの中に書きません
- 計算の中で `invariant` を破りうる構築は、**警告（E2011）で見つかり**、`guard` で業務の結果にしました。直した `guard` の線の上には、例の行が要りました
- 型の `invariant` は、例の義務を減らします。掛け算のような、決められない計算は、「決められない」と報告されます。**証明ではなく、報告を読む**のが、この連載の読み方です

次の第 3 章では、受注の状態遷移（置く・出荷・届け日変更）を、**和型と `match`** で書きます。INV-09「出荷は多くて 1 回」を、Scala 編の Decider と比べます。
