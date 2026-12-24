# 第 5 章 発注と購入単位：サンプルが見逃す境界を、証明が見つける

花は、購入単位（10 本ずつなど）で発注し、リードタイム（発注から入荷までの日数）がかかります。この章は、2 つの約束事を扱います。数量が購入単位の倍数であること（INV-04）、入荷予定日が発注日 + リードタイム以降であること（INV-05）。**どちらも、境界が肝心です**。「以降」を「より後」と書き違えた誤実装を、サンプルを書く Kotest は見つけにくく、bmc4j の証明が、書き方の違う 2 通りで見つけます。Kotlin 編では、**剰余（`%`）が、証明を重くする**ことも測ります。

| 要求 | 内容 |
| :-- | :-- |
| INV-04 | 発注の数量は、購入単位の倍数 |
| INV-05 | 入荷予定日は、発注日 + リードタイム以降 |

## この章の地図

```plantuml
@startuml
title 第 5 章：発注の状態

[*] --> 発注済 : PlaceOrder\n（OrderPlaced）
発注済 --> 入荷済 : RegisterArrival\n（ArrivalRegistered）
入荷済 --> [*]
@enduml
```

| 概念 | コード |
| :-- | :-- |
| 発注と不変条件 INV-04・05 | `PurchaseOrder`（`require`）、`PurchaseRules` |
| 判断・適用 | `PurchaseDecider.decide`・`evolve` |
| 証明 | `PurchaseProofs` |
| テスト | `PurchaseOrderSpec`、`PurchasePropertySpec` |

前提：第 4 章を読んでいること。

## 準備

```bash
cd apps/bouquet-kotlin
./gradlew :domain-test:test --tests 'bouquet.purchase.*'
./gradlew :domain-proofs:test --tests 'bouquet.purchase.PurchaseProofs'
```

## 予想する

1. 購入単位 10 の単品に、25 を発注すると、何が返りますか
2. リードタイム 2 日の単品を、5 日に発注します。入荷予定日が 7 日なら、受理されますか。6 日なら、何が返りますか
3. 発注日が 5、リードタイムが `Long` の最大値のとき、「発注日 + リードタイム」は、どうなりますか。最短の入荷予定日は、返せますか
4. 購入単位の倍数の判定を、購入単位を 1〜1,000,000 の全部にして証明すると、終わりますか
5. 「以降」（`>=`）を「より後」（`>`）に書き違えた誤実装を、Kotest と bmc4j は、それぞれ何件で見つけますか

## 考え方

### 判定は、足さずに引いて比べる

INV-05 は、「入荷予定日 ≥ 発注日 + リードタイム」です。ところが、`発注日 + リードタイム` は、`Long` を超えるかもしれません。そこで、**足さずに、引いて比べます**。

```kotlin
/**
 * INV-05: 入荷予定日は発注日 + リードタイム以降。
 * `orderedOn + leadTime` は `Long` を超えうるので、足さずに、`expectedOn - leadTime` と比べる。
 * `expectedOn` が `Day.MIN + leadTime` より小さければ、引くと下の端を越えるので、先に偽を返す。
 */
fun meetsLeadTime(orderedOn: Day, expectedOn: Day, leadTime: LeadTimeDays): Boolean =
    expectedOn.value >= Day.MIN + leadTime.value && expectedOn.value - leadTime.value >= orderedOn.value
```

`expectedOn - leadTime` も、下の端を超えうるので、先に `Day.MIN + leadTime` と比べて、偽を返します。足し算を引き算に変えても、端の値では溢れうる。**どちらの向きで書いても、端は残る**ことを、証明で確かめます。

### 倍数の判定

```kotlin
/** INV-04: 数量は購入単位の倍数。 */
fun isMultiple(quantity: Quantity, unit: PurchaseUnit): Boolean = quantity.value % unit.value == 0L
```

`Quantity` は正なので、正の倍数だけが通ります。

### 発注は、不変条件を型で持つ

```kotlin
/**
 * 発注。
 *
 * INV-04: 数量は購入単位の倍数（[Quantity] が正なので、正の倍数）。
 * INV-05: 入荷予定日は発注日 + リードタイム以降。
 * 発注時点の購入単位とリードタイムを持つので、不変条件は型の `require` で守る。
 */
data class PurchaseOrder(
    val id: PurchaseOrderId,
    val item: ItemId,
    val supplier: SupplierId,
    val quantity: Quantity,
    val unit: PurchaseUnit,
    val leadTime: LeadTimeDays,
    val orderedOn: Day,
    val expectedOn: Day,
    val status: PurchaseStatus,
) {
    init {
        require(PurchaseRules.isMultiple(quantity, unit) && PurchaseRules.meetsLeadTime(orderedOn, expectedOn, leadTime)) {
            "数量は購入単位の倍数で、入荷予定日は発注日 + リードタイム以降でなければなりません"
        }
    }
}
```

発注は、**発注した時点の購入単位とリードタイム**を持ちます。後で商品マスタが変わっても、この発注の約束事は変わりません。`PurchaseOrder` の `require` が、INV-04・05 を守ります。

## プログラミング

### 1. 約束事を先に書く（Red）

```text
[domain-test] Tests: succeeded 50, failed 16
（PurchaseDecider の本体を TODO() にした状態。発注の 16 件が失敗する）
bmc4j: verifying proofs with JBMC (unwind=auto (cap 16), parallelism=4)
  bmc4j < OK      PurchaseProofs.INV-05 リードタイムの判定は足し算と同じ意味() (8.5s)
  bmc4j < REFUTED PurchaseProofs.INV-04 INV-05 受理されるのは両方を満たすときだけ() (8.5s)
  bmc4j < REFUTED PurchaseProofs.INV-04 INV-05 両方を満たすなら必ず受理される() (8.5s)
bmc4j: 3 proofs -> 1 verified, 2 refuted, 0 unknown (9.2s)
```

### 2. 受理と拒否（Green）

```kotlin
/** 発注の登録の検査。INV-04・05 を満たすときだけ受理し、満たすなら必ず受理する（過剰に拒否しない）。 */
fun placeOrder(c: PurchaseCommand.PlaceOrder): Either<PurchaseError, PurchaseOrder> {
    val item = c.item
    if (!PurchaseRules.isMultiple(c.quantity, item.purchaseUnit)) {
        return PurchaseError.QuantityNotMultipleOfUnit(item.purchaseUnit, c.quantity).left()
    }
    if (!PurchaseRules.meetsLeadTime(c.orderedOn, c.expectedOn, item.leadTime)) {
        val earliest = PurchaseRules.earliestExpected(c.orderedOn, item.leadTime)
            ?: return PurchaseError.LeadTimeBeyondCalendar.left()
        return PurchaseError.ExpectedBeforeLeadTime(earliest).left()
    }
    return PurchaseOrder(
        c.id, item.id, item.supplier, c.quantity, item.purchaseUnit, item.leadTime,
        c.orderedOn, c.expectedOn, PurchaseStatus.Ordered,
    ).right()
}
```

拒否の理由は、3 種類です。数量が倍数でない（`QuantityNotMultipleOfUnit`）、入荷予定日が早い（`ExpectedBeforeLeadTime`。最短の日を知らせる）、最短の日が `Long` を超える（`LeadTimeBeyondCalendar`）。最後は、Kotlin 編だけの拒否理由です。Scala 編は `BigInt` なので、溢れません。

```kotlin
test("INV-04: 購入単位の倍数でない数量（25）は拒否される") {
    val r = PurchaseDecider.decide(none, place(1, item(10, 2), 25, 0, 2))
    (r.leftOrNull() is QuantityNotMultipleOfUnit) shouldBe true
}
```

```kotlin
test("INV-05（境界）: 入荷予定日が発注日 + リードタイムより 1 日早いと拒否される。最短の日を知らせる") {
    PurchaseDecider.decide(none, place(1, item(10, 2), 10, 5, 6)) shouldBe ExpectedBeforeLeadTime(Day(7)).left()
}
```

端の値のテストは、次のとおりです。

```kotlin
test("日の端: 発注日 + リードタイムが Long を超えても、判定は桁あふれしない") {
    val huge = item(10, Long.MAX_VALUE)
    val r = PurchaseDecider.decide(none, place(1, huge, 10, 0, 100))
    r.leftOrNull() shouldBe PurchaseError.ExpectedBeforeLeadTime(Day(Long.MAX_VALUE))
    val late = PurchaseDecider.decide(none, place(1, huge, 10, 1, 100))
    late.leftOrNull() shouldBe PurchaseError.LeadTimeBeyondCalendar
}
```

### 3. 証明：受理されるのは、両方を満たすときだけ

```kotlin
/** INV-04・05: 受理されるのは、数量が購入単位の倍数で、入荷予定日が発注日 + リードタイム以降のときだけ。 */
@BmcProof(timeoutSeconds = 200)
fun `INV-04 INV-05 受理されるのは両方を満たすときだけ`() {
    val c = symbolicPlace()
    val result = PurchaseDecider.placeOrder(c)
    if (result is Either.Right) {
        val o = result.value
        check(o.quantity.value % o.unit.value == 0L)
        check(o.expectedOn.value >= o.orderedOn.value)
        check(PurchaseRules.meetsLeadTime(o.orderedOn, o.expectedOn, o.leadTime))
        check(o.status == PurchaseStatus.Ordered)
    }
}
```

数量・日付・リードタイムは**全値**です。ただし、**購入単位は 1〜16** に区切りました。理由は、次の節です。

```kotlin
/** 過剰に拒否しない: 両方を満たすなら、必ず受理される。 */
@BmcProof(timeoutSeconds = 200)
fun `INV-04 INV-05 両方を満たすなら必ず受理される`() {
    val c = symbolicPlace()
    val ok = c.quantity.value % c.item.purchaseUnit.value == 0L &&
        PurchaseRules.meetsLeadTime(c.orderedOn, c.expectedOn, c.item.leadTime)
    if (ok) check(PurchaseDecider.placeOrder(c).isRight())
}
```

2 本目は、**過剰に拒否しない**ことの証明です。「受理されるのは両方を満たすときだけ」だけでは、「何でも拒否する」実装も通ります。両方を満たすなら必ず受理される、も言います。

### 4. 剰余は、証明を重くする

購入単位を 1〜1,000,000 の全部にして、数量も 1〜1,000,000 にすると、**310 秒でも終わりませんでした**。購入単位を 1〜16 に区切ると 21 秒、数量と購入単位を 1〜1,000 に区切ると 10 秒でした。

```text
Bolt K-C Step 1 の実測（bmc4j 0.7.0、Long の全値ではなく、数量を 0〜1,000,000 に区切った入力）

総量保存（ロットごとに「利用可能 + 引当済」の総和が、引当の前後で変わらない。ループ）
  ロット 2 つ  検証済み  18.2 秒
  ロット 3 つ  検証済み  31.0 秒
  ロット 5 つ  UNKNOWN   150 秒の制限

剰余（購入単位の倍数の判定）
  数量 1〜1,000,000、購入単位 1〜1,000,000  UNKNOWN（310 秒でも終わらず）
  数量 1〜1,000,000、購入単位 1〜16          検証済み  21.3 秒
  数量 1〜1,000、購入単位 1〜1,000           検証済み  10.0 秒
```

「割り算・剰余は、ビット単位の検査では、重い」ことが、原因の候補です。**筆者は、原因を詳しく調べていません**。確かめたのは、実測の数字だけです。そこで、購入単位を 16 までに区切りました。実際の花の購入単位は、10 本、20 本、50 本のように、小さい数が多いです。**区切りの外（17 以上の購入単位）は、Kotest の性質テストの標本**です（購入単位 1〜12、リードタイム 0〜10、数量は購入単位の 1〜8 倍に端数を足したもの、発注日 0〜60 の生成）。

### 5. 証明：リードタイムの判定は、足し算と同じ意味

```kotlin
/**
 * INV-05（桁あふれしない）: 判定は、足し算と同じ意味になる。入荷予定日が、発注日 + リードタイム以降のとき、
 * かつそのときだけ真。差が `Long` に収まる範囲（発注日が 0 以上）で、足し算の式と一致することを確かめる。
 */
@BmcProof(timeoutSeconds = 200)
fun `INV-05 リードタイムの判定は足し算と同じ意味`() {
    val ordered = assumeValid { Day(anyLong()) }
    val expected = assumeValid { Day(anyLong()) }
    val lead = assumeValid { LeadTimeDays(anyLong()) }
    assume(ordered.value in 0..1_000_000_000_000L)
    assume(lead.value <= 1_000_000_000_000L)
    check(PurchaseRules.meetsLeadTime(ordered, expected, lead) == (expected.value >= ordered.value + lead.value))
}
```

判定は、足さずに引く書き方でした。この証明は、**足し算の形と同じ意味**だと言います。ただし、足し算が溢れない範囲（発注日 0〜10^12、リードタイム 10^12 以下）に区切ります。範囲の外の端（溢れる場合）は、`overflow-tests` が受け持ちます。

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

誤実装を 2 種試しました。

```text
誤実装 1: 購入単位の倍数の検査を外す（if (false) に置き換える）
[domain-test] Tests: succeeded 62, failed 4
bmc4j: verifying proofs with JBMC (unwind=auto (cap 16), parallelism=4)
  bmc4j < REFUTED PurchaseProofs.INV-04 INV-05 受理されるのは両方を満たすときだけ() (12.2s)
[domain-proofs] Tests: succeeded 2, failed 1
bmc4j: 3 proofs -> 2 verified, 1 refuted, 0 unknown (12.9s)

--- 反例（抜粋）---
org.bmc4j.engine.BmcVerificationError: JBMC refuted bouquet.purchase.PurchaseProofs.INV-04 INV-05 受理されるのは両方を満たすときだけ
    counterexample: unit = 4L
      // unit: could not express integer value as a literal — inspect the counterexample above
```

```text
変異: リードタイムの判定を「以降」（>=）から「より後」（>）に変える
[domain-test] Tests: succeeded 56, failed 10
bmc4j: verifying proofs with JBMC (unwind=auto (cap 16), parallelism=4)
  bmc4j < REFUTED PurchaseProofs.INV-05 リードタイムの判定は足し算と同じ意味() (8.2s)
[domain-proofs] Tests: succeeded 2, failed 1
bmc4j: 3 proofs -> 2 verified, 1 refuted, 0 unknown (20.1s)

--- 反例（抜粋）---
org.bmc4j.engine.BmcVerificationError: JBMC refuted bouquet.purchase.PurchaseProofs.INV-05 リードタイムの判定は足し算と同じ意味
    counterexample: ordered = 0L, expected = 0L, lead = 0L
      // ordered: could not express integer value as a literal — inspect the counterexample above
      // expected: could not express integer value as a literal — inspect the counterexample above
      // lead: could not express integer value as a literal — inspect the counterexample above
```

| 予想 | 答え |
| :-- | :-- |
| 1 | `Left(QuantityNotMultipleOfUnit(unit, quantity))`（`not-multiple-test`） |
| 2 | 7 日なら受理される。6 日なら `Left(ExpectedBeforeLeadTime(Day(7)))`。最短の日を返す（`lead-time-boundary-test`） |
| 3 | 足し算は溢れる。最短の入荷予定日を日として作れないので、`LeadTimeBeyondCalendar` を返す。発注日が 0 なら、最短は `Long` の最大の日で、まだ作れるので、`ExpectedBeforeLeadTime` が最短の日を返す（`overflow-tests`） |
| 4 | **終わらない**。310 秒でも `UNKNOWN`。購入単位を 16 までに区切ると 21 秒 |
| 5 | **倍数の検査を外す誤実装**は、Kotest が 4 件落ち、証明が 1 件反駁。**「以降」を「より後」に変える誤実装**は、Kotest が 10 件落ち、証明は**1 件だけ**反駁（足し算と同じ意味の証明）。受理の可否を言う 2 本の証明は、**どちらも通った** |

最後の行が、この章の発見です。**証明が、同じ述語を呼んで検査すると、述語の誤りは見つからない**。「受理されるのは両方を満たすときだけ」の証明は、`PurchaseRules.meetsLeadTime` を呼んで検査します。この述語が間違っていても、同じ述語で検査するので、通ります。見つけたのは、**別の書き方（足し算）**と突き合わせた証明です。Kotest は、境界の値を直接書くので、10 件が落ちました。**ひとつの手段に頼らず、書き方の違う確かめ方を重ねる**理由です。

## 規則で言うと

| 項目 | bmc4j が保証すること | 保証しないこと |
| :-- | :-- | :-- |
| INV-04・05（受理） | 数量・日付・リードタイムが全値、**購入単位 1〜16** のとき、受理されるのは両方を満たすときだけ。両方を満たせば必ず受理される | 購入単位 17 以上は、証明でも性質テストでも確かめていない（性質テストの生成範囲は 1〜12）。述語そのものの正しさ（別の書き方との突き合わせだけが見つけた） |
| INV-05（意味） | 発注日 0〜10^12、リードタイム 10^12 以下で、足し算の形と同じ | 範囲の外の端は、例示テスト（`overflow-tests`） |
| 入荷の登録 | — | Kotest の例示と性質テストだけ |
| 在庫との橋渡し | — | 第 4 章の `PurchaseBridge`（Kotest だけ） |

**このモデルが成り立たない場面**：分割入荷（1 回の発注が、複数回に分かれて入る）を認める業務です。この `PurchaseStatus` は、発注済 → 入荷済の 2 状態だけで、一部だけ入荷した状態を持てません。Scala 編でも、分割入荷は外しました。

## 練習問題

1. `isMultiple` を `quantity.value % unit.value <= 0` に変えると、何が起きますか。実行して確かめてください
2. 購入単位を 1〜32 に広げて証明すると、時間はどうなりますか。16 と 1,000,000 の間で、終わる限界はどこですか
3. 「受理されるのは両方を満たすときだけ」の証明が、述語の誤りを見つけられるように、書き直せますか

<details>
<summary>ヒント</summary>

1. 筆者は、この変更を試していません。`%` の結果は 0 以上なので、`<= 0` は `== 0` と同じ意味になると考えていますが、確かめていません
2. 筆者は、32 を試していません。16 と 1,000 の間の限界は、測っていません
3. 述語を呼ばずに、`quantity.value % unit.value == 0L` と書く方法があります。ただし、同じ書き方を 2 か所に書くだけでは、見つけられる誤りは増えません。足し算と引き算のように、**書き方の違う**確かめ方が要ります

</details>

## まとめ

- 数量の倍数と、リードタイムの境界を、`PurchaseOrder` の `require` で守りました
- 足し算は溢れうるので、**引いて比べ**ました。端の値は、拒否の理由（`LeadTimeBeyondCalendar`）にしました
- 剰余は、証明を重くしました。購入単位を 16 までに区切りました。17 以上は、証明でも性質テストでも、確かめていません
- 証明が、検査する述語と同じ述語を呼ぶと、述語の誤りを見つけられません。**書き方の違う確かめ方**が、見つけました

次の第 6 章からは、並行性です。第 4 章の在庫の引当を、2 つのリクエストが同時に行うと、何が起きるか。TLA+・SPIN のモデルと、Kotlin の実装を、突き合わせます。
