# 第 3 章 状態遷移と業務結果：出荷は多くて 1 回

受注は「受注済」から「出荷済」へ進みます。出荷できるのは受注済だけで、2 回出荷されてはいけません（INV-09）。Scala 編の第 3 章は、`decide`・`evolve` の Decider を書き、**どんなコマンド列でも 2 回出荷されない**ことを、補題として証明しました。Souther では、**コマンドごとに behavior を 1 つ**書き、状態とイベントと誤りを**裸の和**にして、`match` が全部の場合を覆うことをコンパイラに確かめさせます。この章の見せ場は 3 つです。`match` の腕を 1 つ消すとコンパイルが通らないこと、**型の `invariant`（INV-02）を破る構築が、コンパイルの時点で拒まれる**こと、そして**同じ ID かどうかの比較にも、例の行が 5 種類要る**ことです。

## この章の地図

```plantuml
@startuml
title 受注の状態遷移（この章の範囲）

[*] --> Initial
Initial --> Placed : placeOrder / OrderPlaced
Placed --> Placed : changeDeliveryDate / DeliveryDateChanged
Placed --> Shipped : shipOrder / OrderShipped
Shipped --> Shipped : shipOrder は AlreadyShipped
@enduml
```

| 概念 | コード |
| :-- | :-- |
| 状態 | `OrderState = Initial \| Placed \| Shipped` |
| コマンド（Scala 編の `decide`） | `placeOrder`・`shipOrder`・`changeDeliveryDate`（behavior が 1 つずつ） |
| イベントの適用（Scala 編の `evolve`） | `evolve`、履歴の再生 `replay` |
| 要求 INV-02（出荷日は届け日の前日） | `Order` の `invariant` |
| 要求 INV-09（出荷は多くて 1 回） | `shipOrder` の `match` と例 |

> 実装には、届け日変更（`changeDeliveryDate`）も含まれます。Scala 編は第 6 章で扱いますが、この連載では状態遷移の一部としてここで書きます。在庫が足りるか（`stockEnough`）は、Scala 編と同じく、殻が計算した結果を入力で受け取ります（ADR 0008）。

前提：第 1・2 章を読んでいること。

## 準備

```bash
cd getting-started-formal-methods
souther examples apps/bouquet-souther/src/main/souther/bouquet/{ship,product,order}.sou --strict
```

期待する結果の最後の 2 行は、次のとおりです。

```text
9 behaviors: 9 implemented, 0 unimplemented, 0 injected; 0 rows waiting for a `let`.
adequacy: satisfied
```

## 予想する

答えはこの章の最後の「予想の答え合わせ」にあります。

1. 出荷済の受注に `shipOrder` を送ると、何が返りますか。別の ID の受注に送ると、何が返りますか
2. `shipOrder` の `match` から、`Shipped` の腕を消すと、ビルドは何を言うでしょう
3. 受注を作る behavior（`placeOrder`）で、出荷日を `届け日の前日` ではなく `届け日と同じ日` にしてしまうと、いつ、何が止まるでしょう
4. 「受注の ID と、コマンドの ID が同じか」を比べる 1 行（`order.id == id`）に、例は何種類いるでしょう
5. 出荷の例を 9 行書いても、「出荷はどんなコマンド列でも 2 回起きない」と言えるでしょうか

## 考え方

### 状態とイベントと誤りは、裸の和にする

Scala 編は、`sealed trait` の `OrderState`・`OrderEvent`・`OrderError` を書きました。Souther では、`data` を `|` でつなぎます。**業務の結果（出荷された、まだ置かれていない、すでに出荷済み、ID が違う）は、出力の型に並べます。**例外も、`Either` もありません。

```souther
data Initial
data Placed =
    { order: Order
    }
data Shipped =
    { order: Order
    }
data OrderState = Initial | Placed | Shipped
```

```souther
data OrderPlaced =
    { order: Order
    }
data OrderShipped =
    { orderId: OrderId
    }
data DeliveryDateChanged =
    { orderId: OrderId
    , newDate: DeliveryDate
    }
data OrderEvent = OrderPlaced | OrderShipped | DeliveryDateChanged
```

```souther
data AlreadyPlaced =
    { orderId: OrderId
    }
data NotPlaced =
    { orderId: OrderId
    }
data AlreadyShipped =
    { orderId: OrderId
    }
data OrderIdMismatch =
    { expected: OrderId
    , actual: OrderId
    }
data InsufficientStock =
    { orderId: OrderId
    }
```

Scala 編の `decide` は、1 つの関数が `Either[OrderError, List[OrderEvent]]` を返しました。Souther では、**コマンドごとに behavior を分け**、出力の型に、そのコマンドで起きうる結果だけを書きます。`shipOrder` なら、`OrderShipped | NotPlaced | AlreadyShipped | OrderIdMismatch` です。**どの入力でどの結果が起きるか**が、シグネチャから読めます。

### 型の `invariant` で、INV-02 を持つ

Scala 編の `Order` は、`require(shipDate.day.value + 1 == deliveryDate.day.value)` を持ちました。Souther では、`data` の `invariant` に書きます。

```souther
data Order =
    { id: OrderId
    , quantity: Quantity
    , deliveryDate: DeliveryDate
    , shipDate: Date
    }
    invariant Date.addDays(1, shipDate) == deliveryDate.value
```

これで、**出荷日が届け日の前日でない `Order` は、どこでも作れません**。第 1 章の `shipDateOf` が、前日を計算します。

## プログラミング

### 1. 受注を置く

```souther
behavior placeOrder : (
    state: OrderState,
    id: OrderId,
    quantity: Quantity,
    deliveryDate: DeliveryDate
) -> OrderPlaced | AlreadyPlaced
    constructs OrderPlaced, AlreadyPlaced, Order

let placeOrder (state, id, quantity, deliveryDate) =
    match state with
        | Initial
            -> OrderPlaced {
                order = Order {
                    id = id,
                    quantity = quantity,
                    deliveryDate = deliveryDate,
                    shipDate = shipDateOf(deliveryDate)
                }
            }
        | Placed { order } -> AlreadyPlaced { orderId = id }
        | Shipped { order } -> AlreadyPlaced { orderId = id }
```

`Initial` のときだけ、受注が置かれます。`match` は、`Initial`・`Placed`・`Shipped` の 3 つとも書きます。`import` した `shipDateOf`（第 1 章）が、出荷日を計算します。複数のファイルを、そのまま `souther examples` に渡せます。

### 2. `invariant` を破る構築は、コンパイルで止まる

出荷日の計算を、わざと間違えます。`shipDateOf(deliveryDate)` のかわりに、届け日そのものを入れます。

```text
-- INVARIANT  E2010 ------------------------order.sou:101:25

101|                 order = Order {
                             ^

37|     invariant Date.addDays(1, shipDate) == deliveryDate.value
        ^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^
The value being built is one this clause rejects.

Constructing `Order` here violates its invariant: the value being built is one the invariant rejects. Fix the value.
```

**警告（E2011）ではなく、エラー（E2010）です。** 「この構築は、`invariant` が拒む値だ」と、コンパイラが**値の形から**判断しています。例を実行する前に止まります。第 2 章の `removeOne` は「破れるかもしれない」警告でした。ここは「確実に破れる」エラーです。

### 3. `match` の腕を消すと、コンパイルが通らない

`shipOrder` の `Shipped` の腕を消してみます。

```text
-- NON-EXHAUSTIVE MATCH  E1201 --------------order.sou:120:5

120|     match state with
         ^^^^^

This `match` on data `OrderState` does not cover every case.
Hint: Add a case for: Shipped
```

INV-09 のうち「出荷済みは、出荷できない」という側は、**この `match` が全部の場合を覆っていること**が支えています。腕を足し忘れると、例を書く前に止まります。Scala 編の `sealed trait` と同じ仕組みです。

### 4. 例で、誤りの向きを確かめる

`shipOrder` の本体は、次のとおりです。

```souther
behavior shipOrder : (
    state: OrderState,
    id: OrderId
) -> OrderShipped | NotPlaced | AlreadyShipped | OrderIdMismatch
    constructs OrderShipped, NotPlaced, AlreadyShipped, OrderIdMismatch

let shipOrder (state, id) =
    match state with
        | Initial -> NotPlaced { orderId = id }
        | Placed { order }
            -> {
                guard isOrder(order, id) else OrderIdMismatch { expected = order.id, actual = id }
                OrderShipped { orderId = id }
            }
        | Shipped { order }
            -> {
                guard isOrder(order, id) else OrderIdMismatch { expected = order.id, actual = id }
                AlreadyShipped { orderId = id }
            }
```

`OrderIdMismatch` の `expected` と `actual` を、取り違えたらどうなるでしょう。

```text
-- EXAMPLE  E1905 --------------------------order.sou:261:12

261|         -> OrderIdMismatch { expected = OrderId(1), actual = OrderId(2) }
                ^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^

This example does not hold.

It is:
    OrderIdMismatch { actual = OrderId(1), expected = OrderId(2) }
But it needs to be:
    OrderIdMismatch { actual = OrderId(2), expected = OrderId(1) }
Hint: a placed order of another id is refused
```

例が、書いた答えと食い違った場所で止まります（E1905）。ここまでは、第 1 章と同じです。

### 5. ID の比較には、5 種類の行がいる

`isOrder` は、受注の ID とコマンドの ID が同じかを比べます。

```souther
let isOrder (order: Order, id: OrderId) = order.id == id
```

「出荷する」「誤り（ID が違う）」の例を、1 行ずつ書いただけでは、`--strict` は通りません。次は、`shipOrder` の ID の比べ方に関する例（「受注の ID が 2、命令が 2」「受注が 2 で命令が 1」「受注が 1 で命令が 3」「受注が 3 で命令が 1」の 4 行）を除いた報告です。

```text
  shipOrder                implemented   rows 5    pending 0
      ! no row is at the OFF point above the line (comparison@85:52)
      ! no row is at an OUT point below the line (comparison@85:52)
      ! no row is at an OUT point above the line (comparison@85:52)
...
adequacy: not satisfied
6 gaps marked `!`: what a strict build refuses over.
6 gap(s) marked `!` above: the rows do not cover the model.
```

等しいかどうかの線にも、**線の上（ON：同じ ID）、すぐ隣（OFF：1 違う ID）、遠く（OUT：下と上）**があります。報告は、すぐ隣（上）と、遠く（下と上）の行がないと言っています。足すと、さらに `2` と `2` の行（ID が 1 でない同じ値）を要求する `!` も出ました。最終形では、`shipOrder` に 9 行、`changeDeliveryDate` に 10 行の例があります。

```text
bouquet.order                                            measurement: complete
  placeOrder               implemented   rows 3    pending 0
  shipOrder                implemented   rows 9    pending 0
  changeDeliveryDate       implemented   rows 10   pending 0
  evolve                   implemented   rows 8    pending 0
  replay                   implemented   rows 5    pending 0
...
9 behaviors: 9 implemented, 0 unimplemented, 0 injected; 0 rows waiting for a `let`.
adequacy: satisfied
```

> 比較の 1 行を、`shipOrder` と `changeDeliveryDate` に**書き分けず**、`isOrder` に切り出しました。書き分けると、同じ線の `!` が、behavior の数だけ現れます。例の行を減らしたいのではなく、**同じ約束事を 1 か所に置く**ためです。

### 6. 届け日変更と、イベントの適用

届け日変更は、受注済のときだけ通ります。在庫が足りない（`stockEnough` が偽）ときは、`InsufficientStock` で拒みます。

```souther
behavior changeDeliveryDate : (
    state: OrderState,
    id: OrderId,
    newDate: DeliveryDate,
    stockEnough: Bool
) -> DeliveryDateChanged | NotPlaced | AlreadyShipped | OrderIdMismatch | InsufficientStock
    constructs DeliveryDateChanged, NotPlaced, AlreadyShipped, OrderIdMismatch, InsufficientStock

let changeDeliveryDate (state, id, newDate, stockEnough) =
    match state with
        | Initial -> NotPlaced { orderId = id }
        | Placed { order }
            -> {
                guard isOrder(order, id) else OrderIdMismatch { expected = order.id, actual = id }
                guard stockEnough else InsufficientStock { orderId = id }
                DeliveryDateChanged { orderId = id, newDate = newDate }
            }
        | Shipped { order }
            -> {
                guard isOrder(order, id) else OrderIdMismatch { expected = order.id, actual = id }
                AlreadyShipped { orderId = id }
            }
```

イベントを状態に適用するのが `evolve`、イベントの列を畳むのが `replay` です。

```souther
behavior evolve : (state: OrderState, event: OrderEvent) -> OrderState
    constructs Placed, Shipped, Order

let evolve (state, event) =
    match state with
        | Initial
            -> match event with
                | OrderPlaced { order } -> Placed { order = order }
                | OrderShipped { orderId } -> state
                | DeliveryDateChanged { orderId, newDate } -> state
        | Placed { order }
            -> match event with
                | OrderPlaced { order = o } -> state
                | OrderShipped { orderId } -> Shipped { order = order }
                | DeliveryDateChanged { orderId, newDate }
                    -> Placed {
                        order = Order {
                            id = order.id,
                            quantity = order.quantity,
                            deliveryDate = newDate,
                            shipDate = shipDateOf(newDate)
                        }
                    }
        | Shipped { order } -> state
```

```souther
behavior replay : (state: OrderState, events: List<OrderEvent>) -> OrderState

let replay (state, events) = List.fold((s, e) -> evolve(s, e), state, events)
```

Scala 編のイベントは、`DeliveryDateChanged` に新しい出荷日（`newShipDate`）も持たせ、`canApply` という事前条件で、整合を保ちました。Souther のイベントは、**新しい届け日だけ**を持ちます。`evolve` が `shipDateOf` で出荷日を計算して、`Order` を作り直します。`invariant` が、整合を保ちます。事前条件は書きません。

`evolve` が受け取る「そのイベントを、その状態に適用できるか」は、Scala 編では `canApply` で表しました。Souther の `evolve` は、**適用できない組み合わせでは、状態をそのまま返します**（Scala 編の `case _ => state` と同じです）。

### 7. 報告が「決められない」と言うところ

```text
  placeOrder               implemented   rows 3    pending 0
    stops       may stop 0   not resolved 2
      · stop not resolved: 101:25; whether a run stops at Order at 101:25 is not determined: what its type requires of the values it is made of is not read
      · stop not resolved: 105:32; whether a run stops in something it works out is not determined: it is none of the operations this compiler tells apart; a run may stop at the call of shipDateOf at 105:32; shipDateOf may stop at what
  shipOrder                implemented   rows 9    pending 0
  changeDeliveryDate       implemented   rows 10   pending 0
  evolve                   implemented   rows 8    pending 0
    stops       may stop 0   not resolved 2
      · stop not resolved: 176:33; whether a run stops at Order at 176:33 is not determined: what its type requires of the values it is made of is not read
      · stop not resolved: 180:40; whether a run stops in something it works out is not determined: it is none of the operations this compiler tells apart; a run may stop at the call of shipDateOf at 180:40; shipDateOf may stop at what
  replay                   implemented   rows 5    pending 0
    stops       may stop 0   not resolved 1
      · stop not resolved: 189:50; whether a run stops in something it works out is not determined: it is none of the operations this compiler tells apart; a run may stop at the call of evolve at 189:50; evolve may stop at the construc
```

`Order` を作る行（`placeOrder`・`evolve`）で、「`Order` の型が値に要求することが、読まれていない」と言います。`shipDateOf` は第 1 章で、`Date` の端で止まりうると指摘されました。この指摘が、`replay` まで**つながって**報告されています。`replay` は `evolve` を呼び、`evolve` は `Order` を作るからです。

> 「決められない」は、「止まる」と同じではありません。**止まらないことの証明がない、という報告**です。Scala 編の Stainless は、`replay` を、事前条件（`applicable`：イベントの列を順に適用できること）つきで検証しました。Souther は、ここを証明しません。

### 予想の答え合わせ

| 予想 | 答え |
| :-- | :-- |
| 1 | 出荷済 → `AlreadyShipped`。別 ID → `OrderIdMismatch`（`expected` が受注の ID、`actual` が命令の ID） |
| 2 | コンパイルが通らない（E1201「`match` が全部の場合を覆っていない」）。足りない腕（`Shipped`）も言う |
| 3 | 例の実行より前に、コンパイルが止まる（E2010「構築が `invariant` に拒まれる」） |
| 4 | 線の上（同じ ID）、すぐ隣（1 違い）、遠く（下と上）の行が要る。さらに、ID が 1 以外で同じ行（`2` と `2`）も要求された。`isOrder` に切り出したので、`--strict` の指摘は、この比較 1 か所分 |
| 5 | 言えない。例は具体的な組で、**コマンド列のすべて**は踏んでいない。`replay` の例（5 行）が踏むのは、その中のいくつかだけ |

## 規則で言うと

| 項目 | Souther が保証すること | 保証しないこと |
| :-- | :-- | :-- |
| INV-02 | `Order` を作るたびに `invariant` が検査される。確実に破れる構築はコンパイルで止まる（E2010） | 出荷日の計算が、あらゆる届け日で止まらないこと（`not resolved`） |
| INV-09（出荷済みは出荷しない） | `match` が全部の場合を覆う（E1201）。出荷済みの例が `AlreadyShipped` を返すこと | **どんなコマンド列でも**2 回出荷されないこと（証明ではなく、例） |
| 比較の線 | ID の比較に、線の上・すぐ隣・遠くの行がある（`--strict`） | ID の付け方が業務に合っていること |
| 状態遷移の整合 | `evolve` が `Order` を作り直すとき、`invariant` が検査される | 適用できないイベントを、そもそも受け付けないこと（状態をそのまま返す） |

**Stainless との違い**：Scala 編は、`OrderDecider.decide` が返したイベントを `evolve` で適用すると、**かならず適用できる**ことを証明しました（`ensuring(applicable(...))`）。Souther には、`ensuring` にあたる、全入力についての事後条件の証明はありません（README が、証明器ではないと言っています）。そのかわり、**コマンドごとの出力の型**が、起きうる結果を限り、`match` と `invariant` と例が、残りを支えます。**2 回出荷されない**ことは、例と網羅で言い、証明では言いません。

## 練習問題

1. `shipOrder` の `Placed` の腕で、`OrderIdMismatch` の `expected` と `actual` を入れ替えて、`souther examples` を実行してください。何行が落ちますか
2. `evolve` の `Initial` の腕で、`OrderPlaced` が来たとき `Placed` を作らず、`state` のままにしてください。落ちる例は、どれですか
3. 受注の `invariant` を消し、`placeOrder` の出荷日を届け日そのものにしてください。`souther examples` は、何を言いますか

<details>
<summary>ヒント</summary>

1. `Placed` の腕で `OrderIdMismatch` を返す 4 行が落ちます（E1905）。落ちた行ごとに、「It is」と「But it needs to be」が出ます。`Shipped` の腕の行は、直していないので落ちません
2. `evolve` の「placing an initial order」と、`replay` の「a single placement」「place, move, ship」の 3 行が落ちます（`Initial` のまま、と言われます）。コマンドの出力で確かめてください
3. `invariant` が拒まなくなるので、コンパイルは進みます。**例が拒みます**。`placeOrder` の「shipping the day before」の行が、出荷日が届け日と同じ日になって、E1905 で落ちます。型の約束事を消しても、例が 1 行残っていれば、気づけます

</details>

## まとめ

- INV-09 を、**コマンドごとの behavior と、裸の和の出力、網羅される `match`**で書きました。腕を 1 つ消すと、コンパイルが通りません
- INV-02 を、`Order` の `invariant` に持たせました。確実に破れる構築は、**例を実行する前に**エラー（E2010）で止まります
- 比較の 1 行にも、**線の上・近く・遠くの行**が要ります。`isOrder` を切り出して、同じ約束事を 1 か所に置きました
- 「どんなコマンド列でも 2 回出荷されない」は、例と網羅で支えますが、**証明はしません**。Scala 編の補題との違いです

次の第 4 章では、在庫とロット（INV-01・06・07・12）を書きます。リストを `fold` で畳む計算が増え、報告が「読めない」（`undetermined`）と言う場面が出てきます。証明が書けない代わりに、何が測れるかを確かめます。
