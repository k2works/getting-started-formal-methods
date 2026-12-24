# 第 2 章 値オブジェクトと Result：不正な値を作らせない

約束事 INV-03「数量は正である」を守ります。数量・品質維持日数・購入単位・リードタイムを**値オブジェクト**にし、不正な値をそもそも作れなくします。外部から来る数値は `Result` で受けます。この章でも、第 1 章と同じく整数の端が出てきます。今度は掛け算です。

## この章の地図

```plantuml
@startuml
title 第 2 章で作るもの

rectangle "bouquet-domain（cargo・Kani・Verus が同じソースを読む）" {
  [Quantity\nShelfLifeDays\nPurchaseUnit\nLeadTimeDays] as V
  [Item] as I
  [Composition\nrequired_items] as C
}
V --> I
V --> C
note right of V
  private なフィールド
  + 唯一の入口 new
  + type_invariant
end note
@enduml
```

| 概念 | コード |
| :-- | :-- |
| 要求 INV-03（出典 BR-03） | `Quantity::new` と、`Quantity` の `type_invariant` |
| 外部入力の受け口 | `Quantity::new(i64) -> Result<Quantity, ProductError>` |
| 商品構成（BR-04、仮定 A-4・A-5） | `Composition::new`（空と重複を拒否） |
| 必要量の計算 | `Composition::required_items`（数量 × 個数） |
| 数量の上限（仮定 A-R1） | `MAX_QUANTITY` = 1,000,000 |

前提：第 1 章を読んでいること。Verus の `requires`・`ensures` と、Kani のハーネスの意味が分かれば足ります。

## 準備

第 1 章の道具に、追加はありません。この章から、Verus は**ドメインのクレート全体**を検査します。ドメインのコードは `verus!` の中に書いてあり、通常の `cargo` も、Kani も、同じソースを読みます。そのために、`apps/bouquet-rust/domain/Cargo.toml` の依存に、`vstd`・`verus_builtin`・`verus_builtin_macros`（crates.io）が加わっています。

```bash
cd getting-started-formal-methods/apps/bouquet-rust
cargo test
cargo kani
verus --crate-type=lib domain/src/lib.rs
```

要約は次のとおりです。時間の表示は、実行のたびに変わります。

```text
test result: ok. 54 passed; 0 failed; ...
Complete - 7 successfully verified harnesses, 0 failures, 7 total.
verification results:: 152 verified, 0 errors
```

## 予想する

手を動かす前に、次を紙に書いてください。答えはこの章の最後の「予想の答え合わせ」にあります。

1. `Quantity::new(0)` と `Quantity::new(-1)` は、何を返しますか
2. 数量の上限を 1,000,000 にしたとき、`Quantity::new(1_000_000)` と `Quantity::new(1_000_001)` は、何を返しますか
3. 数量の上限を 10,000,000,000（10¹⁰）にしたら、「数量 × 個数」を `u64` で計算しても、桁あふれしないでしょうか。上限が 1,000,000 なら、どうでしょう
4. 上限の境界の `>` を、うっかり `>=` に書き換えたとします。次の 3 つは、それぞれ「通る」「落ちる」のどちらでしょう。(a) `cargo test`、(b) Kani、(c) Verus
5. 必要量の計算 `q * n` を、うっかり `q + n` に書き換えたとします。同じ 3 つは、どうなるでしょう
6. 4 の場合、`cargo test` は何件落ちるでしょうか。「落ちたテストの名前」から、何が分かるでしょうか

## 考え方

### 不正な値を作らせない 3 つの層

| 層 | 道具 | 何が言えるか |
| :-- | :-- | :-- |
| 型 | private なフィールドと `new` | 値を作る入口が 1 つしかない（`Quantity { value: 0 }` と書けるのは、同じモジュールの中だけ） |
| 不変条件 | Verus の `type_invariant` | **すべての** `Quantity` が、1 以上 100 万以下である（入口以外から作られないことの証明） |
| 入力の網羅 | Kani・proptest | `new` が、どんな `i64` でも、範囲の内側だけを受け入れる |

型だけだと、「入口が 1 つ」を、モジュールの中の人が守っているだけです。Verus の `type_invariant` は、モジュールの中の人が不変条件を壊す書き方をしても、証明が落ちます。

### `Result` を返す理由

外部から来る数値（画面の入力、ファイルの値）は、不正かもしれません。`new` は `i64` を受け取り、不正なら `Err(ProductError)` を返します。`Quantity` が `u64` を持つのに、入力を `i64` にしてあるのは、**負の値を入口で拒否する**ためです。`u64` で受けると、`-1` は `u64::MAX` に化けて、入口に届く前に不正が消えます。

### 上限を置く理由

Scala 版の数量は `BigInt` で、上限がありません。Rust の整数は端があり、必要量の計算（花束 n 個の数量 × 単品の数量）が桁あふれしえます。上限を置くか、`checked_mul` で桁あふれを `Err` にするか、どちらかを選びます。この連載は、**上限を置く**ほうを選びました（仮定 A-R1：1 以上 1,000,000 以下。業務の上限ではなく、桁あふれを避けるための仮定です）。上限 × 上限 = 10¹² は、`u64` の最大値（約 1.8 × 10¹⁹）に収まります。

## プログラミング

### 1. 数量（Red → Green）

まず、テストを書いて、落ちるのを見ます。`Quantity::new` が無いので、コンパイルが通りません。これが Red です。次に、最小の実装で通します。

```rust
/// 数量の上限（仮定 A-R1）。「数量 × 個数」が `u64` に収まるように置く（上限 × 上限 = 10¹²）。
pub const MAX_QUANTITY: u64 = 1_000_000;

/// 識別子。永続化の採番はドメインの外で行うので、値の制約は置かない。
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct ItemId(pub u64);

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct ProductId(pub u64);

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct SupplierId(pub u64);

/// unit-product で外部入力を拒否する理由。
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ProductError {
    NonPositiveQuantity,
    QuantityTooLarge,
    NonPositiveShelfLife,
    NonPositivePurchaseUnit,
    NegativeLeadTime,
    EmptyComposition,
    DuplicateItem(ItemId),
}

/// 数量。INV-03: 数量は正である（1 以上 `MAX_QUANTITY` 以下）。
/// フィールドは private。生成は `new` だけを通す（外部入力は `Result` で受ける）。
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Quantity {
    value: u64,
}

impl Quantity {
    #[verifier::type_invariant]
    spec fn well_formed(self) -> bool {
        0 < self.value <= MAX_QUANTITY
    }

    pub closed spec fn spec_value(self) -> u64 {
        self.value
    }

    pub fn new(value: i64) -> (r: Result<Quantity, ProductError>)
        ensures
            value <= 0 ==> r == Err::<Quantity, ProductError>(ProductError::NonPositiveQuantity),
            value > MAX_QUANTITY ==> r == Err::<Quantity, ProductError>(ProductError::QuantityTooLarge),
            0 < value <= MAX_QUANTITY ==> (r is Ok && r->Ok_0.spec_value() == value),
    {
        if value <= 0 {
            Err(ProductError::NonPositiveQuantity)
        } else if value > MAX_QUANTITY as i64 {
            Err(ProductError::QuantityTooLarge)
        } else {
            Ok(Quantity { value: value as u64 })
        }
    }

    pub fn get(&self) -> (r: u64)
        ensures
            r == self.spec_value(),
            0 < r <= MAX_QUANTITY,
    {
        proof {
            use_type_invariant(self);
        }
        self.value
    }
}
```

`#[verifier::type_invariant]` の `well_formed` が、不変条件です。`new` の `ensures` は、入力の範囲ごとに、結果を言い切っています。`get` は、不変条件を `use_type_invariant` で取り出し、「取り出した値は 1 以上 100 万以下」を事後条件にしています。

例示テストです。

```rust
#[test]
fn quantity_accepts_one_and_the_upper_bound() {
    assert_eq!(Quantity::new(1).unwrap().get(), 1);
    assert_eq!(Quantity::new(MAX_QUANTITY as i64).unwrap().get(), MAX_QUANTITY);
}

#[test]
fn quantity_rejects_zero_and_negative() {
    assert_eq!(Quantity::new(0), Err(ProductError::NonPositiveQuantity));
    assert_eq!(Quantity::new(-1), Err(ProductError::NonPositiveQuantity));
    assert_eq!(Quantity::new(i64::MIN), Err(ProductError::NonPositiveQuantity));
}

#[test]
fn quantity_rejects_more_than_the_upper_bound() {
    assert_eq!(Quantity::new(MAX_QUANTITY as i64 + 1), Err(ProductError::QuantityTooLarge));
    assert_eq!(Quantity::new(i64::MAX), Err(ProductError::QuantityTooLarge));
}

#[test]
fn shelf_life_and_purchase_unit_need_one_or_more() {
    assert_eq!(ShelfLifeDays::new(1).unwrap().get(), 1);
    assert_eq!(ShelfLifeDays::new(0), Err(ProductError::NonPositiveShelfLife));
    assert_eq!(PurchaseUnit::new(1).unwrap().get(), 1);
    assert_eq!(PurchaseUnit::new(-1), Err(ProductError::NonPositivePurchaseUnit));
}

#[test]
fn lead_time_allows_same_day_arrival() {
    assert_eq!(LeadTimeDays::new(0).unwrap().get(), 0);
    assert_eq!(LeadTimeDays::new(-1), Err(ProductError::NegativeLeadTime));
}
```

`cargo test` の出力です。

```text
running 16 tests
test product::composition::tests::a_composition_is_made_of_items_and_quantities ... ok
test product::composition::tests::one_bouquet_needs_the_composition_itself ... ok
test product::composition::tests::an_empty_composition_is_rejected ... ok
test product::composition::tests::the_largest_order_does_not_overflow ... ok
test product::composition::tests::the_same_item_twice_is_rejected ... ok
test product::composition::tests::two_bouquets_need_twice_the_quantities ... ok
test product::item::tests::a_valid_item_has_exactly_one_supplier ... ok
test product::item::tests::the_first_invalid_attribute_is_reported ... ok
test product::values::tests::lead_time_allows_same_day_arrival ... ok
test product::values::tests::quantity_accepts_one_and_the_upper_bound ... ok
test product::values::tests::quantity_rejects_more_than_the_upper_bound ... ok
test product::values::tests::quantity_rejects_zero_and_negative ... ok
test product::values::tests::shelf_life_and_purchase_unit_need_one_or_more ... ok
test product::composition::tests::required_total_is_composition_total_times_bouquets ... ok
test product::composition::tests::a_duplicate_item_is_rejected_wherever_it_appears ... ok
test product::values::tests::quantity_new_succeeds_exactly_inside_the_range ... ok
test result: ok. 16 passed; 0 failed; 0 ignored; 0 measured; 3 filtered out; finished in 0.01s
```

### 2. 入力の全域を調べる

proptest で、-2,000,000 から 2,000,000 の範囲の入力に対して、「`new` が成功する ⇔ 1 以上 100 万以下」を調べます。

```rust
#[test]
fn quantity_new_succeeds_exactly_inside_the_range(n in -2_000_000i64..=2_000_000) {
    let ok = Quantity::new(n).is_ok();
    prop_assert_eq!(ok, 1 <= n && n <= MAX_QUANTITY as i64);
}
```

Kani で、`i64` の**全域**を調べます。

```rust
#[kani::proof]
fn quantity_new_succeeds_exactly_inside_the_range() {
    let n: i64 = kani::any();
    let ok = Quantity::new(n).is_ok();
    assert!(ok == (1 <= n && n <= MAX_QUANTITY as i64));
}
```

### 3. 商品構成（空と重複を拒否する）

商品（花束）は、単品と数量の組合せです。仮定 A-4・A-5 により、構成は空にできず、同じ単品は 1 回だけ出ます。Scala 版は、`require` と再帰の関数で書きました。Rust 版は、二重ループです。

```rust
#[verifier::type_invariant]
spec fn well_formed(self) -> bool {
    self.lines.len() > 0 && forall|i: int, j: int|
        0 <= i < j < self.lines.len() ==> (#[trigger] self.lines[i]).item != (#[trigger] self.lines[j]).item
}

pub closed spec fn spec_lines(self) -> Seq<CompositionLine> {
    self.lines@
}

pub fn new(product: ProductId, lines: Vec<CompositionLine>) -> (r: Result<Composition, ProductError>)
    ensures
        lines.len() == 0 ==> r == Err::<Composition, ProductError>(ProductError::EmptyComposition),
        r is Ok ==> r->Ok_0.spec_lines() == lines@,
        r is Ok <==> (lines.len() > 0 && forall|i: int, j: int|
            0 <= i < j < lines.len() ==> (#[trigger] lines[i]).item != (#[trigger] lines[j]).item),
{
    if lines.len() == 0 {
        return Err(ProductError::EmptyComposition);
    }
    let n = lines.len();
    let mut i = 0usize;
    while i < n
        invariant
            n == lines.len(),
            i <= n,
            forall|a: int, b: int| 0 <= a < b < n && a < i ==> (#[trigger] lines[a]).item != (#[trigger] lines[b]).item,
        decreases n - i,
    {
        let mut j = i + 1;
        while j < n
            invariant
                n == lines.len(),
                i < n,
                i + 1 <= j <= n,
                forall|a: int, b: int| 0 <= a < b < n && a < i ==> (#[trigger] lines[a]).item != (#[trigger] lines[b]).item,
                forall|b: int| i < b < j ==> (#[trigger] lines[b]).item != lines[i as int].item,
            decreases n - j,
        {
            if lines[i].item.0 == lines[j].item.0 {
                return Err(ProductError::DuplicateItem(lines[i].item));
            }
            j += 1;
        }
        i += 1;
    }
    Ok(Composition { product, lines })
}
```

`well_formed` は「行が 1 つ以上で、どの 2 行も単品が違う」です。`new` の `ensures` の最後の行は、「`Ok` を返す ⇔ この条件が成り立つ」と言い切っています。二重ループの不変条件（`invariant`）が、「ここまでの行は、すでに重複がない」を保っています。

### 4. 必要量の計算と、掛け算の端（Red → Green）

花束を n 個作るのに必要な単品の数量は、構成の数量 × n です。上限を置いたので、桁あふれしないはずです。ところが、Verus は、補題なしでは通しません。

```text
error: possible arithmetic underflow/overflow
   --> domain/src/product/composition.rs:121:66
121 |             out.push(RequiredLine { item: lines[i].item, amount: q * n });
    |                                                                  ^^^^^
verification results:: 61 verified, 1 errors
error: aborting due to 1 previous error
```

Verus は、`q * n`（`q` も `n` も 100 万以下）の積が `u64` に収まることを、そのままでは証明できません。掛け算は、ソルバにとって**非線形**で、不得意な演算です。補題 `lemma_mul_upper_bound` を呼んで、「`q` ≤ 100 万、`n` ≤ 100 万なら、`q * n` ≤ 100 万 × 100 万」を教えます。

```rust
pub fn required_items(&self, bouquets: &Quantity) -> (r: Vec<RequiredLine>)
    ensures
        r.len() == self.spec_lines().len(),
        forall|k: int| 0 <= k < r.len() ==> (#[trigger] r[k]).item == self.spec_lines()[k].item,
        forall|k: int| 0 <= k < r.len() ==>
            (#[trigger] r[k]).amount == self.spec_lines()[k].quantity.spec_value() * bouquets.spec_value(),
{
    let lines = self.lines();
    let n = bouquets.get();
    let mut out: Vec<RequiredLine> = Vec::new();
    let mut i = 0usize;
    while i < lines.len()
        invariant
            i <= lines.len(),
            out.len() == i,
            n == bouquets.spec_value(),
            0 < n <= MAX_QUANTITY,
            lines@ == self.spec_lines(),
            forall|k: int| 0 <= k < i ==> (#[trigger] out[k]).item == lines[k].item,
            forall|k: int| 0 <= k < i ==> (#[trigger] out[k]).amount == lines[k].quantity.spec_value() * n,
        decreases lines.len() - i,
    {
        let q = lines[i].quantity.get();
        proof {
            lemma_mul_upper_bound(q as int, MAX_QUANTITY as int, n as int, MAX_QUANTITY as int);
        }
        out.push(RequiredLine { item: lines[i].item, amount: q * n });
        i += 1;
    }
    out
}
```

`proof { … }` の中は、実行時には消える、証明のためだけのコードです。これで、Verus は通ります。

```text
verification results:: 62 verified, 0 errors
```

同じ箇所を、Kani は補題なしで通します。上の補題を消した状態の Kani の結果です。

```text
Manual Harness Summary:
Complete - 3 successfully verified harnesses, 0 failures, 3 total.
```

Kani は、値を記号で持ち、ソルバに全部を調べさせます。非線形の積も、**範囲が小さいときは**そのまま扱えます。その代わり、構成の行数を区切ります。

```rust
/// 2 行の構成（行数は 2 に区切る）。任意の数量・個数で、必要量は数量 × 個数になり、桁あふれしない
#[kani::proof]
#[kani::unwind(4)]
fn required_items_is_quantity_times_bouquets_for_two_lines() {
    let q1: i64 = kani::any();
    let q2: i64 = kani::any();
    let n: i64 = kani::any();
    let (Ok(a), Ok(b), Ok(bouquets)) = (Quantity::new(q1), Quantity::new(q2), Quantity::new(n)) else { return };
    let lines = vec![
        CompositionLine { item: ItemId(1), quantity: a },
        CompositionLine { item: ItemId(2), quantity: b },
    ];
    let c = Composition::new(ProductId(1), lines).unwrap();
    let r = c.required_items(&bouquets);
    assert!(r[0].amount == q1 as u64 * n as u64);
    assert!(r[1].amount == q2 as u64 * n as u64);
}
```

このハーネスは、**2 行の構成**だけを調べます。3 行以上は、調べていません。Verus の `required_items` の事後条件は、行数に上限がなく、「どの行も数量 × 個数」と言い切っています。

必要量のテストです。

```rust
#[test]
fn two_bouquets_need_twice_the_quantities() {
    let c = Composition::new(ProductId(1), vec![line(1, 3), line(2, 5)]).unwrap();
    let r = c.required_items(&Quantity::new(2).unwrap());
    assert_eq!(amounts(&r), vec![(1, 6), (2, 10)]);
}

#[test]
fn one_bouquet_needs_the_composition_itself() {
    let c = Composition::new(ProductId(1), vec![line(1, 3), line(2, 5)]).unwrap();
    let r = c.required_items(&Quantity::new(1).unwrap());
    assert_eq!(amounts(&r), vec![(1, 3), (2, 5)]);
}

#[test]
fn the_largest_order_does_not_overflow() {
    let c = Composition::new(ProductId(1), vec![line(1, MAX_QUANTITY as i64)]).unwrap();
    let r = c.required_items(&Quantity::new(MAX_QUANTITY as i64).unwrap());
    assert_eq!(r[0].amount, 1_000_000_000_000);
}
```

```rust
#[test]
fn required_total_is_composition_total_times_bouquets(
    quantities in proptest::collection::vec(1i64..=1000, 1..8),
    n in 1i64..=1000,
) {
    let lines: Vec<_> = quantities.iter().enumerate().map(|(i, q)| line(i as u64, *q)).collect();
    let c = Composition::new(ProductId(1), lines).unwrap();
    let required = c.required_items(&Quantity::new(n).unwrap());
    let total: u64 = required.iter().map(|l| l.amount).sum();
    prop_assert_eq!(total, quantities.iter().sum::<i64>() as u64 * n as u64);
}
```

### 予想の答え合わせ

| 予想 | 答え |
| :-- | :-- |
| 1 | どちらも `Err(ProductError::NonPositiveQuantity)` |
| 2 | `new(1_000_000)` は `Ok`、`new(1_000_001)` は `Err(ProductError::QuantityTooLarge)` |
| 3 | 10¹⁰ × 10¹⁰ = 10²⁰ は `u64` の最大値（約 1.8 × 10¹⁹）を超えるので、**桁あふれしうる**。上限 100 万なら、積は 10¹² で収まる |
| 4 | 次の「壊してみる」で確かめます。(a)(b)(c) のどれも落ちます |
| 5 | 同じく、3 つとも落ちます。ただし、**何が教えてくれるか**が違います |
| 6 | 2 件（`the_largest_order_does_not_overflow` と `quantity_accepts_one_and_the_upper_bound`）。どちらも、**上限ちょうどの値**を使うテストです。境界の値を試すテストだけが、境界のずれを見つけます |

### 壊してみる

**境界の `>` を `>=` にする。** `cargo test` の結果です。

```text
test product::composition::tests::the_largest_order_does_not_overflow ... FAILED
test product::values::tests::quantity_accepts_one_and_the_upper_bound ... FAILED
thread 'product::composition::tests::the_largest_order_does_not_overflow' (4632) panicked at domain/src/product/composition.rs:140:81:
thread 'product::values::tests::quantity_accepts_one_and_the_upper_bound' (4638) panicked at domain/src/product/values.rs:198:55:
test result: FAILED. 14 passed; 2 failed; 0 ignored; 0 measured; 3 filtered out; finished in 0.01s
```

Kani の結果です。

```text
Check 2: product::values::proofs::quantity_new_succeeds_exactly_inside_the_range.panic.1
	 - Status: FAILURE
	 - Description: "assertion failed: ok == (1 <= n && n <= MAX_QUANTITY as i64)"
Complete - 2 successfully verified harnesses, 1 failures, 3 total.
```

Verus の結果です。

```text
error: postcondition not satisfied
  --> domain/src/product/values.rs:52:13
52 |               0 < value <= MAX_QUANTITY ==> (r is Ok && r->Ok_0.spec_value() == value),
53 |       {
54 | /         if value <= 0 {
55 | |             Err(ProductError::NonPositiveQuantity)
56 | |         } else if value >= MAX_QUANTITY as i64 {
57 | |             Err(ProductError::QuantityTooLarge)
58 | |         } else {
59 | |             Ok(Quantity { value: value as u64 })
60 | |         }
verification results:: 61 verified, 1 errors
error: aborting due to 1 previous error
```

proptest の性質テスト `quantity_new_succeeds_exactly_inside_the_range` は、この変異を検出できていません（落ちたのは例示テストの 2 件です）。範囲 ±2,000,000 から乱数で選ぶので、**ちょうど 1,000,000 の 1 点**を選ぶ確率は低いからです。第 1 章の「proptest は端を見逃す」の再現です。

**`q * n` を `q + n` にする。** 3 つとも落ちます。

```text
test product::composition::tests::one_bouquet_needs_the_composition_itself ... FAILED
test product::composition::tests::the_largest_order_does_not_overflow ... FAILED
test product::composition::tests::two_bouquets_need_twice_the_quantities ... FAILED
test product::composition::tests::required_total_is_composition_total_times_bouquets ... FAILED
test result: FAILED. 12 passed; 4 failed; 0 ignored; 0 measured; 3 filtered out; finished in 0.01s
```

```text
      2 	 - Status: FAILURE
      1 Complete - 2 successfully verified harnesses, 1 failures, 3 total.
```

```text
error: invariant not satisfied at end of loop body
   --> domain/src/product/composition.rs:117:17
verification results:: 61 verified, 1 errors
error: aborting due to 1 previous error
```

Verus は、`required_items` の事後条件（`数量 × 個数`）を言い切っているので、ループの不変条件が保てないと指摘します。

## 規則で言うと

| 項目 | 保証すること | 保証しないこと |
| :-- | :-- | :-- |
| Verus（`Quantity`） | すべての `Quantity` は 1 以上 100 万以下。`new` は範囲ごとの結果を言い切る | 100 万という値が業務として妥当か（仮定 A-R1） |
| Verus（`Composition`） | `new` が `Ok` ⇔ 空でなく重複がない。`required_items` は行数に上限なく、どの行も数量 × 個数で、桁あふれしない | 単品の ID が実在するか（`ItemId` は、値の制約を置いていない） |
| Kani | `Quantity::new` は、`i64` の全域で、範囲内だけを受け入れる。2 行の構成で、必要量が数量 × 個数になる | 3 行以上の構成（ハーネスは 2 行） |
| proptest | 調べた入力で成り立つ | 範囲外の入力と、境界の 1 点（この章の測定では、境界の変異を検出できなかった） |

**このモデルが成り立たない場面**：花束の注文数が 100 万を超える業務（卸売りなど）が出てきたら、上限 A-R1 を変えるか、`checked_mul` で `Err` を返す方式に変えます。どちらも、`Quantity` を使うすべての箇所の見直しになります。

## 練習問題

1. 上限 `MAX_QUANTITY` を 10,000,000,000 に変えて、`verus --crate-type=lib domain/src/lib.rs` を実行してください。どこが落ちますか。それはなぜですか
2. `RequiredLine.amount` を `u64` から `u32` に変えると、何が起きますか。上限 100 万のままで、どこが落ちるでしょうか
3. `Composition::new` の二重ループの内側の `invariant` を 1 行消すと、Verus は何と言いますか
4. `LeadTimeDays::new` は 0 を受け入れます。リードタイム 0（当日入荷）を拒否するには、どこを変え、どのテストが落ちますか

<details>
<summary>ヒント</summary>

1. 上限 × 上限が `u64` に収まらないので、`lemma_mul_upper_bound` を使っても、積が `u64` に収まる証明ができません（`possible arithmetic underflow/overflow`）。この連載では実行して確かめていません。手元で試してください
2. 必要量の最大は 10¹² で、`u32` の最大値（約 4.3 × 10⁹）を超えます。Verus は、`amount` の型に収まらないことを、桁あふれとして指摘するはずです。試して確かめてください
3. 消す行によって、「ループの開始時に不変条件が成り立たない」「ループの終わりで成り立たない」「事後条件が成り立たない」のどれかになります。どの行が、何を支えているかを確かめてください
4. `new` の `value < 0` を `value <= 0` にし、事後条件も合わせます。`lead_time_allows_same_day_arrival` が落ちます

</details>

## まとめ

- 数量・品質維持日数・購入単位・リードタイムを、private なフィールドと `new` の**唯一の入口**で作り、外部入力は `Result` で受けました
- Verus の `type_invariant` で、「すべての `Quantity` は 1 以上 100 万以下」を証明しました。入口が守られているだけでなく、中の人が壊す書き方もできません
- 数量 × 個数は、上限を置いても、Verus には**補題が要りました**。Kani は補題なしで通しますが、行数を区切ります。どちらも、保証の範囲が違います
- proptest は、境界の 1 点を見逃しました。境界は、例示テストと Kani・Verus に任せます

次の第 3 章では、受注の状態遷移（Decider）を書きます。出荷が多くて 1 回であること（INV-09）を、所有権で防げる範囲と、Verus で証明する範囲に分けて見ます。
