# 第 4 章 在庫とロット：数は減らない、使えないロットは触らない

花の在庫は、入荷のたびに別のロット（同じ入荷で入ったひとまとまり）になります。ロットには品質維持期限があり、期限を過ぎた花は出荷に使えません。この章は、在庫の約束事を Kotlin で書き、Scala 編と**同じ約束事が、どこまで証明でき、どこから性質テストになるか**を測ります。この章の発見は、**証明ツールが、ロットの数を増やすと偽の反例を返し始める**ことです。偽の反例の見分け方と、そのときの書き分けまでを体験します。

| 要求 | 内容 |
| :-- | :-- |
| INV-01 | ロットの数量（利用可能・引当済）は負にならず、入荷日は品質維持期限を超えない |
| INV-06 | 出荷日に使えないロットは、引当で一切変わらない |
| INV-07 | 引当しても、ロットの総量（利用可能 + 引当済）は変わらない |
| INV-12 | 任意の日の予定在庫は、現在の在庫 + 入荷予定 − 出庫予定 − 廃棄予定で決まる |

## この章の地図

```plantuml
@startuml
title 第 4 章：在庫の状態遷移

[*] --> 在庫なし
在庫なし --> 在庫あり : ReceiveLot\n（LotReceived）
在庫あり --> 在庫あり : Allocate\n（StockAllocated：利用可能 → 引当済）
在庫あり --> 在庫あり : Release\n（StockReleased：引当済 → 利用可能）
在庫あり --> 在庫あり : Consume\n（StockConsumed：引当済 → 出ていく）
@enduml
```

| 概念 | コード |
| :-- | :-- |
| ロットと不変条件 INV-01 | `Lot`（`require`） |
| 引当（FEFO）と総量 INV-06・07 | `Allocation`、`InventoryDecider` |
| 予定在庫 INV-12 | `Projection` |
| 証明 | `InventoryProofs`（ロット 1 つ） |
| 性質テスト | `InventoryPropertySpec`、`ProjectionPropertySpec` |

前提：第 3 章を読んでいること。

## 準備

第 1 章と同じです。この章の範囲だけを実行するには、次を使います。

```bash
cd apps/bouquet-kotlin
./gradlew :domain-test:test --tests 'bouquet.inventory.*'
./gradlew :domain-proofs:test --tests 'bouquet.inventory.InventoryProofs'
```

## 予想する

答えはこの章の最後の「予想の答え合わせ」にあります。

1. 利用可能 5 個のロット（期限 120 日）と、利用可能 5 個のロット（期限 110 日）があります。出荷日 100 日に 3 個を引き当てると、どちらのロットから引かれますか
2. 品質維持期限がちょうど出荷日と同じ日のロットは、使えますか
3. 「引当で総量が変わらない」を、ロット 3 つについて証明する時間は、ロット 5 つになるとどうなりますか。Scala 編は、補題に分けて証明を終わらせました
4. 引当の中で「出荷日に使えるか」の検査を外した誤実装を、Kotest と bmc4j のどちらが見つけますか
5. 引当した分を、引当済に足さずに利用可能だけから引く誤実装を、Kotest と bmc4j のどちらが見つけますか

## 考え方

### ロットは、数量・日付・総量の上限を持つ

ロットは、利用可能と引当済の 2 つの数量を持ちます。入荷した直後は、すべて利用可能です。出荷の準備で引き当てると、利用可能から引当済に移ります。**移すだけなので、総量は変わりません**（INV-07）。

INV-01 は、ロットを作るときの `require` で守ります。ここで、Kotlin 編だけの約束事（A-K4）を足しました。**ロットの総量は、数量の上限（第 2 章の A-K1）以下**とします。1 回の発注の数量が上限以下なので、1 回の入荷でできるロットも上限以下です。この約束事のおかげで、引当で動かす数量は `Quantity` の範囲に収まり、足し算が溢れません。

### FEFO は証明せず、テストで確かめる

引当は、期限の近いロットから先に使います（FEFO：First Expired, First Out）。ロットは、入荷のたびに期限の昇順に挿入します。Scala 編は、並びを証明に使わず、ScalaCheck で確かめました。Kotlin 編も同じです。**並びを前提にした証明は書かず**、並びが崩れても INV-01・06・07 は守られるようにします。

### 引当・解放・消費は全域関数

`evolve` は、どんなイベントを渡しても、数量を負にしません。解放は引当済の範囲で、消費も引当済の範囲で動かします。「引当済より多く解放しようとする」不正な入力も、例外にせず、できる範囲で動かします。事前条件ではなく、不変条件で守る書き方です。

## プログラミング

### 1. ロット

```kotlin
/**
 * ロット：同じ入荷で入った単品の数量のまとまり。
 *
 * INV-01: 数量（利用可能・引当済）は負にならない。入荷日は品質維持期限を超えない。
 * 仮定 A-K4: 1 つのロットの総量（利用可能 + 引当済）は [Quantity.MAX] 以下。1 回の発注の数量が上限（A-K1）以下なので、
 * その入荷でできるロットも上限以下になる。これで、引当で動かす数量が `Quantity` に収まり、足し算が溢れない。
 */
data class Lot(
    val id: LotId,
    val item: ItemId,
    val available: Long,
    val reserved: Long,
    val arrivedOn: Day,
    val expiresOn: Day,
) {
    init {
        // 足さずに比べる（`available + reserved` は、極端な値で桁あふれして、上限をすり抜ける）
        require(available in 0..Quantity.MAX && reserved in 0..(Quantity.MAX - available) && arrivedOn.value <= expiresOn.value) {
            "ロットの数量は負にならず、総量は上限以下で、入荷日は品質維持期限以前でなければなりません"
        }
    }
}
```

`require` のメッセージは、定数です（第 3 章の教訓）。総量が上限を超えるロットは、作れません。

```kotlin
test("INV-01（A-K4）: ロットの総量は上限（1,000,000）を超えられない") {
    lot(1, 600_000, 100, reserved = 400_000).available shouldBe 600_000L
    shouldThrow<IllegalArgumentException> { lot(1, 600_000, 100, reserved = 400_001) }
    shouldThrow<IllegalArgumentException> { lot(1, -1, 100) }
}
```

### 2. 約束事を先に書く（Red）

先に、テストと証明を書きます。`Allocation.allocate` と `reserve` の本体を `TODO()` にして、失敗を見ます。

```text
[domain-test] Tests: succeeded 77, failed 15
（Allocation.allocate と Allocation.reserve の本体を TODO() にした状態。在庫の引当に関わる在庫のテストが失敗する）
```

### 3. 使えるロット、総量

```kotlin
/** 出荷日に使えるロットか（INV-06）。入荷済で、品質維持期限を過ぎていない。 */
fun usableOn(lot: Lot, shipDate: Day): Boolean = usableOnDay(lot, shipDate.value)

/**
 * 日を `Long` で受ける芯。bmc4j（JBMC）は、値クラス（Day）の引数を取る関数を呼ぶと、複数ロットでは
 * NullPointerException の偽の反例を返した（results/inventory_proof_limits.txt）。ループのある関数は、この `Long` の芯で証明する。
 */
fun usableOnDay(lot: Lot, day: Long): Boolean = lot.arrivedOn.value <= day && day <= lot.expiresOn.value
```

使えるのは、入荷済で、品質維持期限を過ぎていないロットです。期限と同じ日は使えます（A-13）。

```kotlin
test("INV-06（A-13）: 出荷日が品質維持期限と同じ日のロットは使える") {
    val s = stock(lot(1, 5, 100))
    picksOf(decideOk(s, allocate(1, 100, 5))) shouldBe listOf(1L to 5L)
    InventoryDecider.decide(s, allocate(1, 101, 1)) shouldBe InsufficientStock(OrderId(1), Day(101), 1).left()
}
```

```kotlin
/** ロットの総量（利用可能 + 引当済）の合計。INV-07 の対象。 */
fun totalOf(lots: List<Lot>): Long {
    var total = 0L
    for (l in lots) total += l.available + l.reserved
    return total
}
```

### 4. 引当（Green）

```kotlin
/** 先頭のロットから順に need 個を利用可能から引当済へ移す。 */
fun allocate(lots: List<Lot>, shipDate: Day, need: Long): Pair<List<Lot>, List<Pick>> = allocateOnDay(lots, shipDate.value, need)

fun allocateOnDay(lots: List<Lot>, day: Long, need: Long): Pair<List<Lot>, List<Pick>> {
    require(need >= 0 && need <= usableAvailableOnDay(lots, day)) { "要求数量が、使える利用可能数量を超えています" }
    val out = ArrayList<Lot>(lots.size)
    val picks = ArrayList<Pick>()
    var left = need
    for (l in lots) {
        if (!(l.arrivedOn.value <= day && day <= l.expiresOn.value) || l.available == 0L || left == 0L) {
            out.add(l)
        } else {
            val take = if (l.available >= left) left else l.available
            out.add(Lot(l.id, l.item, l.available - take, l.reserved + take, l.arrivedOn, l.expiresOn))
            picks.add(Pick(l.id, Quantity(take)))
            left -= take
        }
    }
    return out to picks
}
```

先頭のロットから順に、要求の数量を取ります。足りなければ、次のロットへまたがります。使えないロットと、利用可能が 0 のロットは、そのまま残します。Scala 編は再帰で書きました。Kotlin 編は `for` ループです。

引当の入口は 2 つあります。`allocate` は `Day` を受け、`allocateOnDay` は `Long` を受けます。**この二重は、証明のためです**。次の「5. 証明」で理由を述べます。

```kotlin
/**
 * pick の分を、該当ロット（出荷日に使えるもの）の利用可能から引当済へ移す。
 * 足りなければ利用可能の範囲で移す（全域関数）。総量は変わらない。
 */
fun reserve(lots: List<Lot>, pick: Pick, shipDate: Day): List<Lot> = reserveOn(lots, pick, shipDate.value)

private fun reserveOn(lots: List<Lot>, pick: Pick, day: Long): List<Lot> {
    val out = ArrayList<Lot>(lots.size)
    var done = false
    for (l in lots) {
        if (!done && l.id.value == pick.lot.value && l.arrivedOn.value <= day && day <= l.expiresOn.value) {
            val take = if (pick.quantity.value <= l.available) pick.quantity.value else l.available
            out.add(Lot(l.id, l.item, l.available - take, l.reserved + take, l.arrivedOn, l.expiresOn))
            done = true
        } else {
            out.add(l)
        }
    }
    return out
}
```

`evolve` は、イベントに入っている引当の結果（どのロットから何個）を `reserve` で適用します。**引当の計算（`allocate`）と、状態の更新（`reserve`）は、別の関数です**。この分け方が、後の変異検査で意味を持ちます。

期限の近い順に並べる検査は、性質テストです。

```kotlin
test("INV-07: 引当は期限の近いロットから先に使う（FEFO）") {
    val s = stock(lot(1, 5, 120), lot(2, 5, 110))
    picksOf(decideOk(s, allocate(1, 100, 3))) shouldBe listOf(2L to 3L)
}
```

### 5. 証明は、ロット 1 つまで

まず、通った証明です。**ロットが 1 つ、数量は 0〜1,000,000、日付と解放・消費する LotId は全値**で、引当は総量を保ち、数量を負にせず、選ぶロットは使えるロットで、引当の合計は要求と一致します。

```kotlin
/** INV-01・06・07: 使える利用可能数量の範囲で引き当てると、総量は変わらず、数量は負にならず、引当の合計は要求と一致する。 */
@BmcProof(timeoutSeconds = 200)
fun `INV-01 INV-06 INV-07 引当は総量を保ち使えるロットだけから取る`() {
    val lots = oneLot()
    val shipDate = anyLong()
    assume(shipDate >= Day.MIN)
    val need = anyLong()
    assume(need in 1..Quantity.MAX)
    assume(need <= Allocation.usableAvailableOnDay(lots, shipDate))
    val (after, picks) = Allocation.allocateOnDay(lots, shipDate, need)
    check(Allocation.totalOf(after) == Allocation.totalOf(lots))
    check(Allocation.sumPicks(picks) == need)
    for (l in after) check(l.available >= 0 && l.reserved >= 0)
    for (p in picks) {
        var usable = false
        for (l in lots) if (l.id.value == p.lot.value && Allocation.usableOnDay(l, shipDate)) usable = true
        check(usable)
    }
}
```

```kotlin
/**
 * INV-07: 解放は総量を保ち、数量を負にしない。
 * ロットは 1 つ、解放する LotId と数量は記号。ロット 2 つ以上では JBMC が反駁した（results/inventory_proof_limits.txt）。
 * 複数ロットの解放は Kotest の性質テストで確かめる。
 */
@BmcProof(timeoutSeconds = 100)
fun `INV-07 解放は総量を保つ（ロット 1 つ）`() {
    val lot = symbolicLot(0)
    val id = anyLong()
    assume(id in 0..1L)
    val q = anyLong()
    assume(q in 1..Quantity.MAX)
    val after = Allocation.release(listOf(lot), Pick(LotId(id), Quantity(q)))
    check(Allocation.totalOf(after) == Allocation.totalOf(listOf(lot)))
    check(after.size == 1 && after[0].available >= 0 && after[0].reserved >= 0)
}
```

```kotlin
/** INV-07: 消費した数量は引当済から減った分と等しく、総量はその分だけ減る。ロットは 1 つ（理由は上と同じ）。 */
@BmcProof(timeoutSeconds = 100)
fun `INV-07 消費した分だけ総量が減る（ロット 1 つ）`() {
    val lot = symbolicLot(0)
    val id = anyLong()
    assume(id in 0..1L)
    val q = anyLong()
    assume(q in 1..Quantity.MAX)
    val (after, took) = Allocation.consume(listOf(lot), Pick(LotId(id), Quantity(q)))
    check(took in 0..q)
    check(Allocation.totalOf(after) == Allocation.totalOf(listOf(lot)) - took)
    check(after[0].available >= 0 && after[0].reserved >= 0)
}
```

**ロットを増やすと、証明が通らなくなりました。** 最初は、ロット 3 つまでの証明を書いて、反駁（偽の反例）が返りました。反例は `NullPointerException` で、ロットの中身を読もうとして null に当たった、という内容です。コードを読んでも、null になりうる場所はありません。

そこで、**反例が本物か**を、順に切り分けました。

1. 反例の値（数量 1 など）で、手で計算する → 性質は成り立つ。実装の誤りではない
2. 証明の対象を、ループを使わない書き方（その場で書いた総和の式）に変える → **同じ形で反駁される**。Kotlin 版の `Allocation` が悪いのではない
3. ロットの数、ロットの作り方、引数の型を変えて、反駁が消える形を探す

実測の記録は、次のとおりです。

```text
Bolt K-C 在庫の証明範囲の実測（bmc4j 0.7.0、JBMC、unwind=auto cap 16）
- 引当（allocate）：ロット 1〜3 個、数量 0..1,000,000、日付は全値 → OK（約 25 秒）
- 解放・消費をロット 1〜3 個（ロット数も記号）で証明 → REFUTED（反例は NullPointerException など）
- 消費をロット 2 個固定・引当先の LotId を定数にすると OK（34.2 秒）。引当先の LotId を記号（0..1）にすると REFUTED
- 引当先を記号にした 2 ロットの消費を、Allocation を使わずその場で書いた総和の式にしても REFUTED（E10）。
  反例の値（q=1 など）で手計算すると性質は成り立つので、実装の誤りではなく、記号的な比較をループの中で行う形を JBMC が扱えない可能性が高い（原因は未確定）
- ロット 1 個で引当先の LotId を記号にした消費 → OK（16.5 秒）
- Kotest の性質テスト（任意のコマンド列）では、解放・消費の総量の性質に反例は出ていない
- 引当（allocate）の証明の経過：ロット 3 個 → 2 個 → 1 個と絞った。
  ・`listOf(a)`（単一要素リスト）を 2 回たどると、2 回目が空に見えて偽の反例（総量や合計の不一致）が出た。`ArrayList` で作ると消えた
  ・ループの中から、値クラス（Day）を引数にとる関数や、`Allocation.usableOnDay` を呼ぶ形は、複数ロットで NullPointerException の偽の反例になった。条件式をループの中に直接書くと消えた
  ・ロット 2 個では、上を直したあとも IllegalArgumentException の反例が残った（`require` を外しても同じ。原因は未特定）
  ・ロット 1 個、数量 0..1,000,000、日付は全値 → OK（61.6 秒）
- 結論：bmc4j の証明は「ロット 1 個」まで。複数ロット・FEFO の並びは Kotest の性質テストで確かめる
```

分かったことは、3 つです。

- 単一要素の `listOf(x)` を 2 回たどると、2 回目が空に見えて、総量などの不一致が出ました。`ArrayList` で作ると消えました
- ループの中から、`Day`（値クラス）を引数にとる関数や、別の関数 `usableOnDay` を呼ぶ形は、複数ロットで `NullPointerException` の反例になりました。条件式をループの中に直接書くと消えました。**コードの形を、証明器に合わせて変えています**。これは、設計として好ましい形ではありません。`allocate` と `allocateOnDay` が二重になっているのも、この回避の結果です
- 上を直しても、ロット 2 つでは `IllegalArgumentException` の反例が残りました。原因は特定できていません

**筆者が確かめたこと、確かめていないこと**を、分けて書きます。確かめたのは、ロット 1 つで性質が成り立つこと（証明）、複数ロットで反例の値を手で計算すると性質が成り立つこと（手計算）、性質テストでは反例が出ないこと（標本）です。確かめていないのは、ロット 2 つ以上を証明ツールで通すことです。**この章の証明は、ロット 1 つの保証です**。複数のロットにまたがる並びは、性質テストが受け持ちます。

### 6. 性質テストで、証明の外を押さえる

`InventoryPropertySpec` は、ロットの入荷と引当を、ランダムな順に最大 12 手まで流します。生成の範囲は、LotId 1〜5、利用可能 0〜20、期限 0〜50、出荷日 0〜60、数量 1〜30 です。確かめる性質は、次のとおりです。

- INV-01：任意の列で、数量は負にならず、LotId は重複しない
- INV-06：引当で選ばれたロットは、すべて出荷日に使え、利用可能が足りている
- INV-07：総量は、受け入れた入荷の合計に等しい。引当に成功すると、使える利用可能の合計は、要求の分だけ減る
- A-15：引当の選び方は、期限の昇順
- 解放：引当のあとで解放すると、引当前の状態に戻る
- A-16：足りないとき（拒否）は、何も引かない

### 7. 予定在庫（INV-12）

予定在庫は、保存せず、在庫・入荷予定・出庫予定から導きます。

```kotlin
/** 任意の日の予定在庫 = 現在の在庫 + 入荷予定 − 出庫予定 − 廃棄予定（INV-12）。負になりうる（A-19）。 */
fun projectedStock(stock: Stock, incoming: List<Incoming>, outgoing: List<Outgoing>, day: Day): Long =
    Allocation.totalOf(stock.lots) + plannedIn(incoming, day) - plannedOut(outgoing, day) - plannedExpiry(stock.lots, day)
```

廃棄予定は、期限の**翌日から**数えます。**引当済は廃棄に含めません**（出荷で使うため。A-20）。予定在庫は、**負になります**（A-19）。「その日に足りない」を、値として見せるためです。

`ProjectionPropertySpec` は、この式を、**日ごとに足し引きする畳み込み**と突き合わせます。式を 2 回書いて一致を見るだけでは、同じ誤りを 2 回書いても通ってしまうからです。畳み込みは、0 日目の総量から、毎日、入荷を足し、出庫と廃棄を引きます。INV-12 は、ループの展開で重くなる日付をまたぐ総和なので、**証明せず、性質テストだけ**です（ロット 0〜6、予定 0〜6 件、日 0〜60 の標本）。Scala 編は、1 日進める補題と帰納で、全長について証明しました。

### 8. 発注から入荷予定とロットを作る

`PurchaseBridge` が、発注（第 5 章）から、予定在庫の入荷予定と、在庫のロットを作ります。

```kotlin
test("ロット：入荷した発注から、数量と、入荷日 + 日持ち日数の期限をもつロットができる") {
    val orders = runAll(listOf(place(1, it1, 30, 0, 5), arrive(1, 6)))
    val lot = PurchaseBridge.lotOf(orders.single(), Day(6), LotId(1), ShelfLifeDays(5))!!
    lot.available shouldBe 30L
    lot.reserved shouldBe 0L
    lot.arrivedOn shouldBe Day(6)
    lot.expiresOn shouldBe Day(11)
}
```

品質維持期限は、入荷日 + 日持ち日数です。`Long` を超える日は作れないので、`null` を返します。

```text
[domain-test] Tests: succeeded 92, failed 4
BUILD FAILED in 24s
（PurchaseBridge の 2 関数を TODO() にした状態。新しい 4 テストが失敗）
```

### 予想の答え合わせ

```bash
./gradlew :domain-test:test :domain-proofs:test
```

```text
[domain-test] Tests: succeeded 96, failed 0
bmc4j: verifying proofs with JBMC (unwind=auto (cap 16), parallelism=4)
  bmc4j < OK      ShipDateProofs.INV-02 出荷日は届け日の前日() (1.5s)
  bmc4j < OK      OrderProofs.INV-09 3 手までのコマンド列で OrderShipped は 1 回以下() (1.5s)
  bmc4j < OK      PurchaseProofs.INV-04 INV-05 両方を満たすなら必ず受理される() (1.5s)
  bmc4j < OK      InventoryProofs.INV-07 消費した分だけ総量が減る（ロット 1 つ）() (1.5s)
  bmc4j < OK      OrderProofs.INV-08 出荷済には届け日変更が通らない() (0.0s)
  bmc4j < OK      ShipDateProofs.DeliveryDate は前日が作れない日を作らせない() (0.0s)
  bmc4j < OK      PurchaseProofs.INV-05 リードタイムの判定は足し算と同じ意味() (0.0s)
  bmc4j < OK      OrderProofs.INV-02 受付が通ると出荷日は届け日の前日() (0.0s)
  bmc4j < OK      ShipDateProofs.Day は Long の最小値を作らせない() (0.0s)
  bmc4j < OK      OrderProofs.decide が返すイベントは、適用できる() (0.0s)
  bmc4j < OK      OrderProofs.INV-11 届け日変更が通るのは足りるときだけ() (0.0s)
  bmc4j < OK      PurchaseProofs.INV-04 INV-05 受理されるのは両方を満たすときだけ() (0.0s)
  bmc4j < OK      InventoryProofs.INV-01 INV-06 INV-07 引当は総量を保ち使えるロットだけから取る() (0.1s)
  bmc4j < OK      OrderProofs.INV-09 出荷できるのは受注済だけ() (0.0s)
  bmc4j < OK      InventoryProofs.INV-07 解放は総量を保つ（ロット 1 つ）() (0.0s)
  bmc4j < OK      CompositionProofs.INV-03 scale keeps the size the items and the total() (0.5s)
  bmc4j < OK      QuantityProofs.INV-03 from accepts exactly the values in range() (0.5s)
[domain-proofs] Tests: succeeded 17, failed 0
bmc4j: 17 proofs -> 17 verified, 0 refuted, 0 unknown (2.8s)
BUILD SUCCESSFUL in 54s
```

> 証明の秒数が小さいのは、bmc4j が検証結果をキャッシュするからです。初めて走らせたときの引当の証明は、約 62 秒でした。

誤実装を 3 種試しました。

```text
変異: 引当で、出荷日に使えるかの検査を外した（INV-06）
[domain-test] Tests: succeeded 88, failed 4
bmc4j: verifying proofs with JBMC (unwind=auto (cap 16), parallelism=4)
[domain-proofs] Tests: succeeded 3, failed 0
bmc4j: 3 proofs -> 3 verified, 0 refuted, 0 unknown (65.7s)

--- 反例（抜粋）---
（注）ロット 1 つの証明は、「要求数量 ≤ 使える利用可能数量」を前提にするので、使えないロットが選ばれる経路がそもそも出ない。INV-06 の検査は Kotest（期限切れ・未入荷のロットを使わない）だけが捕まえた
```

```text
変異: 引当で、引当済に足さず利用可能だけ減らした（INV-07 総量保存）
[domain-test] Tests: succeeded 92, failed 0
bmc4j: verifying proofs with JBMC (unwind=auto (cap 16), parallelism=4)
  bmc4j < REFUTED InventoryProofs.INV-01 INV-06 INV-07 引当は総量を保ち使えるロットだけから取る() (32.6s)
[domain-proofs] Tests: succeeded 2, failed 1
bmc4j: 3 proofs -> 2 verified, 1 refuted, 0 unknown (33.6s)

--- 反例（抜粋）---
org.bmc4j.engine.BmcVerificationError: JBMC refuted bouquet.inventory.InventoryProofs.INV-01 INV-06 INV-07 引当は総量を保ち使えるロットだけから取る
    counterexample: InventoryProofs_2eavailable = 262144L, InventoryProofs_2ereserved = 0L, InventoryProofs_2ev = 0L, shipDate = 0L, need = 262144L, id = 0L, available = 262144L, reserved = 0L
      // InventoryProofs_2eavailable: could not express integer value as a literal — inspect the counterexample above
      // InventoryProofs_2ereserved: could not express integer value as a literal — inspect the counterexample above
      // InventoryProofs_2ev: could not express integer value as a literal — inspect the counterexample above
      // shipDate: could not express integer value as a literal — inspect the counterexample above
（注）allocate が返すロット列は、Decider が使わない（Decider は picks だけ使い、状態は evolve の reserve が更新する）。そのため、この変異は Kotest では捕まらず、allocate を直接検査する証明だけが捕まえた。実際に状態を動かす reserve の変異は inventory_mutation_reserve_loses.txt
```

```text
変異: evolve が使う reserve で、引当済に足さず利用可能だけ減らした（INV-07 総量保存）
[domain-test] Tests: succeeded 88, failed 4
bmc4j: verifying proofs with JBMC (unwind=auto (cap 16), parallelism=4)
[domain-proofs] Tests: succeeded 3, failed 0
bmc4j: 3 proofs -> 3 verified, 0 refuted, 0 unknown (65.9s)

--- 反例（抜粋）---
```

| 予想 | 答え |
| :-- | :-- |
| 1 | 期限 110 日のロットから、3 個（`fefo-test`） |
| 2 | 使える（A-13、`usable-boundary-test`）。出荷日が 1 日後なら、足りないので拒否される |
| 3 | 測ると、ロット 2 つは約 18 秒、3 つは約 31 秒で検証済み、5 つは 150 秒で `UNKNOWN`（入力を 0〜1,000,000 に区切った総量保存のループ）。さらに本体の証明では、複数ロットで偽の反例が出た。Kotlin 編は、補題に分けず、ロット 1 つの証明と性質テストに分けた |
| 4 | **Kotest だけが見つけた**（4 件が落ちる）。証明は 3 件とも通った。ロット 1 つの証明は、「要求 ≤ 使える利用可能数量」を前提にするので、使えないロットが選ばれる経路が、そもそも出てこない |
| 5 | **変異の置き場所で、答えが分かれた**。引当の計算（`allocate`）を壊すと、証明だけが見つけ、Kotest は 1 件も落ちない（Decider は `allocate` が返すロット列を使わない）。状態の更新（`reserve`）を壊すと、Kotest が 4 件落ち、証明は通る（`reserve` は証明していない）。**どちらも、片方だけでは見逃す** |

## 規則で言うと

| 項目 | bmc4j が保証すること | 保証しないこと |
| :-- | :-- | :-- |
| 引当・解放・消費 | **ロット 1 つ**で、数量 0〜1,000,000、日付・LotId は全値のとき、総量・非負・使えるロットだけ・合計が成り立つ | ロット 2 つ以上（偽の反例が出て、通せなかった） |
| 並び（FEFO） | — | 性質テストの標本（ロット 5 つ、手 12 まで） |
| INV-12 | — | 性質テストの標本（畳み込みと一致） |
| 状態更新（`reserve`） | — | 証明していない。Kotest の標本だけ |
| 偽の反例 | 反例が出たら、本物かを疑う。手で計算し、形を変えて切り分ける | 原因が特定できていない反駁が残っている |

**このモデルが成り立たない場面**：複数の単品を、まとめて引き当てるような業務です。Scala 編でも、複数単品の引当は削りました。ロットが日をまたいで分割される場面（同じ入荷が複数の倉庫に分かれる）は、この `Lot` では持てません。

## 練習問題

1. 引当の `take` の計算を、`l.available >= left` から `l.available > left` に変えると、どのテストと証明が落ちますか。実行して確かめてください
2. ロット 2 つの引当の証明を、`IllegalArgumentException` が出ない形に直せますか。直せたら、原因は何でしたか
3. A-K4（ロットの総量は上限以下）を外すと、`reserve` の中の足し算はどうなりますか。外した場合に、証明か性質テストが見つけますか

<details>
<summary>ヒント</summary>

1. ちょうど足りるロットが、使われなくなります。筆者は、この変更を試していません
2. 筆者は、直せていません。ロットの作り方を変えたり、`Lot` の `require` を外したりしても、同じ反例が残りました
3. 筆者は、A-K4 を外した場合を試していません

</details>

## まとめ

- ロットの不変条件（INV-01）は、`Lot` の `require` で守り、総量の上限（A-K4）を足して、足し算が溢れないようにしました
- 引当は、期限の近いロットから使います（FEFO）。並びは証明せず、性質テストで確かめます
- 証明は、**ロット 1 つ**まで通りました。ロットを増やすと、証明ツールが偽の反例を返しました。**反例が出たら、本物かを疑う**手順を、記録に残しました
- 誤実装は、置き場所によって、Kotest だけ、証明だけが見つけました。**両方を持つ理由**です
- INV-12 は、日ごとの畳み込みと突き合わせる性質テストで確かめました。証明は、していません

次の第 5 章では、発注と購入単位を扱います。数値の境界（リードタイム、購入単位の倍数）を、証明の範囲と変異検査で確かめます。
