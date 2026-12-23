# 第 4 章 在庫とロット：数は減らない、使えないロットは触らない

花の在庫は、入荷のたびに別のロット（同じ入荷で入ったひとまとまり）になります。ロットには品質維持期限があり、期限を過ぎた花は出荷に使えません。この章では、在庫について次の 4 つを守らせます。

| 要求 | 内容 |
| :-- | :-- |
| INV-01 | ロットの数量（利用可能・引当済）は負にならず、入荷日は品質維持期限を超えない |
| INV-06 | 出荷日に使えないロットは、引当で一切変わらない |
| INV-07 | 引当しても、ロットの総量（利用可能 + 引当済）は変わらない |
| INV-12 | 任意の日の予定在庫は、現在の在庫 + 入荷予定 − 出庫予定 − 廃棄予定で決まる |

そしてこの章で、**証明が終わらない**場面に出会います。終わらない証明を、補題に分けて終わらせるところまでを体験します。

## この章の地図

```plantuml
@startuml
title 在庫の考え方（この章の範囲）

state "ロット" as lot {
  state "利用可能 (available)" as a
  state "引当済 (reserved)" as r
  a --> r : 引当
  r --> a : 解放（第 6 章）
}

r --> [*] : 消費（出荷）

note bottom of lot
  期限を過ぎたロットは
  引当の対象から外す（INV-06）
end note
@enduml
```

| 概念 | コード |
| :-- | :-- |
| ロット | `Lot`（`require` が INV-01） |
| 出荷日に使えるか | `Allocation.usableOn`（INV-06） |
| ロットの総量 | `Allocation.totalOf`（INV-07） |
| 引当の 1 手 | `Allocation.reserve` |
| 予定在庫 | `Projection.projectedStock`（INV-12） |

> 在庫の Decider（`decide`・`evolve`）は、第 3 章と同じ型（コマンド → イベント → 状態）ですが、`evolve` は事前条件を持たない**全域関数**です（ADR 0004。適用できないイベントは、状態を変えません）。`decide` が出したイベントを `evolve` すると状態に正しく反映されること（引当は `allocate` の結果と一致、解放は引当前に戻る）は、Stainless では証明せず、ScalaCheck の性質で確かめています。この章は「数が減らない」ことと「予定在庫の式」に絞り、`decide` の詳細、複数の単品にまたがる引当、履歴の再生による復元（INV-13）は扱いません。

前提：第 1〜3 章を読んでいること。

## 準備

```bash
cd apps/bouquet
sbt "domainTest/testOnly bouquet.inventory.AllocateSpec bouquet.inventory.ProjectionPropertySpec"
```

`Tests: succeeded 13` と出れば準備完了です。

## 予想する

答えはこの章の最後の「予想の答え合わせ」にあります。

1. ロット A（利用可能 5、期限 110）とロット B（利用可能 5、期限 120）があります。出荷日 100 に 3 個を引き当てると、どのロットから引かれますか
2. 出荷日がちょうど品質維持期限の日のロットは、使えますか。期限の翌日は
3. 引当の前後で、ロットの総量（利用可能 + 引当済）は変わりますか
4. 「1 日進めたときの予定在庫の増分」を、補題を使わず、1 つの事後条件に書いて Stainless に渡すと、どうなるでしょう
5. 予定在庫は、負になることがありますか

## 考え方

### 利用可能と引当済に分ける

ロットの数量を **利用可能（available）** と **引当済（reserved）** の 2 つに分けます。引当は、利用可能から引当済へ数量を**移す**操作です。移すだけなので、2 つの合計（総量）は変わりません。これが INV-07 です。

### 使えるかどうかは、日付で決まる

ロットは、入荷日以降、品質維持期限の日までのあいだ使えます。使えないロットは、引当が見向きもしません（INV-06）。

### 証明が終わらないとき

Stainless は、事後条件を Z3 に渡して証明します。式が大きくなったり、再帰関数の性質をいくつも同時に言おうとしたりすると、Z3 が答えを出せないまま止まらなくなることがあります。そのときは、性質を小さな**補題**に分け、1 つずつ証明して、順に呼びます。第 3 章で再帰の補題を書いた形の続きです。

## プログラミング

### 1. ロット：数量は負にならない（INV-01）

```scala
/** ロット：同じ入荷で入った単品の数量のまとまり。
  *
  * INV-01: 数量（利用可能・引当済）は負にならない。入荷日は品質維持期限を超えない。
  */
final case class Lot(id: LotId, item: ItemId, available: BigInt, reserved: BigInt, arrivedOn: Day, expiresOn: Day):
  require(available >= 0 && reserved >= 0 && arrivedOn.value <= expiresOn.value)
```

第 2 章の `Quantity` と同じく、不変条件を `require` に書きます。`Lot(..., available = -1, ...)` のような値は、そもそも作れません。

### 2. 出荷日に使えるか（INV-06）

```scala
/** 出荷日に使えるロットか（INV-06）。入荷済で、品質維持期限を過ぎていない。 */
def usableOn(lot: Lot, shipDate: Day): Boolean =
  lot.arrivedOn.value <= shipDate.value && shipDate.value <= lot.expiresOn.value
```

境界は両端を含みます。出荷日が品質維持期限と同じ日なら使え、翌日は使えません（仮定 A-13）。

### 3. 総量を数える（INV-07）

```scala
/** ロットの総量（利用可能 + 引当済）の合計。INV-07 の対象。 */
def totalOf(lots: List[Lot]): BigInt = {
  lots match
    case Nil()      => BigInt(0)
    case Cons(l, t) => l.available + l.reserved + totalOf(t)
}.ensuring(_ >= 0)
```

### 4. 引当の 1 手と、その約束事

`reserve` は、指定されたロットの利用可能から引当済へ、数量を移します。事後条件に、総量・件数・使えないロットの 3 つを書いています。

```scala
/** pick の分を、該当ロット（出荷日に使えるもの）の利用可能から引当済へ移す。足りなければ利用可能の範囲で移す（全域関数）。 */
def reserve(lots: List[Lot], pick: Pick, shipDate: Day): List[Lot] = {
  lots match
    case Nil()      => Nil[Lot]()
    case Cons(l, t) =>
      if l.id == pick.lot && usableOn(l, shipDate) then
        val take = if pick.quantity.value <= l.available then pick.quantity.value else l.available
        Cons(Lot(l.id, l.item, l.available - take, l.reserved + take, l.arrivedOn, l.expiresOn), t)
      else Cons(l, reserve(t, pick, shipDate))
}.ensuring(res =>
  totalOf(res) == totalOf(lots) && res.size == lots.size && unusable(res, shipDate) == unusable(lots, shipDate)
)
```

足りないときは、利用可能の範囲で移します（全域関数にするため。ADR 0004）。この事後条件が、そのまま INV-06 と INV-07 の証明です。`bouquet.json` の記録では、プロジェクト全体が Stainless で 428 件すべて Valid です。

### 5. イベントを適用しても総量は変わらない

在庫の Decider の `evolve` は、引当のイベント `StockAllocated` を受けると `reserve` を順に呼びます。「どんな引当のイベントを適用しても総量は変わらない」を、補題にしました。

```scala
/** INV-07：引当のイベントを適用しても、ロットの総量（利用可能 + 引当済）は変わらない。件数も変わらない。 */
def allocationKeepsTotal(stock: Stock, orderId: bouquet.order.OrderId, shipDate: Day, picks: List[Pick]): Boolean = {
  val after = InventoryDecider.evolve(stock, StockAllocated(orderId, shipDate, picks))
  totalOf(after.lots) == totalOf(stock.lots) && after.lots.size == stock.lots.size
}.holds
```

> `.holds` は、このバージョンの Stainless では非推奨の警告が出ます（`Unit` を返す補題に `.ensuring(_ => ...)` と書く形が推奨されています）。動作と証明には影響しないので、この連載の補題は `.holds` のままにしてあります。

### 6. 予定在庫の式（INV-12）

予定在庫は保存せず、現在の在庫・入荷予定・出庫予定から求めます。まず入荷予定の累計です。

```scala
/** day 以前に入荷予定日が来る数量。 */
def plannedIn(incoming: List[Incoming], day: Day): BigInt = {
  incoming match
    case Nil()      => BigInt(0)
    case Cons(i, t) => (if i.day.value <= day.value then i.quantity.value else BigInt(0)) + plannedIn(t, day)
}.ensuring(_ >= 0)
```

出庫予定 `plannedOut`、廃棄予定 `plannedExpiry` も同じ形です。予定在庫は、この 3 つと現在の総量で決まります。

```scala
/** 任意の日の予定在庫 = 現在の在庫 + 入荷予定 − 出庫予定 − 廃棄予定（INV-12）。負になりうる（A-19）。 */
def projectedStock(stock: Stock, incoming: List[Incoming], outgoing: List[Outgoing], day: Day): BigInt =
  Allocation.totalOf(stock.lots) + plannedIn(incoming, day) - plannedOut(outgoing, day) - plannedExpiry(
    stock.lots,
    day
  )
```

結果は負になりえます（A-19）。「在庫が足りなくなる日」を見つけるための値だからです。

### 7. 終わらない証明（Red）

次に、「1 日進めると、予定在庫がその日の入荷・出庫・廃棄の分だけ増減する」という漸化式を証明します。補題を呼ばず、事後条件 1 つにまとめて書くと、次のようになります。

```scala
package bouquet.inventory

import stainless.collection.*
import stainless.lang.*

import bouquet.order.Day

object Scratch2:

  /** 補題を呼ばずに、漸化式を 1 つの事後条件にまとめて書いた。 */
  def projectionStepNoLemma(stock: Stock, incoming: List[Incoming], outgoing: List[Outgoing], day: Day): Unit = {
    ()
  }.ensuring(_ =>
    Projection.projectedStock(stock, incoming, outgoing, Day(day.value + 1)) ==
      Projection.projectedStock(stock, incoming, outgoing, day) + Projection.arrivingOn(incoming, Day(day.value + 1)) -
      Projection.leavingOn(outgoing, Day(day.value + 1)) - Projection.expiringAfter(stock.lots, Day(day.value + 1))
  )
```

これを `domain` に足して、600 秒の制限をつけて実行しました。

```text
$ timeout 600 sbt -Dsbt.override.build.repos=true domain/compile
（補題を呼ばず、漸化式を 1 つの事後条件に書いた関数を 1 つ足して実行）
結果: 600 秒で打ち切り（終了コード 124）。Valid も Invalid も出力されなかった
最後に表示された進捗: Verified: 172 / 429
（足した関数がなければ全体は 428 件。429 件目がこの関数の検証条件）
```

Valid とも Invalid とも言わず、**600 秒たっても終わりませんでした**。式が間違っているわけではありません（次の Green で同じ式が Valid になります）。3 つの再帰関数（`plannedIn`・`plannedOut`・`plannedExpiry`）の性質を、一度に Z3 に考えさせたのが重すぎたのです。

> 終わらない証明は、失敗ではなく**「この書き方では助けが足りない」というお知らせ**です。反例が出ないので、間違いなのか重いだけなのかは、見た目では分かりません。だから、小さく分けて 1 つずつ確かめます。

### 8. 補題に分ける（Green）

入荷予定の累計について、「1 日進めると、その日の入荷の分だけ増える」という補題を、リストの構造に沿った再帰で書きます。

```scala
/** 帰納の補題：入荷予定の累計は、1 日進めるとその日の入荷の分だけ増える。 */
def plannedInStep(incoming: List[Incoming], day: Day): Boolean = {
  incoming match
    case Nil()      => true
    case Cons(_, t) => plannedInStep(t, day)
}.ensuring(_ =>
  plannedIn(incoming, Day(day.value + 1)) == plannedIn(incoming, day) + arrivingOn(incoming, Day(day.value + 1))
)
```

出庫予定・廃棄予定にも、同じ形の補題（`plannedOutStep`・`plannedExpiryStep`）があります。そして、`Unit` を返す補題から 3 つを順に呼びます。

```scala
/** 1 日進めたときの増分（INV-12 の漸化式）。day の予定在庫 + その日の入荷 − 出庫 − 廃棄 = 翌日の予定在庫。 */
def projectionStep(stock: Stock, incoming: List[Incoming], outgoing: List[Outgoing], day: Day): Unit = {
  plannedInStep(incoming, day)
  plannedOutStep(outgoing, day)
  plannedExpiryStep(stock.lots, day)
  ()
}.ensuring(_ =>
  projectedStock(stock, incoming, outgoing, Day(day.value + 1)) ==
    projectedStock(stock, incoming, outgoing, day) + arrivingOn(incoming, Day(day.value + 1)) -
    leavingOn(outgoing, Day(day.value + 1)) - expiringAfter(stock.lots, Day(day.value + 1))
)
```

呼んだ補題の結論が、Z3 にとっての「既知の事実」になります。これで、先ほど終わらなかった式が Valid になります（記録では全 428 件が Valid）。

### 9. テストで押さえる

Stainless が証明するのは、1 手ごとの性質と、漸化式です。「どのロットから使うか」という選び方（期限の近い順）や、日ごとの畳み込みとの一致は、テストで確かめます。

```scala
test("INV-07: 引当は期限の近いロットから先に使う（FEFO）") {
  val s = stock(lot(1, 5, 120), lot(2, 5, 110))
  InventoryDecider.decide(s, allocate(1, 100, 3)) match
    case Right(es) => assert(picksOf(es) == Seq((2, 3)))
    case Left(e)   => fail(e.toString)
}
```

```scala
test("INV-06（A-13）: 出荷日が品質維持期限と同じ日のロットは使える") {
  val s = stock(lot(1, 5, 100))
  assert(picksOf(InventoryDecider.decide(s, allocate(1, 100, 5)).toOption.get) == Seq((1, 5)))
  assert(InventoryDecider.decide(
    s,
    allocate(1, 101, 1)
  ) == Left(InsufficientStock(OrderId(BigInt(1)), Day(BigInt(101)), BigInt(1))))
}
```

### 予想の答え合わせ

次を実行します。

```bash
sbt "domainTest/testOnly bouquet.inventory.AllocateSpec bouquet.inventory.ProjectionPropertySpec"
```

```text
AllocateSpec:
- INV-07: 引当は期限の近いロットから先に使う（FEFO）
- INV-07: 1 つのロットで足りなければ、次のロットへまたがって引き当てる
- INV-06: 品質維持期限を過ぎたロットは引き当てない
- INV-06（A-13）: 出荷日が品質維持期限と同じ日のロットは使える
- INV-06（A-17）: 出荷日より後に入荷したロットは使わない
- A-16: 足りないときは InsufficientStock で不足数量を返し、何も引かない
- INV-07: evolve は利用可能から引当済へ移し、総量は変わらない
- INV-01: 入荷日が品質維持期限より後のロットは作れない（期限の日と同じ日は作れる）
- 入荷：同じ LotId を 2 回入荷すると DuplicateLot
- 入荷：LotReceived でロットが加わり、期限の昇順に並ぶ
ProjectionPropertySpec:
- INV-12: 任意の日の予定在庫は、日ごとの畳み込みと一致する
- A-19: 予定在庫は負になりうる（非負を要求しない）
- A-20: 廃棄予定は期限の翌日から数え、引当済は含めない
Tests: succeeded 13, failed 0, canceled 0, ignored 0, pending 0
```

| 予想 | 答え |
| :-- | :-- |
| 1 | ロット B ではなく **ロット A**（期限の近い順に使う）。出力の 1 つ目のテストが確かめています |
| 2 | 期限の日は**使える**、翌日は**使えない**（「出荷日が品質維持期限と同じ日のロットは使える」のテスト） |
| 3 | **変わらない**（引当は利用可能から引当済へ移すだけ。「evolve は利用可能から引当済へ移し、総量は変わらない」のテスト） |
| 4 | **終わらない**。600 秒たっても Valid も Invalid も出ませんでした（前の節の出力） |
| 5 | **負になりうる**（「予定在庫は負になりうる」のテスト） |

## 規則で言うと

| 項目 | 保証すること | 保証しないこと |
| :-- | :-- | :-- |
| INV-01 | `Lot` はどの作り方でも、数量が負でなく入荷日が期限以下 | 入荷した数量が現実の数と合っていること |
| INV-06・07 | 1 手の引当で、使えないロットは変わらず、総量も変わらない | 「期限の近いロットから使う」順序。**証明せず**、ScalaCheck で確かめている（ADR 0004） |
| INV-12 | 予定在庫の漸化式（1 日進めたときの増分） | 0 日目の値と、日ごとの畳み込みとの一致。これも ScalaCheck |
| 並行 | — | 2 つの引当が同時に同じロットを読む場合。第 9 章（楽観的排他） |

**このモデルが成り立たない場面**：ここでの「ロット」は、数量と日付だけの数学的な値です。実際の花は、入荷から出荷までに傷み、数も数え間違えます。モデルの上で総量が保たれても、倉庫の棚の数が保たれるとは限りません。棚卸しの結果をどう取り込むかは、このモデルの外の問題です。

**ADR 0004 との食い違い**：ADR 0004 には、「期限の昇順を前提にした `insertSorted` の証明が 5 分以上終わらず打ち切った」と記録されています。この章を書くために同じ種類の関数（`sortedByExpiry` を述語にして `insertSorted` が昇順と件数を保つ）を書いて試したところ、結果は次のとおり、**37 秒で Valid** でした。

```text
$ sbt -Dsbt.override.build.repos=true domain/compile
（期限の昇順 sortedByExpiry を述語にして、insertSorted が昇順と件数を保つことを事後条件にした）
結果: 37 秒で完了。Stainless の合計は 437 件すべて Valid（invalid 0、unknown 0）
```

ADR を書いたときの関数の書き方は残っておらず、同じ書き方での再現はできていません。そのため、この章の「終わらない証明」の実例には、ADR の記録ではなく、今回実際に 600 秒で打ち切った漸化式を使いました。この食い違いは、ADR 0004 に注記（2026-12-22）として書き足しました。決定は変えていません。

## 練習問題

1. `Lot` の `require` から `arrivedOn.value <= expiresOn.value` を消して、`sbt domain/compile "domainTest/testOnly bouquet.inventory.AllocateSpec"` を実行してください。Stainless とテストは、それぞれ何と言いますか。その結果から、INV-01 のこの部分は何によって守られていると言えますか
2. `usableOn` の `shipDate.value <= lot.expiresOn.value` を `<` に変えると、Stainless とテストはそれぞれ何と言いますか
3. `reserve` の事後条件から `res.size == lots.size` を消して、`domain/compile` を実行してください。どうなりますか（制限時間をつけて実行してください）

<details>
<summary>ヒント</summary>

1. 筆者の環境では、条件を**消した**ときも、Stainless は 428 件すべて Valid のままでした。この条件を使う証明がないためです。条件を残したまま、`Lot` を作る側の計算（入荷日から期限を出す式）を誤れば、型の不変条件が破られるので、Stainless は INVALID にします（全体レビューで確かめられました）。見つけられないのは、条件そのものを消したときです。一方、テストは 1 件落ちました（下の出力）。この連載を書いている途中で、**この条件を守るテストがない**ことに気づき、あとから「入荷日が期限より後のロットは作れない」テストを足したものです。型の不変条件は、書いてあるだけでは守られているとは言えません。足したテストの手順は、条件を消して落ちること（Red）を確かめてから、戻して通ること（Green）を確かめる順でした

```text
（Lot の require から「入荷日 ≦ 品質維持期限」を消して、新しいテストを実行）
- INV-01: 入荷日が品質維持期限より後のロットは作れない（期限の日と同じ日は作れる） *** FAILED ***
Tests: succeeded 9, failed 1, canceled 0, ignored 0, pending 0
（条件を戻すと）
Tests: succeeded 10, failed 0, canceled 0, ignored 0, pending 0
```
2. 筆者の環境では、Stainless は 428 件 Valid のまま、テストは「出荷日が品質維持期限と同じ日のロットは使える」の 1 件だけが落ちました。証明は、定義と事後条件が同じ `usableOn` を使うので整合します。定義そのものが正しいかは、境界のテストが見ています
3. 筆者の環境では、280 秒の制限で終わりませんでした（Invalid の反例が出る形ではなく、第 7 節と同じ「終わらない」でした）。`reservePicks` の事後条件にも件数があり、`reserve` の件数に頼っています

</details>

## まとめ

- ロットを利用可能と引当済に分け、引当は「移すだけ」にして、総量が変わらないことを事後条件で証明しました
- 使えないロットが変わらないことも、同じ事後条件で証明しました
- 補題を呼ばずに漸化式を 1 つにまとめると、600 秒たっても終わりませんでした。性質ごとに補題を分けて呼ぶと、全 428 件が Valid になりました
- 「期限の近い順に使う」は証明せず、テストで確かめました。その食い違い（37 秒で Valid）は、ADR 0004 に注記しました。決定は変えていません

次の第 5 章では、発注を扱います。「最小の発注単位の倍数でしか発注できない」「リードタイムに間に合わない発注は受け付けない」を、第 1 章と同じ **反例で気づく** 形で確かめます。
