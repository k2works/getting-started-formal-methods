# 第 3 章 Decider と状態遷移：出荷は多くて 1 回

受注の状態は、受け付けて、出荷して、終わります。「出荷は多くて 1 回」（INV-09）を、**コマンドの列**について調べます。この章の主役は Decider です。**判断**（`decide`）と**適用**（`evolve`）を分け、状態遷移を純粋な関数にします。Scala 編は、Stainless でイベント列の全長について帰納で証明しました。Kotlin 編は、bmc4j で**手数を区切って**証明し、区切りの外を性質テストが受け持ちます。この違いを、数字で見ます。

## この章の地図

```plantuml
@startuml
title 第 3 章：受注の状態遷移

[*] --> Initial
Initial --> Placed : PlaceOrder\n（OrderPlaced）
Placed --> Placed : ChangeDeliveryDate\n（DeliveryDateChanged）
Placed --> Shipped : Ship\n（OrderShipped）
Shipped --> [*]
@enduml
```

| 概念 | コード |
| :-- | :-- |
| 要求 INV-02・INV-08・INV-09・INV-11 | `OrderProofs` の証明 |
| 状態・コマンド・イベント・エラー | `OrderState`・`OrderCommand`・`OrderEvent`・`OrderError`（`sealed interface`） |
| 判断 | `OrderDecider.decide`（`Either<OrderError, List<OrderEvent>>` を返す） |
| 適用 | `OrderDecider.evolve`（事前条件 `require(canApply)`） |

前提：第 2 章を読んでいること。

## 準備

第 1 章と同じです。この章の範囲だけを実行するには、次を使います。

```bash
cd apps/bouquet-kotlin
./gradlew :domain-test:test --tests 'bouquet.order.*'
./gradlew :domain-proofs:test --tests 'bouquet.order.OrderProofs'
```

## 予想する

答えはこの章の最後の「予想の答え合わせ」にあります。

1. すでに受け付けた受注に、同じ `PlaceOrder` をもう一度送ると、何が返りますか
2. 受付 → 出荷 → 出荷 の順にコマンドを送ると、イベントは何が出ますか。最後の状態は何ですか
3. `OrderDecider.evolve(Initial, OrderShipped(id))` を呼ぶと、何が起きますか。Scala 編では、この呼び出しを Stainless が事前条件の違反として止めました
4. 出荷済の受注に `Ship` が通るように、`decide` を壊したとします。bmc4j の証明は、何件が反駁されるでしょう。Kotest は、何件が落ちるでしょう
5. 「4 手までのコマンド列で、`OrderShipped` は 1 回以下」の証明は、「3 手まで」の証明と同じように通るでしょうか

## 考え方

### 判断と適用を分ける

- **判断**（`decide`）：いまの状態とコマンドから、イベントの列を決める。拒否するなら、理由（`OrderError`）を `Left` で返す。状態は変えない
- **適用**（`evolve`）：状態にイベントを 1 つ適用して、次の状態を返す。拒否はしない（拒否は `decide` の仕事）

どちらも、時刻や乱数、データベースに触れない純粋な関数です。同じ入力なら、いつでも同じ結果になります。だから、証明しやすく、テストしやすくなります。

### evolve の事前条件

`evolve` は、「このイベントを、この状態に適用してよい」ときだけ呼べます。それを `canApply` で表し、`evolve` の先頭で `require(canApply(state, event))` とします。`decide` が返したイベント列は、必ず適用できなければなりません。これを、証明で確かめます。

### 手数を区切る

Scala 編は、`shippedAtMostOnce` を、**イベント列の長さについての帰納**で証明しました。Stainless は、帰納を使えるからです。bmc4j は、ループを上限まで展開して調べる**有界**の検査です。そこで、「初期状態から、任意のコマンドを `n` 手まで送る」という形で証明します。`n` を増やすと、検査は重くなります。どこまで増やせるかは、この章の「予想の答え合わせ」で測った値を見ます。

## プログラミング

### 1. モデル：状態・コマンド・イベント・エラー

受注は、識別子と商品・数量・届け先を 1 つずつ持ちます。届け先の氏名や住所は、持ちません（文字列は持たない。第 2 章）。

```kotlin
/**
 * 受注。
 *
 * BR-01（1 受注 = 1 届け先 = 1 商品）は、product・destination が 1 つずつの型で表す。
 * INV-02（出荷日は届け日の前日）は型の不変条件にする。INV-03（注文数量は正）は [Quantity] の不変条件で保たれる。
 * 届け日は [Day.MIN] より大きいので、`deliveryDate.day.value - 1` は桁あふれしない。
 */
data class Order(
    val id: OrderId,
    val customer: CustomerId,
    val product: ProductId,
    val quantity: Quantity,
    val destination: DestinationId,
    val deliveryDate: DeliveryDate,
    val shipDate: ShipDate,
) {
    init {
        require(shipDate.day.value == deliveryDate.day.value - 1) { "出荷日は届け日の前日でなければなりません" }
    }
}
```

`require` が、INV-02（出荷日は届け日の前日）を型に持たせます。`deliveryDate.day.value - 1` は、第 1 章の `DeliveryDate` の制約のおかげで、桁あふれしません。

```kotlin
/** 受注の状態。状態モデル：[*] → 受注済 → 出荷済。Initial は [*]（まだ受け付けていない）。 */
sealed interface OrderState {
    data object Initial : OrderState

    data class Placed(val order: Order) : OrderState

    data class Shipped(val order: Order) : OrderState
}
```

状態は 3 つです。`Initial` は、まだ受け付けていない状態です。

```kotlin
data class PlaceOrder(
    val orderId: OrderId,
    val customer: CustomerId,
    val product: ProductId,
    val quantity: Quantity,
    val destination: DestinationId,
    val deliveryDate: DeliveryDate,
) : OrderCommand

data class Ship(val orderId: OrderId) : OrderCommand
```

```kotlin
data class OrderPlaced(val order: Order) : OrderEvent

data class OrderShipped(val orderId: OrderId) : OrderEvent
```

```kotlin
/** コマンドを拒否する理由。 */
sealed interface OrderError {
    data class AlreadyPlaced(val orderId: OrderId) : OrderError

    data class NotPlaced(val orderId: OrderId) : OrderError

    data class AlreadyShipped(val orderId: OrderId) : OrderError

    data class OrderIdMismatch(val expected: OrderId, val actual: OrderId) : OrderError

    data class InsufficientStock(val orderId: OrderId, val shipDate: ShipDate) : OrderError
}
```

届け日変更のコマンドは、次のとおりです。在庫が足りるかの判定は、この Decider の外（殻）が行い、結果の真偽だけを渡します（Scala 編の ADR 0008 と同じ）。

```kotlin
/**
 * 届け日変更（BUC-04）。[stockEnough] は、変更後の出荷日に花材が足りるか（INV-11）。
 * 在庫の判定は殻（CommandHandler）が行い、結果だけをここに渡す（Scala 版の ADR 0008 と同じ）。
 */
data class ChangeDeliveryDate(
    val orderId: OrderId,
    val newDate: DeliveryDate,
    val stockEnough: Boolean,
) : OrderCommand
```

### 2. 適用できるかの条件

```kotlin
/** event を state に適用できるか（evolve の事前条件）。 */
fun canApply(state: OrderState, event: OrderEvent): Boolean = when (state) {
    Initial -> event is OrderPlaced
    is Placed -> when (event) {
        is OrderShipped -> event.orderId == state.order.id
        is DeliveryDateChanged ->
            event.orderId == state.order.id && event.newShipDate.day.value == event.newDate.day.value - 1
        else -> false
    }
    is Shipped -> false
}
```

`Shipped` の受注には、どのイベントも適用できません。終わった受注は、もう変わりません。

```kotlin
/** events を順に適用できるか。 */
fun applicable(state: OrderState, events: List<OrderEvent>): Boolean {
    var current = state
    for (event in events) {
        if (!canApply(current, event)) return false
        current = evolve(current, event)
    }
    return true
}
```

`applicable` は、イベント列を順に適用できるかを調べます。Scala 編は再帰で書きました。Kotlin 編は、`for` ループで書いています。bmc4j は、ループを展開して調べるためです。

### 3. 約束事を先に書く（Red）

まず、テストと証明を書き、`OrderDecider` の本体を `TODO()` にして、失敗を見ます。

```text
[domain-test] Tests: succeeded 24, failed 26
（OrderDecider の本体を TODO() にした状態。受注の 27 件のうち、OrderDecider を使わない 1 件だけが通る）
```

27 件のうち、26 件が落ちます。落ちない 1 件は、`Quantity.from` だけを呼ぶテストです。

### 4. 判断を書く（Green）

```kotlin
is PlaceOrder -> when (state) {
    Initial -> listOf<OrderEvent>(
        OrderPlaced(
            Order(
                command.orderId, command.customer, command.product, command.quantity,
                command.destination, command.deliveryDate, Shipping.shipDate(command.deliveryDate),
            ),
        ),
    ).right()
    else -> AlreadyPlaced(command.orderId).left()
}
```

```kotlin
is Ship -> when (state) {
    Initial -> NotPlaced(command.orderId).left()
    is Placed ->
        if (state.order.id == command.orderId) listOf<OrderEvent>(OrderShipped(command.orderId)).right()
        else OrderIdMismatch(state.order.id, command.orderId).left()
    is Shipped ->
        if (state.order.id == command.orderId) AlreadyShipped(command.orderId).left()
        else OrderIdMismatch(state.order.id, command.orderId).left()
}
```

出荷は、受注済で、識別子が一致するときだけ通ります。出荷済には `AlreadyShipped`、別の受注なら `OrderIdMismatch` を返します。適用は、次のとおりです。

```kotlin
fun evolve(state: OrderState, event: OrderEvent): OrderState {
    require(canApply(state, event)) { "適用できないイベントです" }
    return when {
        state is Initial && event is OrderPlaced -> Placed(event.order)
        state is Placed && event is OrderShipped -> Shipped(state.order)
        state is Placed && event is DeliveryDateChanged -> {
            val o = state.order
            Placed(Order(o.id, o.customer, o.product, o.quantity, o.destination, event.newDate, event.newShipDate))
        }
        else -> state
    }
}
```

> **メッセージは定数にします**。最初、`require` のメッセージを `"適用できないイベントです: $event"` と書いていました。ところが、`decide` を壊して `evolve` の事前条件が破れる証明を実行すると、反駁ではなく `UNKNOWN` が返りました。メッセージに文字列を組み立てる式が入ると、JBMC が文字列の変換を**検査エンジンの代用品**（実際の動作を調べない仮の部品）で置き換え、反例が本物と言えなくなるためです。メッセージを定数にしたら、反駁が出ました。
>
> ```text
> （誤実装 1 を、`require` のメッセージに文字列テンプレート "適用できないイベントです: $event" を使っていた版で調べたときの、bmc4j の出力の抜粋。コマンド列の証明が反駁ではなく UNKNOWN になった）
org.bmc4j.engine.BmcUndecidedError: JBMC could not decide bouquet.order.OrderProofs.INV-09 3 手までのコマンド列で OrderShipped は 1 回以下 (UNKNOWN)
  ? the refutation ran through a nondet stub of 1 method whose class IS on the classpath:
      org.cprover.CProverString.toString(long)
    The engine nondet-stubbed a method whose class IS present (not sliced away) — either
    a transient link failure, or an interface/abstract call it could not devirtualize
    to its present concrete override — so the "counterexample" rests on that havoc and
    is NOT a real refutation.
> ```
>
> 証明の対象のコードに、`$変数` を含むメッセージを書くときは、気をつけてください。

### 5. 証明で業務の約束事を言う

証明の入力になる、**値がどれも任意の受注・状態・コマンド**を、まず用意します。

```kotlin
/** 値がどれも任意（不変条件を満たす）の受注。出荷日は届け日の前日。 */
private fun symbolicOrder(): Order {
    val delivery = assumeValid { DeliveryDate(Day(anyLong())) }
    return Order(
        OrderId(anyLong()), CustomerId(anyLong()), ProductId(anyLong()),
        assumeValid { Quantity(anyLong()) }, DestinationId(anyLong()),
        delivery, Shipping.shipDate(delivery),
    )
}

/** 初期・受注済・出荷済のどれか（受注の中身は任意）。 */
private fun symbolicState(): OrderState {
    val kind = anyInt()
    assume(kind in 0..2)
    return if (kind == 0) Initial else if (kind == 1) Placed(symbolicOrder()) else Shipped(symbolicOrder())
}

/** 受付・出荷・届け日変更のどれか（値は任意）。 */
private fun symbolicCommand(): OrderCommand {
    val kind = anyInt()
    assume(kind in 0..2)
    return if (kind == 0) {
        PlaceOrder(
            OrderId(anyLong()), CustomerId(anyLong()), ProductId(anyLong()),
            assumeValid { Quantity(anyLong()) }, DestinationId(anyLong()),
            assumeValid { DeliveryDate(Day(anyLong())) },
        )
    } else if (kind == 1) {
        Ship(OrderId(anyLong()))
    } else {
        ChangeDeliveryDate(OrderId(anyLong()), assumeValid { DeliveryDate(Day(anyLong())) }, anyBoolean())
    }
}
```

`anyLong()` と `assumeValid` で、値は全部「どんな値でも」になります。ただし `Day` や `Quantity` の `require` が、入力の範囲になります。

**INV-02**：受付が通ったとき、受注はコマンドの値を 1 つずつ持ち、出荷日は届け日の前日です。

```kotlin
/** INV-02・INV-03・BR-01: 受付が通ったとき、受注はコマンドの値を 1 つずつ持ち、出荷日は届け日の前日。 */
@BmcProof
fun `INV-02 受付が通ると出荷日は届け日の前日`() {
    val state = symbolicState()
    val c = symbolicCommand()
    if (c !is PlaceOrder) return
    val result = OrderDecider.decide(state, c)
    if (result is Either.Right) {
        check(state == Initial)
        check(result.value.size == 1)
        val event = result.value[0]
        check(event is OrderPlaced)
        val o = (event as OrderPlaced).order
        check(o.product == c.product && o.quantity == c.quantity && o.destination == c.destination)
        check(o.shipDate.day.value == o.deliveryDate.day.value - 1)
    }
}
```

**INV-09（前半）**：出荷できるのは、受注済の受注だけです。

```kotlin
/** INV-09（前半）: 出荷できるのは受注済の受注だけ。 */
@BmcProof
fun `INV-09 出荷できるのは受注済だけ`() {
    val state = symbolicState()
    val result = OrderDecider.decide(state, Ship(OrderId(anyLong())))
    if (result is Either.Right) check(state is Placed)
}
```

**INV-08**：出荷済の受注には、どの届け日変更も通りません（花材が足りる場合でも）。

```kotlin
/** INV-08: 出荷済の受注には、どの届け日変更も通らない（足りる場合でも）。 */
@BmcProof
fun `INV-08 出荷済には届け日変更が通らない`() {
    val order = symbolicOrder()
    val c = ChangeDeliveryDate(OrderId(anyLong()), assumeValid { DeliveryDate(Day(anyLong())) }, anyBoolean())
    check(OrderDecider.decide(Shipped(order), c).isLeft())
}
```

**INV-11**：届け日変更が通るのは、変更後の出荷日に花材が足りる場合だけです。

```kotlin
/** INV-11: 届け日変更が通るのは、変更後の出荷日に花材が足りる場合だけ。通ったあとの出荷日は新しい届け日の前日。 */
@BmcProof
fun `INV-11 届け日変更が通るのは足りるときだけ`() {
    val state = symbolicState()
    val c = ChangeDeliveryDate(OrderId(anyLong()), assumeValid { DeliveryDate(Day(anyLong())) }, anyBoolean())
    val result = OrderDecider.decide(state, c)
    if (result is Either.Right) {
        check(c.stockEnough)
        check(result.value.size == 1)
        val event = result.value[0]
        check(event is OrderEvent.DeliveryDateChanged)
        val e = event as OrderEvent.DeliveryDateChanged
        check(e.newDate == c.newDate && e.newShipDate.day.value == e.newDate.day.value - 1)
    }
}
```

**`decide` の事後条件**：`decide` が返すイベントは、必ず、その状態に適用できます。Scala 編では `ensuring` で書いた性質です。

```kotlin
/** decide が返すイベント列は、必ず、その状態に適用できる（evolve の事前条件を満たす）。 */
@BmcProof
fun `decide が返すイベントは、適用できる`() {
    val state = symbolicState()
    val result = OrderDecider.decide(state, symbolicCommand())
    if (result is Either.Right) check(OrderDecider.applicable(state, result.value))
}
```

**INV-09（コマンドの列）**：初期状態から、任意のコマンドを 3 手まで送っても、`OrderShipped` は 1 回を超えて出ません。

```kotlin
/**
 * INV-09（履歴全体）: 初期状態から、任意のコマンドを 3 手まで送っても、OrderShipped は 1 回を超えて出ない。
 * 拒否されたコマンドは状態を変えない。手数 3 の範囲での証明で、それより長い列は性質テストで確かめる。
 */
@BmcProof(unwind = 5, timeoutSeconds = 200)
fun `INV-09 3 手までのコマンド列で OrderShipped は 1 回以下`() {
    var state: OrderState = Initial
    var shipped = 0
    for (step in 0 until 3) {
        val result = OrderDecider.decide(state, symbolicCommand())
        if (result is Either.Right) {
            for (event in result.value) {
                if (event is OrderShipped) shipped += 1
                state = OrderDecider.evolve(state, event)
            }
        }
    }
    check(shipped <= 1)
}

```

> この証明は、コマンドを**拒否されたものを含めて**数えます。Scala 編の証明は「適用できるイベント列」についてでした。ここでは「`decide` と `evolve` を実際につなげた動き」について、手数を 3 に区切って調べています。

### 6. テストで押さえる

例示テストと、長い列の性質テストが、証明の範囲の外を受け持ちます。出荷済の受注への 2 回目の出荷、受付 → 出荷 → 出荷の順です。

```kotlin
test("INV-09: 出荷済の受注は 2 回目の出荷ができない") {
    OrderDecider.decide(Shipped(orderOf(c)), Ship(id)) shouldBe AlreadyShipped(id).left()
}
```

```kotlin
test("INV-09: 受付 → 出荷 → 出荷 の順に送ると、2 回目の出荷は拒否され OrderShipped は 1 回だけ") {
    val (state, events) = runCommands(listOf(c, Ship(id), Ship(id)))
    state shouldBe Shipped(orderOf(c))
    events shouldBe listOf(OrderPlaced(orderOf(c)), OrderShipped(id))
}
```

性質テスト（`OrderPropertySpec`）は、受注 ID 1〜3、コマンドの手数 0〜10 の列で、INV-02・INV-08・INV-09・INV-11 を確かめます。決定性（同じ列を 2 回流すと、同じ結果）も確かめます。

### 予想の答え合わせ

```bash
./gradlew :domain-test:test :domain-proofs:test
```

```text
[domain-test] Tests: succeeded 50, failed 0
bmc4j: verifying proofs with JBMC (unwind=auto (cap 16), parallelism=4)
  bmc4j < OK      ShipDateProofs.INV-02 出荷日は届け日の前日() (1.4s)
  bmc4j < OK      ShipDateProofs.DeliveryDate は前日が作れない日を作らせない() (0.0s)
  bmc4j < OK      ShipDateProofs.Day は Long の最小値を作らせない() (0.0s)
  bmc4j < OK      OrderProofs.INV-09 出荷できるのは受注済だけ() (9.2s)
  bmc4j < OK      QuantityProofs.INV-03 from accepts exactly the values in range() (10.7s)
  bmc4j < OK      OrderProofs.INV-11 届け日変更が通るのは足りるときだけ() (11.5s)
  bmc4j < OK      OrderProofs.INV-09 3 手までのコマンド列で OrderShipped は 1 回以下() (16.9s)
  bmc4j < OK      OrderProofs.INV-08 出荷済には届け日変更が通らない() (9.7s)
  bmc4j < OK      OrderProofs.INV-02 受付が通ると出荷日は届け日の前日() (11.3s)
  bmc4j < OK      OrderProofs.decide が返すイベントは、適用できる() (17.4s)
  bmc4j < OK      CompositionProofs.INV-03 scale keeps the size the items and the total() (43.0s)
[domain-proofs] Tests: succeeded 11, failed 0
bmc4j: 11 proofs -> 11 verified, 0 refuted, 0 unknown (43.6s)
BUILD SUCCESSFUL in 1m 23s
```

誤実装を試した結果は、次のとおりです。出荷済に `Ship` を通す誤実装です。

```text
誤実装 1: 出荷済の受注に Ship を通す（AlreadyShipped を返さず OrderShipped を返す）
[domain-test] Tests: succeeded 41, failed 9
bmc4j: verifying proofs with JBMC (unwind=auto (cap 16), parallelism=4)
  bmc4j < REFUTED OrderProofs.INV-09 出荷できるのは受注済だけ() (10.1s)
  bmc4j < REFUTED OrderProofs.INV-09 3 手までのコマンド列で OrderShipped は 1 回以下() (17.2s)
  bmc4j < REFUTED OrderProofs.decide が返すイベントは、適用できる() (12.2s)
[domain-proofs] Tests: succeeded 8, failed 3
bmc4j: 11 proofs -> 8 verified, 3 refuted, 0 unknown (49.1s)

--- 反例（抜粋）---
org.bmc4j.engine.BmcVerificationError: JBMC refuted bouquet.order.OrderProofs.INV-09 出荷できるのは受注済だけ
    counterexample: OrderProofs_2ekind = 2L, delivery = -9205357638345293823L
      // OrderProofs_2ekind: could not express integer value as a literal — inspect the counterexample above
      // delivery: could not express integer value as a literal — inspect the counterexample above
org.bmc4j.engine.BmcVerificationError: JBMC refuted bouquet.order.OrderProofs.INV-09 3 手までのコマンド列で OrderShipped は 1 回以下
    counterexample: OrderProofs_2ekind = 0L, shipped = 0, step = 0
      // OrderProofs_2ekind: could not express integer value as a literal — inspect the counterexample above
org.bmc4j.engine.BmcVerificationError: JBMC refuted bouquet.order.OrderProofs.decide が返すイベントは、適用できる
```

| 予想 | 答え |
| :-- | :-- |
| 1 | `Left(AlreadyPlaced(id))`（`PlaceOrderSpec` の「A-11」のテスト） |
| 2 | `OrderPlaced` と `OrderShipped` の 2 つ。最後の状態は `Shipped`。2 回目の `Ship` は拒否される（`ship-sequence-test`） |
| 3 | **コンパイルは通り、実行時に `IllegalArgumentException`**。Stainless のように、呼ぶ前に止めることはない。ただし、証明の中で呼べば、反例が出る（誤実装 1 の出力） |
| 4 | **証明 3 件が反駁**（出荷できるのは受注済だけ、`decide` が返すイベントは適用できる、3 手までのコマンド列）。Kotest は 9 件が落ちる |
| 5 | **通らない**。4 手の証明は、制限時間（200 秒）で `UNKNOWN` だった。同じ実行の中で測ると、2 手が 29 秒、3 手が 72 秒で、手数が増えると急に重くなる |

もう 2 つの誤実装も試しました。結果は、次のとおりです。

```text
誤実装 2: 花材が足りるかの確認を外す（!command.stockEnough を false に置き換える）
[domain-test] Tests: succeeded 48, failed 2
bmc4j: verifying proofs with JBMC (unwind=auto (cap 16), parallelism=4)
  bmc4j < REFUTED OrderProofs.INV-11 届け日変更が通るのは足りるときだけ() (11.9s)
[domain-proofs] Tests: succeeded 10, failed 1
bmc4j: 11 proofs -> 10 verified, 1 refuted, 0 unknown (47.9s)

--- 反例（抜粋）---
org.bmc4j.engine.BmcVerificationError: JBMC refuted bouquet.order.OrderProofs.INV-11 届け日変更が通るのは足りるときだけ
    counterexample: OrderProofs_2ekind = 1L, delivery = 1L
      // OrderProofs_2ekind: could not express integer value as a literal — inspect the counterexample above
      // delivery: could not express integer value as a literal — inspect the counterexample above
```

```text
誤実装 3: 出荷済の受注にも届け日変更を通す
[domain-test] Tests: succeeded 45, failed 5
bmc4j: verifying proofs with JBMC (unwind=auto (cap 16), parallelism=4)
  bmc4j < REFUTED OrderProofs.INV-11 届け日変更が通るのは足りるときだけ() (11.5s)
  bmc4j < REFUTED OrderProofs.INV-09 3 手までのコマンド列で OrderShipped は 1 回以下() (18.7s)
  bmc4j < REFUTED OrderProofs.decide が返すイベントは、適用できる() (14.5s)
  bmc4j < REFUTED OrderProofs.INV-08 出荷済には届け日変更が通らない() (9.5s)
[domain-proofs] Tests: succeeded 7, failed 4
bmc4j: 11 proofs -> 7 verified, 4 refuted, 0 unknown (50.0s)

--- 反例（抜粋）---
org.bmc4j.engine.BmcVerificationError: JBMC refuted bouquet.order.OrderProofs.INV-11 届け日変更が通るのは足りるときだけ
    counterexample: OrderProofs_2ekind = 2L, delivery = 9184968294719549248L
      // OrderProofs_2ekind: could not express integer value as a literal — inspect the counterexample above
      // delivery: could not express integer value as a literal — inspect the counterexample above
org.bmc4j.engine.BmcVerificationError: JBMC refuted bouquet.order.OrderProofs.INV-09 3 手までのコマンド列で OrderShipped は 1 回以下
    counterexample: OrderProofs_2ekind = 0L, shipped = 0, step = 0
```

花材の確認を外すと、INV-11 の証明が反駁されます。出荷済に届け日変更を通すと、INV-08 の証明を含む 4 件が反駁されます。**どの誤実装も、証明か Kotest のどちらかが見つけました。**どちらにも見つからなかった誤実装は、この 3 つの中にはありません。ただし、これは 3 つを試しただけです。見つけられない誤りがあるかは、分かりません。

## 規則で言うと

| 項目 | bmc4j が保証すること | 保証しないこと |
| :-- | :-- | :-- |
| 遷移の性質 | 値が任意の受注・状態・コマンドで、INV-02・INV-08・INV-09（前半）・INV-11 と、`decide` の事後条件が成り立つ | `Long` の外の値は、型が作らせない（第 1 章）。数量の上限は仮定 A-K1 |
| INV-09（履歴全体） | **初期状態から 3 手まで**のコマンド列で、`OrderShipped` は 1 回以下 | 4 手以上。4 手は 200 秒で `UNKNOWN`。4〜10 手は性質テストの標本（受注 ID 1〜3）で確かめただけ |
| `evolve` | `decide` の結果は、`evolve` の事前条件を満たす | 証明の外から、適用できないイベントを渡す呼び出し。実行時の `IllegalArgumentException` になる |
| 在庫 | — | 届け日変更の `stockEnough` は、殻が渡す真偽をそのまま信じる。在庫の計算が正しいかは、第 4 章 |
| 並行 | Decider は純粋で、同時に呼ばれても状態を共有しない | 同じ受注に 2 つのコマンドが同時に来たときの、保存側の整合性。第 6〜9 章 |

**このモデルが成り立たない場面**：分割出荷（1 つの受注を 2 回に分けて出す）を認める業務です。INV-09 の「1 回」が変わり、`Shipped` を最終状態としたこのモデルは使えなくなります。

## 練習問題

1. `canApply` の `Shipped` の行を `true` に変えると、どの証明が反駁されますか。実行して確かめてください
2. 「3 手まで」の証明を「4 手まで」にして、制限時間を 600 秒に伸ばすと、結果は変わりますか。結果にかかわらず、保証される範囲はどう変わりますか
3. `OrderDecider` を `interface` にして、実装を差し替えられるようにしたいとします。Scala 編では、汎用の `trait` が `evolve` の事前条件と両立せず、具象の `object` にしました（ADR 0003）。Kotlin では、同じ問題が起きるでしょうか。起きるかどうかを、実際に試して答えてください

<details>
<summary>ヒント</summary>

1. 出荷済の受注にイベントが適用できてしまうので、`decide` の事後条件か、INV-09 の証明が関係します。筆者は、この変更を試していません
2. 筆者は、600 秒を試していません。200 秒では `UNKNOWN` でした
3. 筆者は、`interface` 版を試していません。Kotlin 編が `object` にしたのは、Scala 編と構造をそろえるためです。ここでは、Kotlin に制約があるとは言えません

</details>

## まとめ

- 状態遷移を `decide`（判断）と `evolve`（適用）に分け、純粋な関数にしました
- 遷移の性質は、値が任意の入力について証明しました。誤実装を 3 種試し、どれも証明か Kotest が見つけました
- 履歴全体の約束事（INV-09）は、**3 手までのコマンド列**について証明しました。4 手は終わらず、それより長い列は性質テストの標本です。Scala 編の帰納の証明との、大きな差です
- 証明の対象のコードでは、`require` のメッセージを定数にします

次の第 4 章では、在庫とロットを扱います。日をまたぐ状態と、足りるかの判定を、同じ Decider の形で書きます。
