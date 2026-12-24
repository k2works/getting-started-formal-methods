# 第 5 章 発注と購入単位：整数の端は、足し算と割り算にも出る

約束事 INV-04「発注の数量は購入単位の倍数」と INV-05「入荷予定日は、発注日 + リードタイム以降」を守ります。どちらも、一行で書けます。その一行に、Rust の整数の端（足し算の桁あふれ、割り算の 0）が潜んでいます。この章は、**誤実装が 3 つの道具に、どう見つかるか（見つからないか）**を並べて見ます。

## この章の地図

```plantuml
@startuml
title 第 5 章で作るもの

[is_multiple\nINV-04] as M
[meets_lead_time\nINV-05] as L
[place_order\n両方を満たすときだけ受理] as P

M --> P
L --> P
@enduml
```

| 概念 | コード |
| :-- | :-- |
| INV-04 数量は購入単位の倍数 | `is_multiple`（`%`） |
| INV-05 入荷予定日は発注日 + リードタイム以降 | `meets_lead_time`（日付の足し算） |
| 受理の条件（過剰に拒否しない） | `place_order` の事後条件（`<==>`） |

前提：第 2 章で、`PurchaseUnit` が 1 以上の型であることを読んでいること。

## 準備

```bash
cd getting-started-formal-methods/apps/bouquet-rust
cargo test
cargo kani
verus --crate-type=lib domain/src/lib.rs
```

```text
test result: ok. 74 passed; 0 failed; ...
Complete - 7 successfully verified harnesses, 0 failures, 7 total.
verification results:: 176 verified, 0 errors
```

## 予想する

1. `quantity % unit` で、`unit` が 0 だと、どうなりますか。この連載の `PurchaseUnit` では、起きますか
2. 発注日 + リードタイムを、`i64` の足し算で書くと、どこで桁あふれしますか。proptest で、日付を -1000 から 1100 までの範囲から選ぶと、見つかりますか
3. 足し算を `i128` に変えると、新しい失敗（日付が範囲外）を足す必要はありますか
4. `%` を、うっかり `/` に書き換えたとします。`cargo test`・Kani・Verus は、見つけますか

## 考え方

### 割り算の 0 は、型が防ぐ

`PurchaseUnit` は、第 2 章で、1 以上の値だけを持つ型にしました。だから、`quantity % unit` の `unit` は、0 になりえません。Verus は、`get()` の事後条件（1 以上）から、これを知っています。

```rust
/// INV-04: 数量は購入単位の倍数。
pub open spec fn multiple_of(quantity: Quantity, unit: PurchaseUnit) -> bool {
    quantity.spec_value() % unit.spec_value() == 0
}

pub fn is_multiple(quantity: Quantity, unit: PurchaseUnit) -> (r: bool)
    ensures
        r == multiple_of(quantity, unit),
{
    // 購入単位は 1 以上（型）。0 での割り算は起きない
    quantity.get() % unit.get() == 0
}
```

型が防いでいる範囲を、**型の外から**書き換えると、割り算の 0 は戻ってきます。たとえば、購入単位を `u64` の素の値で受けると、`% 0` のパニックを防ぐ検査を、自分で書くことになります。

### 足し算の桁あふれは、型では防げない

`ordered_on`（`i64`）に `lead_time`（`u64`）を足します。`i64` の足し算は、端（`i64::MAX` の近く）で桁あふれします。`i128` で足せば、両方の最大値を足しても収まるので、桁あふれしません。

```rust
/// INV-05: 入荷予定日は発注日 + リードタイム以降。
pub open spec fn lead_time_met(ordered_on: i64, expected_on: i64, lead: LeadTimeDays) -> bool {
    expected_on as int >= ordered_on as int + lead.spec_value() as int
}

/// 日付の足し算は `i128` で行う。`i64` の足し算は、端で桁あふれする。
pub fn meets_lead_time(ordered_on: i64, expected_on: i64, lead: LeadTimeDays) -> (r: bool)
    ensures
        r == lead_time_met(ordered_on, expected_on, lead),
{
    expected_on as i128 >= ordered_on as i128 + lead.get() as i128
}
```

Scala 版は、`BigInt` で足していたので、この穴がありませんでした。Rust 版は、`i128` に広げることで、同じ性質を保ちます。**新しい失敗（日付が範囲外）は要りません**。計画の仮定 A-R4（範囲外なら拒否）は、`i128` にしたので不要になりました。

## プログラミング

### 1. 例示テスト（Red → Green）

```rust
#[test]
fn a_multiple_of_the_unit_is_accepted() {
    assert!(place_order(1, 1, 1, q(30), u(10), lt(2), 100, 102).is_ok());
}

#[test]
fn a_quantity_that_is_not_a_multiple_is_rejected() {
    assert_eq!(
        place_order(1, 1, 1, q(25), u(10), lt(2), 100, 102),
        Err(PurchaseError::QuantityNotMultipleOfUnit)
    );
}

#[test]
fn arrival_on_the_earliest_day_is_accepted() {
    assert!(place_order(1, 1, 1, q(10), u(10), lt(2), 100, 102).is_ok());
}

#[test]
fn arrival_one_day_too_early_is_rejected() {
    assert_eq!(
        place_order(1, 1, 1, q(10), u(10), lt(2), 100, 101),
        Err(PurchaseError::ExpectedBeforeLeadTime { earliest: 102 })
    );
}

#[test]
fn the_latest_order_date_does_not_overflow() {
    assert!(place_order(1, 1, 1, q(10), u(10), lt(5), i64::MAX, i64::MAX).is_err());
}
```

最後のテスト（`the_latest_order_date_does_not_overflow`）が、足し算の端です。

### 2. 発注の登録の検査

```rust
/// 発注。発注時点の購入単位とリードタイムを持つ（ADR 0005）。
///
/// INV-04: 数量は購入単位の倍数。INV-05: 入荷予定日は発注日 + リードタイム以降。
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct PurchaseOrder {
    pub id: u64,
    pub item: u64,
    pub supplier: u64,
    pub quantity: Quantity,
    pub unit: PurchaseUnit,
    pub lead_time: LeadTimeDays,
    pub ordered_on: i64,
    pub expected_on: i64,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum PurchaseError {
    QuantityNotMultipleOfUnit,
    /// `earliest` は、発注日 + リードタイム（`i128` で数える。`i64` に収まるとは限らない）
    ExpectedBeforeLeadTime { earliest: i128 },
}
```

```rust
/// 発注の登録の検査。INV-04・05 を満たすときだけ受理し、満たすなら必ず受理する（過剰に拒否しない）。
pub fn place_order(
    id: u64,
    item: u64,
    supplier: u64,
    quantity: Quantity,
    unit: PurchaseUnit,
    lead_time: LeadTimeDays,
    ordered_on: i64,
    expected_on: i64,
) -> (r: Result<PurchaseOrder, PurchaseError>)
    ensures
        r is Ok <==> (multiple_of(quantity, unit) && lead_time_met(ordered_on, expected_on, lead_time)),
        r is Ok ==> r->Ok_0.quantity == quantity && r->Ok_0.unit == unit,
{
    if !is_multiple(quantity, unit) {
        Err(PurchaseError::QuantityNotMultipleOfUnit)
    } else if !meets_lead_time(ordered_on, expected_on, lead_time) {
        Err(PurchaseError::ExpectedBeforeLeadTime { earliest: ordered_on as i128 + lead_time.get() as i128 })
    } else {
        Ok(PurchaseOrder { id, item, supplier, quantity, unit, lead_time, ordered_on, expected_on })
    }
}
```

事後条件の `r is Ok <==> (...)` が、「INV-04・05 を満たすときだけ受理し、満たすなら必ず受理する（過剰に拒否しない）」です。`==>` ではなく `<==>` で書くのが、ポイントです。何でも拒否する実装は、`==>` だけなら通ってしまいます。

```text
verification results:: 152 verified, 0 errors
```

### 3. 性質テストと Kani

```rust
proptest! {
    #[test]
    fn accepted_exactly_when_both_invariants_hold(
        quantity in 1i64..1000, unit in 1i64..50, lead in 0i64..30, ordered in -1000i64..1000, expected in -1000i64..1100,
    ) {
        let r = place_order(1, 1, 1, q(quantity), u(unit), lt(lead), ordered, expected);
        prop_assert_eq!(r.is_ok(), quantity % unit == 0 && expected >= ordered + lead);
    }
}
```

```rust
#[cfg(kani)]
mod proofs {
    use super::*;

    /// INV-05：あらゆる日付とリードタイムで、受理される ⇔ 入荷予定日 >= 発注日 + リードタイム
    ///
    /// 数量と購入単位は 1（どんな数量も受理される値）に固定して、剰余を探索に入れない。
    #[kani::proof]
    fn lead_time_check_is_exact_for_every_date() {
        let lead: i64 = kani::any();
        let ordered: i64 = kani::any();
        let expected: i64 = kani::any();
        let Ok(lead) = LeadTimeDays::new(lead) else { return };
        let one = Quantity::new(1).unwrap();
        let unit = PurchaseUnit::new(1).unwrap();
        let r = place_order(1, 1, 1, one, unit, lead, ordered, expected);
        assert!(r.is_ok() == (expected as i128 >= ordered as i128 + lead.get() as i128));
    }

    /// INV-04：数量 1000 以下・購入単位 100 以下の、すべての組で、`is_multiple` は剰余が 0 のとき真
    ///
    /// 64 ビットの剰余を、あらゆる値で探索させると終わらないので、範囲を区切る。
    #[kani::proof]
    fn multiple_check_is_exact_for_small_values() {
        let quantity: i64 = kani::any();
        let unit: i64 = kani::any();
        kani::assume(quantity <= 1000 && unit <= 100);
        let (Ok(quantity), Ok(unit)) = (Quantity::new(quantity), PurchaseUnit::new(unit)) else { return };
        assert!(is_multiple(quantity, unit) == (quantity.get() % unit.get() == 0));
        // 空振りしないことの確認：倍数の場合と、倍数でない場合の両方に、実際に到達する
        kani::cover!(quantity.get() % unit.get() == 0);
        kani::cover!(quantity.get() % unit.get() != 0);
    }
}
```

```text
Verification Time: 0.44468412s
Complete - 1 successfully verified harnesses, 0 failures, 1 total.
Verification Time: 0.99305004s
Complete - 1 successfully verified harnesses, 0 failures, 1 total.
```

Kani のハーネスは、**2 つに分けてあります**。1 つにまとめて、数量・購入単位・日付を、すべて記号にすると、剰余の探索が重く、500 秒で打ち切っても終わりませんでした。

```text
cargo kani --harness place_order_accepts_exactly_when_both_invariants_hold   （数量・購入単位・リードタイム・日付をすべて記号にし、購入単位 1000 以下）
500 秒で打ち切り。終わらなかった（Runtime decision procedure の後、SAT の探索が続いた）
```

日付と 0 以上のリードタイムは、全域で調べ（足し算の端が、ここにあります）、剰余は、数量 1000 以下・購入単位 100 以下の範囲に区切りました。**区切った範囲しか、言っていません**。

### 予想の答え合わせ

| 予想 | 答え |
| :-- | :-- |
| 1 | `% 0` はパニックする。この連載では、`PurchaseUnit` が 1 以上の型なので、起きない |
| 2 | 桁あふれは `i64::MAX` の近くだけ。-1000 から 1100 の範囲を選ぶ proptest は、**見つけられない**。例示テストと、Kani・Verus が見つける |
| 3 | 要らない。`i128` なら、桁あふれしないので、拒否する理由がない |
| 4 | 3 つとも見つける（下の「壊してみる」） |

### 壊してみる

**足し算を `i64` に戻す。**

```text
test purchase::order::tests::the_latest_order_date_does_not_overflow ... FAILED
thread 'the_latest_order_date_does_not_overflow' panicked at domain/src/purchase/order.rs:56:20:
attempt to add with overflow
test result: FAILED. 6 passed; 1 failed
```

```text
lead_time_check_is_exact_for_every_date: FAILURE  "attempt to add with overflow"
multiple_check_is_exact_for_small_values: SUCCESSFUL
```

```text
error: postcondition not satisfied
error: possible arithmetic underflow/overflow
verification results:: 151 verified, 1 errors
error: aborting due to 2 previous errors
```

例示テストは、桁あふれのパニックで落ちます。Kani は、日付を全域で調べるので、桁あふれを見つけます（剰余のハーネスは、足し算を通らないので成功のままです）。Verus は、事後条件と、算術の桁あふれの 2 つを指摘します。**proptest の性質テストは、通ったままです**。日付の範囲が狭いからです。

**`%` を `/` に書き換える。**

```text
test purchase::order::tests::a_multiple_of_the_unit_is_accepted ... FAILED
test purchase::order::tests::accepted_exactly_when_both_invariants_hold ... FAILED
test purchase::order::tests::arrival_on_the_earliest_day_is_accepted ... FAILED
test purchase::order::tests::arrival_one_day_too_early_is_rejected ... FAILED
test result: FAILED. 3 passed; 4 failed; 0 ignored; 0 measured; 42 filtered out; finished in 0.00s
```

```text
lead_time_check_is_exact_for_every_date: FAILURE  "assertion failed: r.is_ok() == (expected as i128 >= ordered as i128 + lead.get() as i128)"
multiple_check_is_exact_for_small_values: FAILURE  "assertion failed: is_multiple(quantity, unit) == (quantity.get() % unit.get() == 0)"
```

```text
error: postcondition not satisfied
verification results:: 151 verified, 1 errors
error: aborting due to 1 previous error
```

こちらは 3 つとも見つけます。Kani は、2 つのハーネスの両方が落ちます。

## cargo-mutants は、この章のコードに効かない

第 1 章で、cargo-mutants は、`ship_date` の変異を数えました。この連載のドメインは、`verus!` の中に書いてあり、cargo-mutants は、**その中を変異させません**。

```text
order/decider.rs:501:9: replace proofs::at_most_one_shipment_in_three_commands with ()
order/decider.rs:505:17: delete match arm 0 in proofs::at_most_one_shipment_in_three_commands
order/decider.rs:513:17: delete match arm 1 in proofs::at_most_one_shipment_in_three_commands
order/decider.rs:504:51: replace % with / in proofs::at_most_one_shipment_in_three_commands
order/decider.rs:504:51: replace % with + in proofs::at_most_one_shipment_in_three_commands
order/decider.rs:523:33: replace += with -= in proofs::at_most_one_shipment_in_three_commands
order/decider.rs:523:33: replace += with *= in proofs::at_most_one_shipment_in_three_commands
order/shipping.rs:23:5: replace ship_date -> Option<ShipDate> with None
order/shipping.rs:23:5: replace ship_date -> Option<ShipDate> with Some(Default::default())
order/shipping.rs:63:9: replace proofs::ship_date_is_the_day_before with ()
order/typestate.rs:19:9: replace TypedOrder<Placed>::place -> Self with Default::default()
order/typestate.rs:32:9: replace TypedOrder<Placed>::ship -> TypedOrder<Shipped> with TypedOrder::new()
order/typestate.rs:32:9: replace TypedOrder<Placed>::ship -> TypedOrder<Shipped> with TypedOrder::from_iter([Default::default()])
order/typestate.rs:32:9: replace TypedOrder<Placed>::ship -> TypedOrder<Shipped> with TypedOrder::new(Default::default())
order/typestate.rs:32:9: replace TypedOrder<Placed>::ship -> TypedOrder<Shipped> with TypedOrder::from(Default::default())
order/typestate.rs:38:9: replace TypedOrder<Shipped>::id -> u64 with 0
order/typestate.rs:38:9: replace TypedOrder<Shipped>::id -> u64 with 1
product/composition.rs:228:9: replace proofs::required_items_is_quantity_times_bouquets_for_two_lines with ()
product/values.rs:247:9: replace proofs::quantity_new_succeeds_exactly_inside_the_range with ()
```

この一覧に、`is_multiple` や `meets_lead_time` はありません（一覧は R-C の開始時点のものです）。上の「壊してみる」は、どちらも**手で**入れた変異です。変異テストの道具が見ない範囲があることを、知っておいてください。

## 規則で言うと

| 項目 | 保証すること | 保証しないこと |
| :-- | :-- | :-- |
| 型（`PurchaseUnit`） | 購入単位は 1 以上なので、`% 0` は起きない | 業務として妥当な購入単位か |
| Verus（`place_order`） | 受理される ⇔ INV-04・05。日付の足し算は桁あふれしない | 購入単位・リードタイムが、単品の値と一致していること（呼び出し側が渡す） |
| Kani | 日付とリードタイムは全域で、受理 ⇔ 入荷予定日の条件。剰余は、数量 1000 以下・購入単位 100 以下で、`is_multiple` ⇔ 剰余が 0 | 数量 1000 超、購入単位 100 超（区切った範囲の外） |
| proptest | 狭い範囲で、受理 ⇔ 両方の条件 | 日付の端（`i64::MAX` の近く） |

**このモデルが成り立たない場面**：発注の重複（同じ ID の再送）、入荷の登録と状態遷移は、この章では書いていません（Scala 版の `decide`・`evolve` 相当）。この連載の Rust 版では、扱いません（第 9 章の application は、受注の 1 ストリームだけです）。

## 練習問題

1. `meets_lead_time` の `i128` を `i64` に戻して、Verus が何と言うか確かめてください
2. `place_order` の事後条件の `<==>` を `==>` に変えます。何でも拒否する実装は、通ってしまいますか
3. Kani のハーネスの `kani::assume(quantity <= 1000 && unit <= 100)` を、`unit <= 1000` に広げると、時間はどう変わりますか
4. リードタイムの上限を 365 日に決めるなら、どこを変え、どのテストが落ちますか

<details>
<summary>ヒント</summary>

1. 本文の「壊してみる」と同じ結果になるはずです
2. `==>` では、「満たすなら受理する」が言えないので、通ってしまいます。試して確かめてください
3. 測っていません。手元で確かめてください
4. `LeadTimeDays::new` の範囲と、`lead_time_allows_same_day_arrival` の隣のテストが関係します

</details>

## まとめ

- 数量が購入単位の倍数であること（`%`）と、入荷予定日が発注日 + リードタイム以降であること（足し算）を、`place_order` の事後条件で `<==>` と言い切りました
- 割り算の 0 は、型（1 以上の `PurchaseUnit`）が防ぎます。足し算の桁あふれは、型では防げないので、`i128` で足しました
- **proptest は、日付の端を見逃しました**。Kani と Verus は、見つけます。剰余は、Kani には重く、範囲を区切りました
- cargo-mutants は、`verus!` の中の変異を数えません。変異は手で入れます

次の第 6 章では、ここまでの検査を、Kani から見直します。
