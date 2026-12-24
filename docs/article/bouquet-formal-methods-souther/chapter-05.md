# 第 5 章 発注と購入単位：境界の行がなければ、変異は通り抜ける

仕入れる数は、購入単位の倍数でなければなりません（INV-04）。入荷予定日は、発注日にリードタイムを足した日以降でなければなりません（INV-05）。Scala 編の第 5 章は、この 2 つを `require` で守り、**`>=` を `>` に変えても Stainless が Valid と言う**ことを、変異で見せました。境界の間違いは、テストの行が見つけました。

Souther では、同じ変異に対して、**境界の行がないこと自体を、報告書が `!` で言います**。この章は、その違いを手で確かめます。

## この章の地図

| 要求 | Scala 編 | この章の Souther |
| :-- | :-- | :-- |
| INV-04 数量は購入単位の倍数 | `require`（`%`） | `Int.floorMod` と `guard`。誤りは `NotMultiple` |
| INV-05 入荷予定日は、発注日 + リードタイム以降 | `require`（`>=`） | `Date.daysBetween` と `guard`。誤りは `TooEarly` |
| 購入単位・リードタイムの下限 | 型と `require` | `PurchaseUnit`（1 以上）・`LeadTimeDays`（0 以上）の `invariant` |
| 境界の間違い（変異） | Stainless は Valid、テストが検出 | 例が通り抜け、`--strict` が止める。行を足すと例が落ちる |

> 分割入荷と、活性（L-02）は扱いません。Scala 編は、第 6 章で TLA+ に回しました。

前提：第 1〜4 章を読んでいること。

## 準備

```bash
cd getting-started-formal-methods
souther examples apps/bouquet-souther/src/main/souther/bouquet/{ship,product,order,stock,purchase}.sou --strict
```

期待する結果の、発注の部分と最後の 2 行は、次のとおりです。

```text
bouquet.purchase                                         measurement: complete
  placePurchase            implemented   rows 7    pending 0
  declarations   borders 2   obligations 4/4
21 behaviors: 21 implemented, 0 unimplemented, 0 injected; 0 rows waiting for a `let`.
adequacy: satisfied
```

## 予想する

答えはこの章の最後の「予想の答え合わせ」にあります。

1. 「倍数で、間に合う」「倍数でない」「間に合わない」の 3 行だけ書いた `placePurchase` に、`souther examples` は何と言うでしょう。`--strict` を付けると、どうでしょう
2. その状態で、`>=` を `>` に変えると、例は通るでしょうか
3. `souther examples --generate` は、何を出力するでしょう
4. 生成された行を足してから、`>=` を `>` に変えると、何が起きるでしょう
5. 倍数の検査を `== 0` から `<= 1` に弱めると、何が落ちるでしょう

## 考え方

### 発注に、その時点の条件を持たせる

Scala 編の `PurchaseOrder` は、購入単位とリードタイムを、発注に持たせました。Souther の `Request` も同じです。**購入単位とリードタイムは、依頼の値**で、後から変わっても、過去の発注は変わりません。

```souther
data PurchaseUnit = Int
    invariant value >= 1

data LeadTimeDays = Int
    invariant value >= 0

// 発注の依頼。購入単位とリードタイムは、発注の時点の値を持つ
data Request =
    { quantity: Quantity
    , unit: PurchaseUnit
    , leadTime: LeadTimeDays
    , orderedOn: Date
    , expectedOn: Date
    }
data Accepted =
    { ...Request
    }
data NotMultiple =
    { quantity: Quantity
    , unit: PurchaseUnit
    }
data TooEarly =
    { expectedOn: Date
    , earliest: Date
    }
```

`PurchaseUnit` と `LeadTimeDays` の `invariant` も、境界の行を求めます（購入単位の 1、リードタイムの 0）。出力は 3 通りです。`Accepted` は受理、`NotMultiple`・`TooEarly` は、拒否の理由です。第 3 章と同じく、**裸の和**です。

### 検査は、足りなければ拒否、足りれば必ず受理

2 つの条件を、`guard` で順に調べます。1 つ目が通らなければ `NotMultiple`、2 つ目が通らなければ `TooEarly`、両方通れば `Accepted` です。

## プログラミング

### 1. 3 行だけ書く

```souther
// INV-04: 数量は購入単位の倍数。INV-05: 入荷予定日は、発注日 + リードタイム以降
behavior placePurchase : (request: Request) -> Accepted | NotMultiple | TooEarly
    constructs Accepted, NotMultiple, TooEarly

let placePurchase (request) = {
    guard Int.floorMod(request.quantity.value, request.unit.value) == 0
        else NotMultiple { quantity = request.quantity, unit = request.unit }
    guard Date.daysBetween(request.orderedOn, request.expectedOn) >= request.leadTime.value
        else TooEarly {
            expectedOn = request.expectedOn,
            earliest = Date.addDays(request.leadTime.value, request.orderedOn)
        }
    Accepted { ...request }
}
```

「倍数で、間に合う」「倍数でない」「間に合わない」の 3 行を書きます。例は全部通ります。`--strict` を付けると、止まります。

```text
  placePurchase            implemented   rows 3    pending 0
      ! no row is in `request.unit: 1 <= x <= 1` at request.unit
    border      borders 3   obligations 4/7
      ! no row is at the ON point (comparison@26:67)
      ! no row is at an OUT point above the line (comparison@25:68)
      ! no row is at an OUT point (comparison@26:67)
  declarations   borders 2   obligations 2/4
  PurchaseUnit
      ! no row is at the ON point value = 1 (invariant PurchaseUnit #1)
  LeadTimeDays
      ! no row is at the ON point value = 0 (invariant LeadTimeDays #1)
adequacy: not satisfied
6 gaps marked `!`: what a strict build refuses over.
6 gap(s) marked `!` above: the rows do not cover the model.
```

6 つの `!` が出ます。

- `PurchaseUnit` の ON 点（`value = 1`）と、`LeadTimeDays` の ON 点（`value = 0`）：型の `invariant` の境界
- `request.unit: 1 <= x <= 1`：購入単位が 1 のとき、`floorMod` は常に 0 になる行
- 倍数の線の OUT（上）と、リードタイムの線の ON と OUT：`guard` の比較の境界

「3 行で、全部通るのに、なぜ止まるか」。**どの行も、境界を踏んでいない**からです。

### 2. 変異を入れる

INV-05 の `>=` を `>` に変えます。リードタイムぴったりの入荷予定日が、拒否されるようになります。

```text
$ souther examples ship.sou product.sou purchase.sou
5 behaviors: 5 implemented, 0 unimplemented, 0 injected; 0 rows waiting for a `let`.
adequacy: not satisfied
6 gaps marked `!`: what a strict build refuses over.
(終了コード 0)

$ souther examples ship.sou product.sou purchase.sou --strict
adequacy: not satisfied
6 gaps marked `!`: what a strict build refuses over.
6 gap(s) marked `!` above: the rows do not cover the model.
(終了コード 1)
```

`souther examples` は、**終了コード 0** です。例は 3 行とも通ります。`--strict` は **1** で、止まります。変異の有無にかかわらず、`!` は同じ 6 つです。

**変異は、例を通り抜けました。止めたのは、`--strict` の `!` です**。Scala 編では、Stainless が Valid と言い、テストの境界の行がこの変異を見つけました。Souther では、**境界の行を書かなかったこと**を、報告書が指摘します。

### 3. `--generate` で、足りない行を出す

（この節の出力は、境界の行を書く**前**の `purchase.sou`（例が 3 行だけの形）で取りました。完成形のリポジトリで実行すると、`purchase` の足りない行は、もう出ません。）

```bash
souther examples apps/bouquet-souther/src/main/souther/bouquet/{ship,product,order,stock,purchase}.sou --generate
```

```text
// fills value = 1
// fills value = 0
// fills ON point of comparison@purchase.sou:26:67
// fills OUT point of comparison@purchase.sou:25:68
// fills OUT point of comparison@purchase.sou:26:67
```

「これを埋める」という行が、コメントつきで出ます。値は具体的です（`Quantity(1)`、`PurchaseUnit(1)`、`Date("2026-12-24")` など）。**期待する出力は `<?>` で、自分で書きます**。生成された行は、**入力だけ**を提案します。何が正しい出力かは、業務の判断だからです。

3 つの行を書き足します。

- 「購入単位 1、数量 1、リードタイム 0、発注日と入荷予定日が同じ日」→ `Accepted`（ON 点）
- 「数量 2、購入単位 3」→ `NotMultiple`（OUT 点）
- 「入荷予定日が、発注日より 2 日前（1970-01-01 と 1970-01-03）」→ `TooEarly`（OUT 点）

### 4. 変異は、境界の行が見つける

3 つの行を足して、`>` に変えた版を実行します。

```text
-- EXAMPLE  E1905 -----------------------purchase.sou:108:12

108|         -> Accepted {
                ^

This example does not hold.

It is:
    TooEarly { earliest = Date("2026-12-24"), expectedOn = Date("2026-12-24") }
But it needs to be:
    Accepted { expectedOn = Date("2026-12-24"), leadTime = LeadTimeDays(0), orderedOn = Date("2026-12-24"), quantity = Quantity(1), unit = PurchaseUnit(1) }
Hint: At $ the row states Accepted, but the behavior returned TooEarly.
Hint: one of one, delivered the day it is ordered (ON points)
```

「リードタイムぴったりで、受理される」行が落ちます（E1905）。`TooEarly` が返るからです。**生成された行を足すと、変異が例で見つかります**。

### 5. もう 1 行：置き換えの区別

生成された行を足すと、`--strict` が通りそうですが、**もう 1 つ**、`!` が残ります。

```text
      ! no row tells `-request.expectedOn + request.leadTime + request.orderedOn = 0` from `-request.expectedOn + 2 * request.leadTime + request.orderedOn = 1`, and a row at `request.expectedOn = 1970-01-01, request.leadTime = 0, request.orderedOn = 1970-01-02` would
adequacy: not satisfied
1 gap marked `!`: what a strict build refuses over.
1 gap(s) marked `!` above: the rows do not cover the model.
```

「2 つの式を、どの行も区別できない」と言っています。リードタイム 0 で、入荷予定日が発注日の **1 日前**の行を足すと、埋まります。

倍数の検査を弱めた版でも、例が落ちます。

```text
-- EXAMPLE  E1905 ------------------------purchase.sou:86:12

86|         -> NotMultiple { quantity = Quantity(13), unit = PurchaseUnit(12) }
               ^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^

This example does not hold.

It is:
    Accepted { expectedOn = Date("2026-12-23"), leadTime = LeadTimeDays(2), orderedOn = Date("2026-12-20"), quantity = Quantity(13), unit = PurchaseUnit(12) }
But it needs to be:
    NotMultiple { quantity = Quantity(13), unit = PurchaseUnit(12) }
Hint: At $ the row states NotMultiple, but the behavior returned Accepted.
```

`== 0` を `<= 1` に弱めると、「13 個を購入単位 12 で」が受理されます。「倍数でない」の行が落ちます。

### 予想の答え合わせ

| 予想 | 答え |
| :-- | :-- |
| 1 | `souther examples` は、全部通る。`--strict` は終了コード 1 で、6 つの `!`（境界の行がない）を言う |
| 2 | 通る。変異の有無で、例の結果は変わらない。`--strict` の `!` も同じ 6 つ |
| 3 | 足りない境界ごとに、コメントつきの行を出す。入力は具体的な値、期待する出力は `<?>`（自分で書く） |
| 4 | 「リードタイムぴったり」の行が落ちる（E1905）。`TooEarly` が返る |
| 5 | 「倍数でない」の行が落ちる（E1905）。13 個が受理される |

## 規則で言うと

| 項目 | Souther が保証すること | 保証しないこと |
| :-- | :-- | :-- |
| INV-04 | 倍数でない数量が、`NotMultiple` を返す例。倍数の線の、ON・OFF・OUT の行 | あらゆる数量・購入単位で、倍数が正しく判定されること |
| INV-05 | `daysBetween` の比較の線の、ON・OFF・OUT の行。変異が行で見つかること | あらゆる日付で `daysBetween` が止まらないこと |
| 購入単位・リードタイム | 型の `invariant` が、作るたびに検査される | 業務として正しい購入単位であること |

**Stainless との違い**：Scala 編は、`require` と `ensuring` を **SMT で証明**しました。**境界の誤りは、Valid のまま通り抜け**、テストの境界の行が見つけました。Souther は、**証明の代わりに、境界の行が欠けていることを指摘**します。同じ変異に対して、Scala 編は「テストを足す」、Souther は「`--strict` が止まるので、行を足す」と、**気づくきっかけ**が違います。**どちらも、境界の行を、人が書く**ことは同じです。

## 練習問題

1. `Int.floorMod` の検査を、`== 0` から `<= 1` に変えて、`souther examples` を実行してください。何行が落ちますか
2. `Date.addDays` を使った `TooEarly` の `earliest` を、わざと 1 日ずらしてください。何が落ちますか
3. `PurchaseUnit` の `invariant` を `value >= 2` に変えてください。報告は何を言いますか

<details>
<summary>ヒント</summary>

1. 「倍数でない」の 1 行が落ちます（E1905）。「購入単位 1」の行は、`floorMod` が常に 0 なので、影響を受けません
2. `TooEarly` を期待する 3 行（「too early」「delivered before it is ordered」「delivered the day before it is ordered」）が落ちます（E1905）。`earliest` の値が食い違うためです。さらに、`!` が 1 つ増えます（`else` が `continued` と区別できない）
3. 購入単位 1 を使う 3 行が、E1903（入力が作れない）で落ちます。さらに、ON 点が `value = 2` に動くので、`--strict` はその行を求めます

</details>

## まとめ

- INV-04 と INV-05 を、`Int.floorMod` と `Date.daysBetween` の `guard` で書きました。誤りは `NotMultiple`・`TooEarly` です
- **`>=` を `>` に変える変異は、境界の行がないと例を通り抜けます。止めるのは、`--strict` の `!` です**
- `--generate` が出した行を足すと、**変異は例で見つかります**。期待する出力は、人が書きます
- 型の `invariant`（購入単位・リードタイム）にも、境界の行がいります

次の第 6 章では、保存や時刻など、**外の世界**を Java に任せる書き方を扱います。`depends on` と `fake`、生成したクラスを Java から呼ぶところまでです。
