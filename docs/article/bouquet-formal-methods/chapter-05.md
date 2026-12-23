# 第 5 章 発注と購入単位：倍数でなければ発注できない

花は、仕入れ先が決めた**購入単位**（たとえば 10 本ずつ）でしか買えません。また、発注してから届くまでには**リードタイム**（たとえば 2 日）がかかります。この章では、発注について次の 2 つを守らせます。

| 要求 | 内容 |
| :-- | :-- |
| INV-04 | 発注数量は、購入単位の倍数 |
| INV-05 | 入荷予定日は、発注日 + リードタイム以降 |

第 2 章の「作れない値」の考え方を、発注に広げます。そして、**Stainless が Valid と言っても、境界の間違いは見つからない場面**を、実際に確かめます。

## この章の地図

```plantuml
@startuml
title 発注の状態（この章の範囲）

[*] --> Ordered : PlaceOrder / OrderPlaced\n（INV-04・05 を満たすときだけ）
Ordered --> Received : RegisterArrival / ArrivalRegistered
Received --> Received : RegisterArrival は？
@enduml
```

| 概念 | コード |
| :-- | :-- |
| 発注 | `PurchaseOrder`（`require` が INV-04・05） |
| 倍数か | `PurchaseDecider.isMultiple` |
| リードタイムに間に合うか | `PurchaseDecider.meetsLeadTime` |
| 発注の検査 | `PurchaseDecider.placeOrder` |

> 入荷の登録（`RegisterArrival`）と在庫への接続は実装に含まれていますが、この章では扱いません。

前提：第 1〜4 章を読んでいること。

## 準備

```bash
cd apps/bouquet
sbt "domainTest/testOnly bouquet.purchase.PurchaseOrderSpec bouquet.purchase.PurchasePropertySpec"
```

`Tests: succeeded 19` と出れば準備完了です。

## 予想する

答えはこの章の最後の「予想の答え合わせ」にあります。

1. 購入単位 10 の単品に、25 を発注すると、どうなりますか
2. 購入単位 10 の単品に、ちょうど 10 を発注すると
3. リードタイム 2 日の単品を、5 日目に発注します。入荷予定日が 6 日目だと、7 日目だと
4. `placeOrder` から購入単位の検査を外すと、Stainless は何と言うでしょう
5. リードタイムの判定を「以降」から「より後」に変えてしまうと、Stainless とテストは、それぞれどう言うでしょう

## 考え方

### 発注に、その時点の条件を持たせる

購入単位とリードタイムは、あとで変わるかもしれません。そこで、発注には**発注した時点の購入単位とリードタイム**を持たせます。すると、INV-04・05 は発注の値だけで言えて、型の不変条件（`require`）で守れます（ADR 0005）。

### 検査は、足りなければ拒否、足りれば必ず受理

`placeOrder` は、2 つの条件を順に調べます。事後条件は「**両方を満たすときだけ受理し、満たすなら必ず受理する**」です。後半の「必ず受理する」は、過剰に拒否しないための約束です。

## プログラミング

### 1. 発注：不変条件を型に持たせる

```scala
/** 発注。
  *
  * INV-04: 数量は購入単位の倍数（Quantity が正なので、正の倍数）。
  * INV-05: 入荷予定日は発注日 + リードタイム以降。
  * 発注時点の購入単位とリードタイムを持つので、不変条件は型の `require` で守る（ADR 0005）。
  */
final case class PurchaseOrder(
    id: PurchaseOrderId,
    item: ItemId,
    supplier: SupplierId,
    quantity: Quantity,
    unit: PurchaseUnit,
    leadTime: LeadTimeDays,
    orderedOn: Day,
    expectedOn: Day,
    status: PurchaseStatus
):
  require(quantity.value % unit.value == 0 && expectedOn.value >= orderedOn.value + leadTime.value)
```

第 2 章の `Quantity` や第 4 章の `Lot` と同じ手です。購入単位の倍数でない発注や、リードタイムに間に合わない発注は、そもそも作れません。

### 2. 2 つの条件

```scala
/** INV-04: 数量は購入単位の倍数。 */
def isMultiple(quantity: Quantity, unit: PurchaseUnit): Boolean = quantity.value % unit.value == 0
```

```scala
/** INV-05: 入荷予定日は発注日 + リードタイム以降。 */
def meetsLeadTime(orderedOn: Day, expectedOn: Day, leadTime: LeadTimeDays): Boolean =
  expectedOn.value >= orderedOn.value + leadTime.value
```

### 3. 購入単位の検査を外す（Red）

`placeOrder` の、購入単位の倍数かを調べる `if` を、`if false` に書き換えて（検査を外して）、Stainless を実行しました。

```text
-- Error: domain/src/main/scala/bouquet/purchase/PurchaseDecider.scala:73:9 
73 |        PurchaseOrder(
   |        ^
   |VC 'class invariant: inv' @ 63:9: INVALID
   |Found counter-example:
   |  c: { v: PurchaseCommand | v.isInstanceOf[PlaceOrder] } -> PlaceOrder(PurchaseOrderId(BigInt("6")), Item(ItemId(BigInt("4")), ShelfLifeDays(BigIn …
-- Error: domain/src/main/scala/bouquet/purchase/PurchaseDecider.scala:74:7 
74 |      Right(
   |      ^
   |VC 'postcondition' @ 62:7: INVALID
   |Found counter-example:
   |  c: { v: PurchaseCommand | v.isInstanceOf[PlaceOrder] } -> PlaceOrder(PurchaseOrderId(BigInt("6")), Item(ItemId(BigInt("4")), ShelfLifeDays(BigIn …
two errors found
```

INVALID が **2 つ** 出ました。

- **`class invariant: inv`**：`PurchaseOrder` を作る行で、「型の不変条件が満たされるとは限らない」と言われました。検査を通らずにここへ来る入力があるからです。第 2 章で `Quantity(0)` と書いたときと同じ形の指摘です
- **`postcondition`**：「両方を満たすときだけ受理する」という約束が破られる、と言われました

反例の最初の行は、購入単位が 2 の単品に対する `PlaceOrder` です（長いので途中までを載せています）。

### 4. 発注の検査を書く（Green）

```scala
/** 発注の登録の検査。INV-04・05 を満たすときだけ受理し、満たすなら必ず受理する（過剰に拒否しない）。 */
def placeOrder(c: PlaceOrder): Either[PurchaseError, PurchaseOrder] = {
  val item = c.item
  if !isMultiple(c.quantity, item.purchaseUnit) then Left(QuantityNotMultipleOfUnit(item.purchaseUnit, c.quantity))
  else if !meetsLeadTime(c.orderedOn, c.expectedOn, item.leadTime) then
    Left(ExpectedBeforeLeadTime(Day(c.orderedOn.value + item.leadTime.value)))
  else
    Right(
      PurchaseOrder(
        c.id,
        item.id,
        item.supplier,
        c.quantity,
        item.purchaseUnit,
        item.leadTime,
        c.orderedOn,
        c.expectedOn,
        PurchaseStatus.Ordered
      )
    )
}.ensuring(res =>
  res.isRight == (isMultiple(c.quantity, c.item.purchaseUnit) && meetsLeadTime(
    c.orderedOn,
    c.expectedOn,
    c.item.leadTime
  )) &&
    (res match
      case Right(o) => isMultiple(o.quantity, o.unit) && meetsLeadTime(o.orderedOn, o.expectedOn, o.leadTime) &&
        o.status == PurchaseStatus.Ordered
      case Left(_)  => true)
)
```

購入単位の検査、リードタイムの検査の順です。拒否するときは、理由を返します。リードタイムに間に合わないときは、**最短の入荷予定日**も知らせます。事後条件の前半（`res.isRight == (...)`）が「満たすなら必ず受理する」、後半が「受理するなら条件を満たしている」です。

### 5. テストで境界を押さえる

```scala
test("INV-04: 購入単位の倍数でない数量（25）は拒否される") {
  val r = PurchaseDecider.decide(none, place(1, item(10, 2), 25, 0, 2))
  assert(r.isLeft && r.swap.toOption.exists(_.isInstanceOf[QuantityNotMultipleOfUnit]))
}
```

```scala
test("INV-05（境界）: 入荷予定日が発注日 + リードタイムより 1 日早いと拒否される。最短の日を知らせる") {
  PurchaseDecider.decide(none, place(1, item(10, 2), 10, 5, 6)) match
    case Left(ExpectedBeforeLeadTime(d)) => assert(d == Day(BigInt(7)))
    case other                           => fail(other.toString)
}
```

### 6. 「以降」を「より後」にすると（変異）

Stainless が Valid と言うなら、境界も合っているのでしょうか。確かめるために、`meetsLeadTime` の `>=` を `>` に書き換えて、Stainless とテストを実行しました。

```text
（meetsLeadTime の「以降」を「より後」に変えて、Stainless とテストを実行）
Stainless: total 428、valid 428、invalid 0、unknown 0
- INV-04: 購入単位 10 の単品に 30 を発注すると受理される *** FAILED ***
- INV-04: 購入単位と同じ数量（10）は倍数なので受理される *** FAILED ***
- INV-05（境界）: 入荷予定日が発注日 + リードタイムなら受理される *** FAILED ***
- INV-05: リードタイム 0 は当日入荷を許す *** FAILED ***
- 同じ PurchaseOrderId の二重登録は拒否される *** FAILED ***
- 入荷: 発注済の発注に入荷を登録すると、状態が入荷済になる *** FAILED ***
- 入荷: 入荷済の発注への再度の入荷は拒否される *** FAILED ***
- 入荷（A-23）: 入荷日が発注日より前は拒否される。入荷予定日と違う日の入荷は受理される *** FAILED ***
- evolve: OrderPlaced で発注が増え、他の発注の状態は変わらない *** FAILED ***
- 在庫への接続: 入荷でできるロットの品質維持期限は入荷日 + 品質維持日数（A-13） *** FAILED ***
Tests: succeeded 9, failed 10, canceled 0, ignored 0, pending 0
*** 10 TESTS FAILED ***
```

**Stainless は Valid のまま**です。一方、テストは 19 件中 10 件が落ちました（全体レビューで同じ変異を 7 回実行したところ、10 件が 3 回、11 件が 4 回でした。筆者が別に 7 回やり直しても、同じ内訳でした。増える 1 件は、ScalaCheck の性質テストです。乱数が境界の値を引いたときだけ、落ちます）。

理由は、事後条件も `meetsLeadTime` という**同じ関数**を使って約束を書いているからです。関数の中身が変わると、約束も一緒に変わります。Stainless は「実装が約束に合っているか」を見ますが、「約束そのものが業務の意図に合っているか」は見ません。境界の意図（リードタイムちょうどの日は受理する）を守るのは、**境界のテスト**です。

### 予想の答え合わせ

次を実行します。

```bash
sbt "domainTest/testOnly bouquet.purchase.PurchaseOrderSpec bouquet.purchase.PurchasePropertySpec"
```

```text
PurchaseOrderSpec:
- INV-04: 購入単位 10 の単品に 30 を発注すると受理される
- INV-04: 購入単位の倍数でない数量（25）は拒否される
- INV-04: 購入単位と同じ数量（10）は倍数なので受理される
- INV-05（境界）: 入荷予定日が発注日 + リードタイムなら受理される
- INV-05（境界）: 入荷予定日が発注日 + リードタイムより 1 日早いと拒否される。最短の日を知らせる
- INV-05: リードタイム 0 は当日入荷を許す
- 同じ PurchaseOrderId の二重登録は拒否される
- 入荷: 発注済の発注に入荷を登録すると、状態が入荷済になる
- 入荷: 存在しない発注は拒否される
- 入荷: 入荷済の発注への再度の入荷は拒否される
- 入荷（A-23）: 入荷日が発注日より前は拒否される。入荷予定日と違う日の入荷は受理される
- evolve: OrderPlaced で発注が増え、他の発注の状態は変わらない
- 在庫への接続: 入荷予定は発注済だけで、入荷済は含まれない（二重計上しない）
- 在庫への接続: 入荷でできるロットの品質維持期限は入荷日 + 品質維持日数（A-13）
- 在庫への接続: 発注済の発注は、入荷予定日に予定在庫を発注数量だけ増やす
PurchasePropertySpec:
- INV-04・05: 受理されるのは、数量が購入単位の倍数で、入荷予定日が発注日 + リードタイム以降のときだけ（拒否の理由も一致する）
- INV-04・05: 任意のコマンド列の後でも、すべての発注が購入単位の倍数・リードタイム以降を満たし、ID は重複しない
- 状態の保存: 入荷済の発注は Incoming に現れず、Incoming の合計は発注済の数量の合計に等しい
- 入荷は 1 件の発注だけを入荷済にし、数量の合計を変えない
Tests: succeeded 19, failed 0, canceled 0, ignored 0, pending 0
```

| 予想 | 答え |
| :-- | :-- |
| 1 | **拒否**される（`QuantityNotMultipleOfUnit`。「倍数でない数量（25）は拒否される」のテスト） |
| 2 | **受理**される（購入単位と同じ数量は倍数。「倍数なので受理される」のテスト） |
| 3 | 6 日目は**拒否**され、最短の日として 7 日目が知らされる。7 日目は**受理**される（境界のテスト 2 件） |
| 4 | **INVALID が 2 つ**（`class invariant` と `postcondition`）。前の節の出力 |
| 5 | Stainless は **Valid のまま**。テストは **10 件落ちる**（前の節の出力。乱数で 11 件になることもある） |

## 規則で言うと

| 項目 | 保証すること | 保証しないこと |
| :-- | :-- | :-- |
| INV-04・05 | `PurchaseOrder` は、どの作り方でも倍数・リードタイム以降を満たす。`placeOrder` は、満たすときだけ受理し、満たすなら必ず受理する | 購入単位・リードタイムの**値そのもの**が正しいこと（マスタの誤り） |
| 境界 | 境界のテストが、「ちょうどの日は受理」「1 日早いと拒否」を確かめる | Stainless は境界の意図を確かめない（前節）。意図は、テストと人の目で守る |
| 時点 | 発注した時点の購入単位・リードタイムで判定する | 発注後にマスタが変わったときの扱い。要件定義では決めていない |
| 並行 | — | 同じ発注 ID を同時に 2 人が登録する場合。この連載では扱いません（`application` に発注の登録がありません） |

**このモデルが成り立たない場面**：ここでは、日付を「発注日からの日数（整数）」として扱い、休業日（仕入れ先が休みの日）を考えていません。実際には、リードタイムが営業日で数えられる仕入れ先もあります。その場合、`meetsLeadTime` の定義そのものを変える必要があり、証明は新しい定義に対してやり直すことになります。

## 練習問題

1. `placeOrder` の、リードタイムの検査を `if false` に書き換えて、`sbt domain/compile` を実行してください。何が起きますか。購入単位の検査を外したときと比べてください
2. `isMultiple` の中身を `quantity.value >= unit.value`（購入単位以上）に弱めると、Stainless は何と言いますか

<details>
<summary>ヒント</summary>

1. 筆者の環境では、INVALID が 2 つ（`class invariant` と `postcondition`）出て、購入単位の検査を外したときと同じ形でした
2. 筆者の環境では、`class invariant` の INVALID が 1 つ出ました。`PurchaseOrder` の `require` は倍数を直接書いていて、弱めた `isMultiple` からは導けないためです。`isMultiple` と `require` が別々に倍数を書いているので、食い違うと Stainless が気づきます

</details>

## まとめ

- 発注に、発注時点の購入単位とリードタイムを持たせ、INV-04・05 を型の不変条件にしました
- 検査を外すと、Stainless は 2 つの INVALID（型の不変条件と事後条件）で教えてくれます
- 一方、境界を 1 日ずらすような約束を書く関数ごとずらす変異には、Stainless は気づきません。境界のテストが 10 件（乱数で 11 件）落ちて気づきます
- 第 4 章（定義を変えても整合する）と第 5 章（約束が同じ関数を使う）で、Stainless が見ないものが見えてきました

次の第 6 章からは、Scala の外に出ます。届け日の変更を、TLA+ のモデルで調べます。
