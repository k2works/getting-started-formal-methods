# 第 4 章 在庫とロット：証明の代わりに、何が測れるか

ロットには、利用可能な数と、引当済の数があります。引き当てても、総量は変わりません（INV-07）。出荷日に使えないロットには触りません（INV-06）。Scala 編の第 4 章は、これを**帰納の補題**で証明し、証明が終わらないときの対処までを書きました。

Souther には、証明がありません。この章は、**証明が書けない代わりに、何が測れるか**を確かめます。連載の中で、保証の差がいちばん大きく見える章です。

## この章の地図

| 要求 | Scala 編 | この章の Souther |
| :-- | :-- | :-- |
| INV-01 数量は負にならない、入荷日は期限を超えない | `Lot` の `require` | `Count`・`Lot` の `invariant` |
| INV-06 出荷日に使えるロット | 日付の比較と証明 | `hasArrived`・`notExpired`・`isUsable`（境界の行） |
| INV-07 引当で総量は変わらない | 帰納の補題で証明 | `totalOf` と `allocate` の例。**型では言えなかった**（後述） |
| INV-12 予定在庫 | 漸化式を補題に分けて証明 | `projectedStock`（3 つの `fold` に分けた） |
| 期限の近い順（FEFO） | 証明せず、テスト | `byExpiry`（`List.sortBy`）と例 |

> 解放・消費・入荷（`release`・`consume`・`receive`）と、複数の単品にまたがる引当は書きません。引当の 1 手（`allocate`）までです。範囲を絞った理由は、Bolt S-C の計画にあります。

前提：第 1〜3 章を読んでいること。

## 準備

```bash
cd getting-started-formal-methods
souther examples apps/bouquet-souther/src/main/souther/bouquet/{ship,product,order,stock,purchase}.sou --strict
```

期待する結果の最後の 2 行は、次のとおりです（第 5 章の発注を含めた全体です）。

```text
21 behaviors: 21 implemented, 0 unimplemented, 0 injected; 0 rows waiting for a `let`.
adequacy: satisfied
```

## 予想する

答えはこの章の最後の「予想の答え合わせ」にあります。

1. 「入荷日 ≤ 出荷日 ≤ 期限」を 1 つの behavior に書くと、`souther examples` の報告は何と言うでしょう
2. `byExpiry` の並べ替えキーを、期限から入荷日に変えると、何が起きるでしょう
3. `allocate` が引き当てる数を、必要数と利用可能数の小さいほう（`Int.min`）ではなく、必要数そのものにすると、何が起きるでしょう
4. 「引き当てても総量が変わらない」を、`Allocation` の `invariant` に書けるでしょうか
5. 例を 53 行書けば、「どんなロットの組でも総量は減らない」と言えるでしょうか

## 考え方

### 証明の代わりに、報告書を読む

Stainless は「全部の入力で成り立つ」と**証明**しました。Souther は、書いた例を毎回実行し、**ルールから導いた分割と境界のうち、どの例も踏んでいないものを列挙**します。これは別の種類の保証です。どちらが強い、という話ではありません。Souther の側には、証明が言えることを言わない代わりに、次の 2 つがあります。

- 証明が**終わらない**ことはありません。この章までの全モデル（発注を含む 21 個の behavior）の測定は、筆者の環境で 8 秒ほどでした
- 代わりに、**コンパイラがモデルを読めない**ことがあります。そのとき報告は、`adequacy: undetermined`（決められない）と言います

この章の見どころは、2 つ目です。

### ロットの形（INV-01）

```souther
// INV-01: 数量（利用可能・引当済）は負にならず、入荷日は期限を超えない
data LotId = Int
    invariant value >= 1

data Count = Int
    invariant value >= 0

data Lot =
    { id: LotId
    , available: Count
    , reserved: Count
    , arrivedOn: Date
    , expiresOn: Date
    }
    invariant arrivedOn <= expiresOn

data Pick =
    { lot: LotId
    , quantity: Quantity
    }
```

`Count` は 0 以上、`Lot` は「入荷日 ≤ 期限」を、`invariant` に持ちます。Scala 編の `Lot` は `available + reserved` の合計を持ちましたが、Souther も同じ 2 つの数（`available`・`reserved`）にしました。

## プログラミング

### 1. 使えるロットかどうか（INV-06）

次のように、**1 つの behavior に**まとめて書いたとします。

```text
let isUsable (lot, shipDate) = lot.arrivedOn <= shipDate && shipDate <= lot.expiresOn
```

例を十分に書いても、報告は次のように言います。

```text
      · not read: comparison@23:70 — what it states was read, and it relates the value here to another value not shown to reach every value here, so which values here settle it on their own is not worked out, about `lot.expiresOn`
      · not read: comparison@23:70 — what it states was read, and it relates the value here to another value not shown to reach every value here, so which values here settle it on their own is not worked out, about `shipDate`
      · not accounted for: comparison@23:70 — what this rule states about lot.expiresOn: what it states was read, and it relates the value here to another value not shown to reach every value here, so which values here settle it on their own is not worked out
      · not accounted for: comparison@23:70 — what this rule states about shipDate: what it states was read, and it relates the value here to another value not shown to reach every value here, so which values here settle it on their own is not worked out
      · not accounted for: comparison@23:70 — what this rule states about lot.expiresOn: what it states was read, and it relates the value here to another value not shown to reach every value here, so which values here settle it on their own is not worked out
      · not accounted for: comparison@23:70 — what this rule states about shipDate: what it states was read, and it relates the value here to another value not shown to reach every value here, so which values here settle it on their own is not worked out
      · no line: comparison@77:48 — it relates the value here to another value rather than dividing the values here, about `day`
      · not read: comparison@77:48 — what it states was read, and it relates the value here to another value, but a run may stop on the way to it on values this compiler does not say, so not every value here is shown to get to it; a row was run to it at Date("2026-12-30"), and no other value is shown either way, about `lots[*
      · not accounted for: comparison@77:48 — what this rule states about lots[*].expiresOn: what it states was read, and it relates the value here to another value, but a run may stop on the way to it on values this compiler does not say, so not every value here is shown to get to it
      · not accounted for: comparison@77:48 — what this rule states about lots[*].expiresOn: what it states was read, and it relates the value here to another value, but a run may stop on the way to it on values this compiler does not say, so not every value here is shown to get to it
      · stop not resolved: 77:9; whether a run stops in something it works out is not determined: it is none of the operations this compiler tells apart; a run may stop at what is worked out at 77:9
      · stop not resolved: 77:63; whether a run stops in something it works out is not determined: it is none of the operations this compiler tells apart; a run may stop at what is worked out at 77:63
adequacy: undetermined
    stopped at a figure of this compiler     0
    stopped at no figure                     3
```

`adequacy: undetermined`、「どの図形（figure）にも止まらない」が 3 つです。意味は 2 つあります。

- **`not read`**：比較（`lot.expiresOn` と `shipDate`）は「読んだが、2 つの値を同時に動かす比較で、片方だけでは決まらないので、どの値が決め手かは調べていない」と言っています。**この線の境界の行が足りないかどうかを、コンパイラは言えません**
- **`stop not resolved`**：`Order` や `Lot` を作る行が止まるかどうか、決められません（第 3 章と同じ）

`guard` で 2 段に分けても、同じでした。**比較を 1 つずつの behavior に分けると**、読めるようになります。

```souther
// INV-06: 出荷日に使えるロットは、入荷済みで、期限を過ぎていない
behavior hasArrived : (lot: Lot, shipDate: Date) -> Bool

let hasArrived (lot, shipDate) = lot.arrivedOn <= shipDate

behavior notExpired : (lot: Lot, shipDate: Date) -> Bool

let notExpired (lot, shipDate) = shipDate <= lot.expiresOn

behavior isUsable : (lot: Lot, shipDate: Date) -> Bool

let isUsable (lot, shipDate) = hasArrived(lot, shipDate) && notExpired(lot, shipDate)
```

`hasArrived` は「入荷日 ≤ 出荷日」だけ、`notExpired` は「出荷日 ≤ 期限」だけを比べます。それぞれの線に、上（ON）・すぐ隣（OFF）・遠く（OUT）の行を書くと、`isUsable` は 2 つの結果の `&&` なので、読めるようになります。

> これは、Souther の**モデルの書き方に対する制約**です。Scala 編の「証明が終わらないとき、補題に分ける」に似ていますが、違いがあります。Stainless は答えを出せず、時間が過ぎます。Souther は**答えを出せないことを、すぐ言います**。ただし、どちらも「書き方を変える」ことが、解決です。

### 2. 境界の行は、型の `invariant` にもいる

`Lot` の `invariant arrivedOn <= expiresOn` にも、境界があります。「入荷日と期限が同じ日のロット」の行を書かないと、`--strict` は ON 点が空いていると言います。`isUsable` の行に、「入荷した日に期限が切れるロット」を 1 行足すと、この穴も同時に埋まります。

### 3. 合計を `fold` で数える

```souther
// INV-07: ロットの総量は、利用可能と引当済の合計
behavior totalOf : (lots: List<Lot>) -> Int

let totalOf (lots) = List.fold((acc, l) -> acc + l.available.value + l.reserved.value, 0, lots)

behavior usableAvailable : (lots: List<Lot>, shipDate: Date) -> Int

let usableAvailable (lots, shipDate) =
    List.fold((acc, l) -> if isUsable(l, shipDate) then acc + l.available.value else acc, 0, lots)
```

`List.fold` は、リストを畳みます。第 3 章の `replay` と同じです。`--strict` は、`fold` に**2 つ以上の要素を持つ行**と、**後ろの要素が結果を変える行**を求めます。「1 要素だけ」の行は、1 つ目で止まる実装と区別できないからです。

### 4. 期限の近い順（FEFO）

```souther
// 先に期限が来るロットから引き当てる
behavior byExpiry : (lots: List<Lot>) -> List<Lot>

let byExpiry (lots) = List.sortBy((l) -> l.expiresOn, lots)
```

並べ替えキーを入荷日に変えてみます。

```text
-- EXAMPLE  E1905 --------------------------stock.sou:515:12

515|         -> [
                ^

This example does not hold.

It is:
    [ Lot { arrivedOn = Date("2026-12-20"), available = Count(5), expiresOn = Date("2026-12-30"), id = LotId(2), reserved = Count(0) }, Lot { arrivedOn = Date("2026-12-20
But it needs to be:
    [ Lot { arrivedOn = Date("2026-12-20"), available = Count(2), expiresOn = Date("2026-12-25"), id = LotId(1), reserved = Count(0) }, Lot { arrivedOn = Date("2026-12-20
Hint: earliest expiry first
```

「期限の近い順」という行が、落ちます（E1905）。Scala 編の FEFO は、`insertByExpiry` の証明を諦め、ScalaCheck のテストで押さえました。Souther では、**例が落ちる**ことで、同じことが言えます。ただし、「どんなロットの並びでも」ではなく、**書いた例の範囲です**。

### 5. 引き当てる

```souther
data Need = Int
    invariant value >= 0

data Allocation =
    { need: Need
    , lots: List<Lot>
    , picks: List<Pick>
    }

let step (acc: Allocation, l: Lot, usable: Bool) = {
    guard usable && acc.need.value > 0 && l.available.value > 0
        else Allocation { need = acc.need, lots = acc.lots ++ [l], picks = acc.picks }
    let take = Int.min(l.available.value, acc.need.value)
    Allocation {
        need = Need(acc.need.value - take),
        lots = acc.lots
            ++ [
                Lot {
                    id = l.id,
                    available = Count(l.available.value - take),
                    reserved = Count(l.reserved.value + take),
                    arrivedOn = l.arrivedOn,
                    expiresOn = l.expiresOn
                }
            ],
        picks = acc.picks ++ [Pick { lot = l.id, quantity = Quantity(take) }]
    }
}

behavior allocate : (lots: List<Lot>, shipDate: Date, need: Need) -> Allocation
    constructs Allocation, Lot, Count, Need, Pick, Quantity

let allocate (lots, shipDate, need) =
    List.fold(
        (acc, l) -> step(acc, l, isUsable(l, shipDate)),
        Allocation { need = need, lots = [], picks = [] },
        byExpiry(lots)
    )
```

`step` が、1 つのロットに対する 1 手です。使えて、必要数が残っていて、利用可能が 1 以上のときだけ、`Int.min` で取れる分だけ取ります。`allocate` は、`byExpiry` の順に `step` を `fold` します。

> `step` は、`let` のヘルパーです。ヘルパーの `let` は、behavior を呼べません（E1818）。そのため、`isUsable` の結果（`Bool`）を、`allocate` の側で計算して `step` に渡しています。

「使えるかどうかを確かめる行（`usable &&`）」を外します。

```text
-- EXAMPLE  E1905 --------------------------stock.sou:681:12

681|         -> Allocation {
                ^

This example does not hold.

It is:
    Allocation { lots = [ Lot { arrivedOn = Date("2026-12-26"), available = Count(7), expiresOn = Date("2026-12-30"), id = LotId(1), reserved = Count(2) }, Lot { arrivedO
But it needs to be:
    Allocation { lots = [ Lot { arrivedOn = Date("2026-12-26"), available = Count(9), expiresOn = Date("2026-12-30"), id = LotId(1), reserved = Count(0) }, Lot { arrivedO
```

「使えないロットは飛ばす」の行が落ちます。次に、引き当てる数を、必要数そのものにします。

```text
-- EXAMPLE  E1905 --------------------------stock.sou:637:12

637|         -> Allocation {
                ^

This example does not hold.

It is:
    aborted: invariant violated on bouquet.stock.Count
But it needs to be:
    Allocation { lots = [ Lot { arrivedOn = Date("2026-12-20"), available = Count(0), expiresOn = Date("2026-12-25"), id = LotId(1), reserved = Count(2) }, Lot { arrivedO
Hint: the earliest expiry is drawn first
```

`It is:` が `aborted: invariant violated on bouquet.stock.Count` です。利用可能の数より多く取ると、`Count` が負になり、**例を実行している最中に `invariant` が破られました**。第 3 章で見た E2010（コンパイル時）とは別の、**実行時の検査**です。

### 6. 総量の保存（INV-07）は、型で言えなかった

`allocate` の例は、期待する出力に、`available` と `reserved` の変化を書いています。たとえば、利用可能 5・引当済 0 のロットから 3 を取ると、2 と 3 になります。**足すと、どちらも 5 です**。ただし、これは**例が言っていること**です。

型で言えないかを、試しました。`Allocation` に「依頼した数」と「引当前の総量」を持たせ、`invariant` に書きます。

```text
invariant requested.value == need.value + List.fold(... picks)
invariant held == List.fold(... lots)
```

`invariant` の中で `fold` を使うことは、できました。しかし、**`fold` の途中の状態（accumulator）は、まだ全部のロットを見ていない**ので、最初の状態で `held` が、手元のロットの合計と一致しません。

```text
-- EXAMPLE  E1905 -------------------------stock.sou:141:200

141|     | "one lot covers the need" : ([Lot { id = LotId(1), available = Count(5), reserved = Count(0), arrivedOn = Date("2026-12-20"), expiresOn = Date("2026-12-30") }], Date("20
                                                                                                                                                                                    

This example does not hold.

It is:
    aborted: invariant violated on bouquet.stock.Allocation
But it needs to be:
    Allocation { held = 5, lots = [ Lot { arrivedOn = Date("2026-12-20"), available = Count(2), expiresOn = Date("2026-12-30"), id = LotId(1), reserved = Count(3) } ], need = Need(
Hint: one lot covers the need

  allocate                 implemented   rows 5    pending 0
5 rows do not hold:
  allocate one lot covers the need (stock.sou:141:7): applying the behavior gave no answer
-- INVARIANT (WARNING)  E2011 ---------------stock.sou:75:98

75| let allocate (lots, shipDate, need) = List.fold((acc, l) -> step(acc, l, isUsable(l, shipDate)), Allocation { requested = need, need = need, held = List.fold((a, l) -> a + l.av
                                                                                                     ^

57|     invariant requested.value == need.value + List.fold((a, p) -> a + p.quantity.value, 0, picks)
        ^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^
Nothing known at this point shows that this clause holds.

58|     invariant held == List.fold((a, l) -> a + l.available.value + l.reserved.value, 0, lots)
        ^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^
```

`aborted: invariant violated on bouquet.stock.Allocation` と、E2011（この条項が成り立つと、わからない）が出ました。この形では書けません。`allocate` の本体を、`fold` ではなく、**途中の状態を持たない形**に書き直せば、言えるかもしれません。この連載では、そこまで進みません。**INV-07 は、例で支えるだけです**。Stainless が帰納の補題で証明したことの代わりは、ありません。

### 7. 予定在庫（INV-12）

```souther
// INV-12: ある日の予定在庫 = 現在の在庫 + 入荷予定 - 出庫予定 - 廃棄予定
data Incoming =
    { day: Date
    , quantity: Quantity
    }
data Outgoing =
    { day: Date
    , quantity: Quantity
    }

behavior plannedIn : (incoming: List<Incoming>, day: Date) -> Int

let plannedIn (incoming, day) =
    List.fold((acc, i) -> if i.day <= day then acc + i.quantity.value else acc, 0, incoming)

behavior plannedOut : (outgoing: List<Outgoing>, day: Date) -> Int

let plannedOut (outgoing, day) =
    List.fold((acc, o) -> if o.day <= day then acc + o.quantity.value else acc, 0, outgoing)

behavior plannedExpiry : (lots: List<Lot>, day: Date) -> Int

let plannedExpiry (lots, day) =
    List.fold((acc, l) -> if l.expiresOn < day then acc + l.available.value else acc, 0, lots)

behavior projectedStock : (
    lots: List<Lot>,
    incoming: List<Incoming>,
    outgoing: List<Outgoing>,
    day: Date
) -> Int

let projectedStock (lots, incoming, outgoing, day) =
    totalOf(lots) + plannedIn(incoming, day) - plannedOut(outgoing, day) - plannedExpiry(lots, day)
```

`projectedStock` は、現在の総量に、入荷予定・出庫予定・廃棄予定を足し引きします。**3 つの `fold` を、別々の behavior に分けました**。1 つの式に書くと、`isUsable` と同じ `undetermined` になりました（廃棄の比較が「止まるかもしれない道の先」にあり、読めないと言われました）。分けると、それぞれが 1 つの `fold` なので、読めます。

### 8. 全体の結果

```text
bouquet.stock                                            measurement: complete
  hasArrived               implemented   rows 4    pending 0
  notExpired               implemented   rows 4    pending 0
  isUsable                 implemented   rows 8    pending 0
  totalOf                  implemented   rows 2    pending 0
  usableAvailable          implemented   rows 7    pending 0
  byExpiry                 implemented   rows 3    pending 0
  allocate                 implemented   rows 5    pending 0
  plannedIn                implemented   rows 6    pending 0
  plannedOut               implemented   rows 6    pending 0
  plannedExpiry            implemented   rows 6    pending 0
  projectedStock           implemented   rows 2    pending 0
  declarations   borders 4   obligations 8/8
bouquet.purchase                                         measurement: complete
```

在庫の behavior は 11 個、例は 53 行です。ここまでで、`adequacy: satisfied` です。

### 予想の答え合わせ

| 予想 | 答え |
| :-- | :-- |
| 1 | `adequacy: undetermined`。2 つの値を同時に動かす比較は「読んだが、決め手は調べていない」（`not read`）。比較を 1 つずつ分けると読める |
| 2 | 「期限の近い順」の行が落ちる（E1905）。期限の早い順に並ばなくなるからです |
| 3 | 「the earliest expiry is drawn first」の行が落ちる。**例の実行中に `Count` の `invariant` が破られ、`aborted: invariant violated` と出る** |
| 4 | `invariant` の中に `fold` は書ける。ただし、`fold` の途中の状態で破れるので、この形では書けなかった |
| 5 | 言えない。例は具体的な組で、**すべてのロットの組**は踏んでいない。`--strict` が言うのは「書いた形に対して、抜けがない」ことだけ |

## 規則で言うと

| 項目 | Souther が保証すること | 保証しないこと |
| :-- | :-- | :-- |
| INV-01 | `Count`・`Lot` の `invariant` が、作るたびに検査される | 業務として正しい数であること |
| INV-06 | 入荷日・期限の線に、ON・OFF・OUT の行があること（`--strict`） | あらゆる日付で正しく判定すること |
| INV-07 | 例の期待値が、総量の保存を示すこと | **どんな入力でも総量が保存されること（証明）** |
| INV-12 | 3 つの `fold` に、境界と複数要素の行があること | あらゆる入荷・出庫の組で式が成り立つこと |
| FEFO | 並び替えを壊すと、例が落ちること | あらゆるロットの並びで、期限順になること |

**Stainless との違い**：Scala 編は、INV-07 を**帰納で証明**し、INV-12 は証明が 600 秒でも終わらないので、補題に分けて終わらせました。Souther は、**証明の代わりに、例の十分性を測り**、モデルが読めないときは `undetermined` と言います。「証明が終わらない」と「モデルが読めない」は、どちらも**書き方を変える**ことで解決しましたが、後者は測定の中で、すぐ分かります。一方、**保証の強さは、Stainless のほうが上です**。どちらを選ぶかは、「全入力の証明が要る不変条件か」で決まります。

## 練習問題

1. `byExpiry` の並べ替えを外して（`lots` をそのまま返して）、`souther examples` を実行してください。何行が落ちますか
2. `hasArrived` の `<=` を `<` に変えてください。報告は何を言いますか
3. `projectedStock` の 3 つの `fold` を、1 つの式に戻してください。報告は何と言いますか

<details>
<summary>ヒント</summary>

1. 2 行が落ちます。`byExpiry` の「earliest expiry first」と、`allocate` の「the earliest expiry is drawn first」です。コマンドの出力で確かめてください
2. 4 行が落ちます（E1905）。`hasArrived` の「入荷した日」、`isUsable` の「入荷した日」と「入荷した日に期限が切れるロット」、`usableAvailable` の「入荷した日は使える」です。入荷日当日は使えるはずが、使えないと返るからです。境界の行が、この違いを見つけます
3. 環境や版によって変わるので、実行して確かめてください。筆者の環境では、`undetermined` になりました（`plannedExpiry` に相当する比較が読めませんでした）

</details>

## まとめ

- 使えるロットの判定（INV-06）の境界を、**1 つの比較ごとの behavior** に分けて、`--strict` が読める形にしました
- 合計・予定在庫は、`fold` と例で書きました。`fold` の例は、**2 要素以上と、後ろが効く行**が要ります
- 例を壊すと落ちることで、FEFO と「使えないロットは飛ばす」を押さえました。引き当てすぎると、**例の実行中に `invariant` が破られます**
- **INV-07 は、型では書けませんでした**。例で支えるだけで、証明ではありません。これが、Stainless との大きな差のひとつです
- 「読めない」は、`adequacy: undetermined` として、**すぐ報告されます**。書き方を変えるのが対処です

次の第 5 章では、発注と購入単位（INV-04・05）を書きます。**`>=` を `>` に変える変異が、例を通り抜ける**ことを確かめます。
