# 第 3 章 Decider と状態遷移：出荷は多くて 1 回

受注は「受注済」から「出荷済」へ進みます。出荷できるのは受注済だけで、2 回出荷されてはいけません（INV-09）。この章では、状態遷移を **Decider** という形で書き、「履歴全体で出荷は多くて 1 回」を Stainless に証明させます。

## この章の地図

```plantuml
@startuml
title 受注の状態遷移（この章の範囲）

[*] --> Initial
Initial --> Placed : PlaceOrder / OrderPlaced
Placed --> Shipped : Ship / OrderShipped
Shipped --> Shipped : Ship は？
@enduml
```

| 概念 | コード |
| :-- | :-- |
| 状態・コマンド・イベント・エラー | `OrderState`・`OrderCommand`・`OrderEvent`・`OrderError` |
| 判断 | `OrderDecider.decide(state, command)` |
| 適用 | `OrderDecider.evolve(state, event)` |
| 要求 INV-09 | `OrderProperties` の補題 |

> 実装の `OrderDecider` には、届け日変更（`ChangeDeliveryDate`・`DeliveryDateChanged`）の分岐も含まれています。これは**第 6 章**で扱います。この章では読み飛ばしてください。

前提：第 1・2 章を読んでいること。

## 準備

```bash
cd apps/bouquet
sbt "domainTest/testOnly bouquet.order.PlaceOrderSpec bouquet.order.ShipOrderSpec bouquet.order.OrderPropertySpec"
```

## 予想する

答えはこの章の最後の「予想の答え合わせ」にあります。

1. 受注済の受注に `Ship` を送ると、何が返りますか
2. まだ受け付けていない（`Initial`）状態に `Ship` を送ると
3. 「受付 → 出荷 → 出荷」の順にコマンドを送ると、最終的な状態と、出たイベントはどうなりますか
4. `decide` が、**適用できないイベント**（たとえば `Initial` で `OrderShipped`）を返すように書き換えたら、Stainless はどう言うでしょう

## 考え方

### 判断と適用を分ける

- **decide**：状態とコマンドから、「何が起きたか」（イベントの列）か、拒否の理由を返す。状態は変えない
- **evolve**：状態にイベントを 1 つ適用して、次の状態を返す。業務の判断はしない

判断と適用を分けると、「判断は正しいか」と「履歴を再生すれば同じ状態になるか」を別々に確かめられます。

### evolve の事前条件

`evolve` は、**適用できるイベントだけ**を受け取ります。適用できるかどうかを `canApply` で決め、`evolve` の事前条件（`require`）にします。そして `decide` の事後条件に「返したイベントは順に適用できる」を置きます。こうすると、`decide` の結果を `evolve` に渡して良いことが、証明で保たれます。

### trait にしない理由

「Decider」を汎用の `trait` にして、各集約が実装する形も考えられます。しかし `evolve` に事前条件を足すと、Stainless は「継承したメソッドが事前条件を強めている」と拒否しました。そこで、具象の `object OrderDecider` に `decide`・`evolve` を置いています（ADR 0003）。

## プログラミング

### 1. モデル：状態・コマンド・イベント・エラー

```scala
/** 受注の状態。状態モデル：[*] → 受注済 → 出荷済。Initial は [*]（まだ受け付けていない）。 */
sealed trait OrderState
object OrderState:
  case object Initial              extends OrderState
  case class Placed(order: Order)  extends OrderState
  case class Shipped(order: Order) extends OrderState
```

```scala
case class PlaceOrder(
    orderId: OrderId,
    customer: CustomerId,
    product: ProductId,
    quantity: Quantity,
    destination: DestinationId,
    deliveryDate: DeliveryDate
) extends OrderCommand
case class Ship(orderId: OrderId) extends OrderCommand
```

```scala
case class OrderPlaced(order: Order)                                                           extends OrderEvent
case class OrderShipped(orderId: OrderId)                                                      extends OrderEvent
```

```scala
/** コマンドを拒否する理由。 */
sealed trait OrderError
object OrderError:
  case class AlreadyPlaced(orderId: OrderId)                         extends OrderError
  case class NotPlaced(orderId: OrderId)                             extends OrderError
  case class AlreadyShipped(orderId: OrderId)                        extends OrderError
  case class OrderIdMismatch(expected: OrderId, actual: OrderId)     extends OrderError
  case class InsufficientStock(orderId: OrderId, shipDate: ShipDate) extends OrderError
```

受注そのものは、1 つの商品・1 つの届け先・正の数量を持ち、出荷日が届け日の前日であることを型の不変条件にしています（第 1・2 章の組み合わせです）。

```scala
/** 受注。
  *
  * BR-01（1 受注 = 1 届け先 = 1 商品）は、product・destination が 1 つずつの型で表す。 INV-02（出荷日は届け日の前日）は型の不変条件にする。 INV-03（注文数量は正）は
  * Quantity の型の不変条件で保たれる。
  */
final case class Order(
    id: OrderId,
    customer: CustomerId,
    product: ProductId,
    quantity: Quantity,
    destination: DestinationId,
    deliveryDate: DeliveryDate,
    shipDate: ShipDate
):
  require(shipDate.day.value + 1 == deliveryDate.day.value)
```

### 2. 適用できるかの条件

```scala
/** event を state に適用できるか（evolve の事前条件）。 */
def canApply(state: OrderState, event: OrderEvent): Boolean = state match
  case Initial    => event.isInstanceOf[OrderPlaced]
  case Placed(o)  => event match
      case OrderShipped(id)                => id == o.id
      case DeliveryDateChanged(id, nd, ns) => id == o.id && ns.day.value + 1 == nd.day.value
      case _                               => false
  case Shipped(_) => false
```

`DeliveryDateChanged` の行は第 6 章で扱います。イベント列に対しては、順に適用できるかを再帰で言います。

```scala
/** events を順に適用できるか。 */
def applicable(state: OrderState, events: List[OrderEvent]): Boolean = {
  events match
    case Nil()      => true
    case Cons(h, t) => canApply(state, h) && applicable(evolve(state, h), t)
}
```

### 3. 約束事を先に書く（Red）

`decide` の事後条件は次のとおりです。

```scala
}.ensuring(res =>
  res match
    case Right(es) => applicable(state, es)
    case Left(_)   => true
)
```

この事後条件を残したまま、`PlaceOrder` の結果を `OrderPlaced` ではなく `OrderShipped` に書き換えてみます（`Initial` では `OrderShipped` は適用できません）。`sbt domain/compile` の出力は次のとおりです。

```text
-- Error: domain/src/main/scala/bouquet/order/OrderDecider.scala:51:45 
51 |      case Right(es) => applicable(state, es)
   |                        ^
   |VC 'postcondition' @ 51:25: INVALID
   |Found counter-example:
   |  command: OrderCommand -> PlaceOrder(OrderId(BigInt("2")), CustomerId(BigInt("11")), ProductId(BigInt("12")), Quantity(BigInt("1")), DestinationId(BigInt("13")), DeliveryDate(Day(BigInt("14"))))
   |  state: OrderState     -> Initial()
```

`decide` の `postcondition` が INVALID になり、反例として **`Initial` に `PlaceOrder`** という入力が示されました。

### 4. 判断を書く（Green）

`PlaceOrder` は、`Initial` のときだけ `OrderPlaced` を返します。出荷日は第 1 章の `shipDate` で求めます。

```scala
case c: PlaceOrder         => state match
    case Initial => Right(
        List[OrderEvent](
          OrderPlaced(
            Order(
              c.orderId,
              c.customer,
              c.product,
              c.quantity,
              c.destination,
              c.deliveryDate,
              Shipping.shipDate(c.deliveryDate)
            )
          )
        )
      )
    case _       => Left(AlreadyPlaced(c.orderId))
```

`Ship` は、受注済のときだけ `OrderShipped` を返し、受付前は `NotPlaced`、出荷済は `AlreadyShipped`、別の受注の ID なら `OrderIdMismatch` を返します。

```scala
case Ship(id)              => state match
    case Initial    => Left(NotPlaced(id))
    case Placed(o)  =>
      if o.id == id then Right(List[OrderEvent](OrderShipped(id)))
      else Left(OrderIdMismatch(o.id, id))
    case Shipped(o) => if o.id == id then Left(AlreadyShipped(id)) else Left(OrderIdMismatch(o.id, id))
```

`evolve` は、適用できるイベントだけを受け取り、次の状態を返します。

```scala
def evolve(state: OrderState, event: OrderEvent): OrderState = {
  require(canApply(state, event))
  (state, event) match
    case (Initial, OrderPlaced(o))                   => Placed(o)
    case (Placed(o), OrderShipped(_))                => Shipped(o)
    case (Placed(o), DeliveryDateChanged(_, nd, ns)) =>
      Placed(Order(o.id, o.customer, o.product, o.quantity, o.destination, nd, ns))
    case _                                           => state
```

### 5. 補題で業務の約束事を言う

「出荷できるのは受注済だけ」（INV-09 の前半）は、`decide` の結果についての補題です。

```scala
/** INV-09（前半）：出荷できるのは受注済の受注だけである。 */
def onlyPlacedCanShip(state: OrderState, id: OrderId): Boolean = {
  OrderDecider.decide(state, Ship(id)) match
    case Right(_) => state match
        case Placed(_) => true
        case _         => false
    case Left(_)  => true
}.holds
```

「出荷した直後に、もう一度 `Ship` は通らない」（1 手分）。

```scala
/** INV-09（後半の 1 手分）：出荷した直後の状態に、もう一度 Ship は通らない。 */
def noReshipRightAfterShip(order: Order): Boolean = {
  OrderDecider.decide(Placed(order), Ship(order.id)) match
    case Right(es) => OrderDecider.applicable(Placed(order), es) &&
      OrderDecider.decide(OrderDecider.replay(Placed(order), es), Ship(order.id)).isLeft
    case Left(_)   => true
}.holds
```

そして、**履歴全体**で「出荷は多くて 1 回」を言います。イベント列の中の `OrderShipped` の個数を数える関数と、状態ごとの上限（初期と受注済は 1、出荷済は 0）を用意します。

```scala
def shippedCount(events: List[OrderEvent]): BigInt = {
  events match
    case Nil()                    => BigInt(0)
    case Cons(OrderShipped(_), t) => BigInt(1) + shippedCount(t)
    case Cons(_, t)               => shippedCount(t)
}.ensuring(_ >= 0)

/** 状態から先に出荷されうる回数の上限。 */
def shipBudget(state: OrderState): BigInt = state match
  case Initial    => BigInt(1)
  case Placed(_)  => BigInt(1)
  case Shipped(_) => BigInt(0)
```

補題は、イベント列の構造（空か、先頭と残りか）に沿った再帰で書きます。再帰呼び出しが「残りのイベント列でも成り立つ」ことを与え、Stainless はそれを使って全体を証明します。

```scala
/** INV-09（履歴全体）：適用できるイベント列の中の OrderShipped は、状態に応じた上限（初期・受注済は 1、出荷済は 0）を超えない。 */
def shippedAtMostOnce(state: OrderState, events: List[OrderEvent]): Boolean = {
  require(OrderDecider.applicable(state, events))
  events match
    case Nil()      => true
    case Cons(h, t) => shippedAtMostOnce(OrderDecider.evolve(state, h), t)
  shippedCount(events) <= shipBudget(state)
}.holds
```

`.holds` は「この関数が常に真を返すことを証明せよ」という指示です。

### 6. テストで押さえる

2 回目の出荷が拒否されること、そして受付 → 出荷 → 出荷 の順に送ったときの結果を、例で確かめます。

```scala
test("INV-09: 出荷済の受注は 2 回目の出荷ができない") {
  assert(OrderDecider.decide(Shipped(orderOf(c)), Ship(id)) == Left(AlreadyShipped(id)))
}
```

```scala
test("INV-09: 受付 → 出荷 → 出荷 の順に送ると、2 回目の出荷は拒否され OrderShipped は 1 回だけ") {
  val (state, events) = runCommands(Seq(c, Ship(id), Ship(id)))
  assert(state == Shipped(orderOf(c)))
  assert(events == Seq(OrderPlaced(orderOf(c)), OrderShipped(id)))
}
```

### 予想の答え合わせ

次を実行します。

```bash
sbt "domainTest/testOnly bouquet.order.PlaceOrderSpec bouquet.order.ShipOrderSpec bouquet.order.OrderPropertySpec"
```

```text
PlaceOrderSpec:
- INV-02: 初期状態の PlaceOrder は OrderPlaced を返し、出荷日は届け日の前日になる
- BR-01: 受注は商品・届け先を 1 つずつ持つ（コマンドの値がそのまま入る）
- evolve: 初期状態に OrderPlaced を適用すると受注済になる
- A-11: すでに受け付けた受注に同じ PlaceOrder を送ると AlreadyPlaced
- A-11: 出荷済の受注に PlaceOrder を送っても AlreadyPlaced
- INV-03: 数量 0・負の数は Quantity.from が Left なので PlaceOrder を作れない
ShipOrderSpec:
- INV-09: 受注済の受注は出荷できる
- INV-09: まだ受け付けていない受注は出荷できない
- INV-09: 出荷済の受注は 2 回目の出荷ができない
- INV-09: 別の受注の Ship は OrderIdMismatch
- evolve: 受注済に OrderShipped を適用すると出荷済になる
- INV-09: 受付 → 出荷 → 出荷 の順に送ると、2 回目の出荷は拒否され OrderShipped は 1 回だけ
OrderPropertySpec:
- INV-09: 任意のコマンド列で、OrderShipped は 1 回を超えて出ない
- INV-09: OrderShipped が出るなら、その前に同じ受注の OrderPlaced が出ている
- INV-02・INV-03・BR-01: 受付が通ったとき、出荷日は届け日の前日で、数量は正で、コマンドの値を 1 つずつ持つ
- 決定性: 同じコマンド列を 2 回流すと同じ状態・同じイベントになる（INV-13 の予行）
- INV-08: 任意のコマンド列で、OrderShipped の後に同じ受注の DeliveryDateChanged は出ない
- INV-02: 届け日変更を含む任意のコマンド列で、状態の受注の出荷日は届け日の前日のまま
- INV-11: 花材が足りないコマンドだけを送ると、DeliveryDateChanged は 1 つも出ない
Tests: succeeded 19, failed 0, canceled 0, ignored 0, pending 0
```

`OrderPropertySpec` の最後の 3 件（INV-08・INV-02・INV-11）は届け日変更を含み、第 6 章で扱います。

| 予想 | 答え |
| :-- | :-- |
| 1 | `Right(List(OrderShipped(id)))`（「受注済の受注は出荷できる」） |
| 2 | `Left(NotPlaced(id))`（「まだ受け付けていない受注は出荷できない」） |
| 3 | 最終的な状態は `Shipped`、イベントは `OrderPlaced` と `OrderShipped` の 2 つで、`OrderShipped` は 1 回だけ。2 回目の `Ship` は拒否される（「受付 → 出荷 → 出荷」のテスト） |
| 4 | `decide` の `postcondition` が INVALID。反例は `Initial` に `PlaceOrder` を送る入力 |

## 規則で言うと

| 項目 | 保証すること | 保証しないこと |
| :-- | :-- | :-- |
| 遷移の規則 | 出荷できるのは受注済だけ。`decide` が返すイベントは、順に適用できる | `decide` を呼ぶ側が、ほかの受注の状態を渡してしまう誤り |
| 履歴全体 | 適用できるイベント列の `OrderShipped` は、状態ごとの上限以下（多くて 1 回） | **並行して**同じ受注に出荷が走る場合。2 つの判断が同時に同じ状態を読めば、それぞれ出荷してしまいうる。第 8 章の SPIN は、出荷と届け日変更の競合を調べますが、出荷どうしの並行は調べていません。第 9 章の `application` のテストには、1 通りの競合の起こり方で、出荷が 1 回になることを確かめる例があります（インメモリのストアの範囲） |
| 在庫 | — | 出荷に必要な在庫があること。受注の Decider は在庫を見ない（第 4 章以降） |
| 永続化 | — | イベントの保存と復元（インメモリのストアまで）。第 9 章 |

**このモデルが成り立たない場面**：受注の Decider は「状態を引数に受け取り、イベントを返す純粋な関数」です。同じ状態を 2 人が同時に読んで判断すると、どちらも「受注済だから出荷できる」と判断します。証明が保証するのは、**1 つの状態のうえでの正しさ**までです。

## 練習問題

1. `canApply` の `Placed` 分岐の `OrderShipped(id) => id == o.id` を `true` に変えると、Stainless は何と言いますか。実行して確かめてください
2. `shipBudget` の `Shipped` の上限を 0 から 1 に変えると、補題 `shippedAtMostOnce` はどうなりますか。実行して確かめ、「出荷済から先に出荷できる回数」の意味から理由を説明してください
3. 「出荷済の受注は、キャンセルできる」という新しいコマンドを足すとき、`canApply`・`decide`・補題のどこを変える必要がありますか。変えないものは何ですか

<details>
<summary>ヒント</summary>

1. 筆者が測ったところ、Stainless は **428 件すべて Valid のまま**で、`domainTest` のテストも、全件成功しました（測ったときは 96 件。いまは 1 件増えています）。何も気づきません。`evolve` は別の受注のイベントを受け取れてしまいますが、この照合（`canApply` の ID の比較）を使う約束も、守るテストも、いまはありません。「Valid のままなのは、なぜか」が、この問いの答えです
2. 筆者が測ったところ、これも **428 件すべて Valid のまま**で、テストも全件成功しました（測ったときは 96 件）。補題は「出荷の回数は上限以下」なので、上限を緩めると、**約束が弱くなるだけ**で、成り立ちます。上限は「先に出荷されうる回数」で、出荷済の状態から、あと出荷できる回数は 0 です。1 にしても気づけないことが、約束の強さを自分で確かめる必要がある理由です
3. 要件定義の未確定事項 3（キャンセル）は、現状維持（キャンセルなし）にしてあります（ADR 0007）。変えると何が成り立たなくなるかも考えてください

</details>

## まとめ

- 受注の状態遷移を、`decide`（判断）と `evolve`（適用）に分け、`evolve` の事前条件を `canApply` にしました
- `decide` が適用できないイベントを返せば、Stainless が INVALID にします
- 履歴全体で「出荷は多くて 1 回」を、再帰の補題で証明しました。ただし並行する出荷は、この証明の外です

次の第 4 章では、在庫とロットを扱います。ここで初めて、**証明が終わらない**場面に出会います。補題を分けて、Stainless を助けます。
