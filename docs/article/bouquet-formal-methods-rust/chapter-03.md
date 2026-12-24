# 第 3 章 Decider と状態遷移：出荷は多くて 1 回

約束事 INV-09「出荷は多くて 1 回」を守ります。Rust には、状態を**型**で持たせて二重出荷をコンパイルエラーにする道があります。この章は、その道がどこまで届き、どこで届かなくなるかを確かめ、届かない部分を Verus と Kani で受けます。

## この章の地図

```plantuml
@startuml
title 第 3 章で作るもの

[Order・OrderState\nOrderCommand・OrderEvent\nOrderError] as T
[decide\n(state, command) -> Result<Vec<Event>>] as D
[evolve\n(state, event) -> state] as E
[replay\n履歴の再生] as R
[shipped_at_most_once\n（Verus の補題）] as P

T --> D
T --> E
D --> E
E --> R
R --> P
@enduml
```

| 概念 | コード |
| :-- | :-- |
| 要求 INV-09（出典 BR-09） | `decide` の事後条件と、補題 `shipped_at_most_once` |
| 状態遷移 | `evolve`：受注済 → 出荷済、受注済 → 受注済（届け日変更） |
| 約束事 INV-02・INV-08・INV-11 | `PlaceOrder`・`ChangeDeliveryDate` の `decide` |
| 新しい失敗（仮定 A-R2） | `OrderError::DeliveryDateOutOfRange`（第 1 章の `Option` の帰結） |

前提：第 2 章を読んでいること。`Quantity` と、Verus の `ensures`・`type_invariant` が分かれば足ります。

## 準備

```bash
cd getting-started-formal-methods/apps/bouquet-rust
cargo test
cargo kani
verus --crate-type=lib domain/src/lib.rs
```

要約です。

```text
test result: ok. 74 passed; 0 failed; ...
Complete - 7 successfully verified harnesses, 0 failures, 7 total.
verification results:: 176 verified, 0 errors
```

## 予想する

1. 状態を型にした `TypedOrder<Placed>` で、`ship(self)` を 2 回呼ぶと、何が起きますか
2. イベント列を順に適用して状態を作る `replay` の戻り値は、`TypedOrder<…>` で書けますか
3. 「適用できるイベント列の中の `OrderShipped` は、状態が初期か受注済なら 1 以下、出荷済なら 0」を、Kani は何件のコマンドまで調べられますか。Verus は何件まで言えますか
4. `decide` の `Shipped` の分岐が、うっかり `Ok` を返すように壊れたとき、`cargo test`・Kani・Verus は、それぞれ何で気づきますか
5. 上限の式 `ship_budget` の `Placed` を 1 から 0 に書き換えると、どの道具が落ちますか

## 考え方

### Decider と 3 つの関数

Decider は、状態遷移を 3 つの関数に分けます。

| 関数 | 役割 | 失敗するか |
| :-- | :-- | :-- |
| `decide(state, command)` | コマンドを受けて、イベントの列を返す（または拒否する） | する（`Result`） |
| `evolve(state, event)` | イベントを状態に適用する | しない（事前条件 `can_apply`） |
| `replay(state, events)` | 履歴を最初から適用して、状態を再構成する | しない（事前条件 `applicable`） |

Scala 版は、この分け方を ADR 0003 で決めました。Rust 版は、`trait Decider` を**置きません**。理由は Scala 版と同じで、Decider が 1 種類（受注）しかなく、抽象にする利点がないからです。

### 型で防げること

`ship(self)` は、`self` を**消費**します。消費した後の値は、もう使えません。

```rust
pub struct Placed;
pub struct Shipped;

pub struct TypedOrder<S> {
    id: u64,
    state: PhantomData<S>,
}

impl TypedOrder<Placed> {
    pub fn place(id: u64) -> Self {
        TypedOrder { id, state: PhantomData }
    }

    /// `self` を消費する。出荷した後の `Placed` は、もう手元にない。
    ///
    /// ```compile_fail,E0382
    /// use bouquet_domain::order::typestate::TypedOrder;
    ///
    /// let order = TypedOrder::place(1);
    /// let _first = order.ship();
    /// let _second = order.ship();
    /// ```
    pub fn ship(self) -> TypedOrder<Shipped> {
        TypedOrder { id: self.id, state: PhantomData }
    }
}

impl TypedOrder<Shipped> {
    pub fn id(&self) -> u64 {
        self.id
    }
}
```

出荷を 2 回呼ぶと、コンパイルが通りません。

```text
error[E0382]: use of moved value: `order`
  --> domain/examples/double_ship.rs:6:19
   |
 4 |     let order = TypedOrder::place(1);
   |         ----- move occurs because `order` has type `TypedOrder<bouquet_domain::order::typestate::Placed>`, which does not implement the `Copy` trait
 5 |     let _first = order.ship();
   |                        ------ `order` moved due to this method call
 6 |     let _second = order.ship();
   |                   ^^^^^ value used here after move
   |
note: `TypedOrder::<bouquet_domain::order::typestate::Placed>::ship` takes ownership of the receiver `self`, which moves `order`
  --> domain/src/order/typestate.rs:23:17
   |
23 |     pub fn ship(self) -> TypedOrder<Shipped> {
   |                 ^^^^

For more information about this error, try `rustc --explain E0382`.
error: could not compile `bouquet-domain` (example "double_ship") due to 1 previous error
```

テストを 1 つも書かずに、二重出荷が**書けなくなりました**。これが、Rust の所有権が強いところです。

### 型で防げないこと

この書き方には、限りがあります。

1. **状態が型なので、実行時に決まる状態には使えません**。イベント列を再生して状態を作る `replay` は、入力のイベントによって、`Placed` にも `Shipped` にもなります。戻り値の型を 1 つに決められません
2. **Event Sourcing は、状態を持たない**ところから始めます。保存してあるのは、イベントの履歴だけです。履歴が不正でないこと（出荷が 2 回ないこと）は、型では言えません
3. **コマンドの失敗は、実行時のデータ**です。「受け付けていない注文に出荷が来た」は、型の話ではありません

そこで、本体は**実行時の `enum`**（`OrderState`）で書き、INV-09 は、証明とテストで受けます。型は、比較の 1 節にとどめました。

## プログラミング

### 1. 型を決める

```rust
/// 受注。BR-01（1 受注 = 1 届け先 = 1 商品）は、商品・届け先が 1 つずつのフィールドで表す。
/// INV-02（出荷日は届け日の前日）は `Decider` が作るときに保つ。
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Order {
    pub id: u64,
    pub customer: u64,
    pub product: u64,
    pub quantity: Quantity,
    pub destination: u64,
    pub delivery_date: i64,
    pub ship_date: i64,
}

/// 受注の状態。状態モデル：[*] → 受注済 → 出荷済。`Initial` は [*]（まだ受け付けていない）。
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum OrderState {
    Initial,
    Placed(Order),
    Shipped(Order),
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum OrderCommand {
    PlaceOrder {
        order_id: u64,
        customer: u64,
        product: u64,
        quantity: Quantity,
        destination: u64,
        delivery_date: i64,
    },
    Ship { order_id: u64 },
    /// 届け日変更（BUC-04）。`stock_enough` は、変更後の出荷日に花材が足りるか（INV-11）。
    ChangeDeliveryDate { order_id: u64, new_date: i64, stock_enough: bool },
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum OrderEvent {
    OrderPlaced(Order),
    OrderShipped { order_id: u64 },
    DeliveryDateChanged { order_id: u64, new_date: i64, new_ship_date: i64 },
}

/// コマンドを拒否する理由。
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum OrderError {
    AlreadyPlaced { order_id: u64 },
    NotPlaced { order_id: u64 },
    AlreadyShipped { order_id: u64 },
    OrderIdMismatch { expected: u64, actual: u64 },
    InsufficientStock { order_id: u64, ship_date: i64 },
    /// 届け日の前日が表せない（仮定 A-R2。Scala 版にはない失敗）
    DeliveryDateOutOfRange { delivery_date: i64 },
}
```

IDs と日付は、素の整数です。Scala 版は `BigInt` でした。Rust 版は、日付を `i64`（1970-01-01 からの日数）、ID を `u64` にしています。`DeliveryDateOutOfRange` が、第 1 章で見た `i64::MIN` の端の帰結です。

### 2. 仕様を書く（Verus の `spec fn`）

`decide` や `evolve` の前に、「何が正しいか」を、実行されない関数（`spec fn`）で書きます。

```rust
/// event を state に適用できるか（`evolve` の事前条件）。
pub open spec fn can_apply(state: OrderState, event: OrderEvent) -> bool {
    match state {
        OrderState::Initial => event is OrderPlaced,
        OrderState::Placed(o) => match event {
            OrderEvent::OrderShipped { order_id } => order_id == o.id,
            OrderEvent::DeliveryDateChanged { order_id, new_date, new_ship_date } =>
                order_id == o.id && new_ship_date + 1 == new_date,
            _ => false,
        },
        OrderState::Shipped(_) => false,
    }
}

/// 1 つのイベントを適用した状態（仕様）。
pub open spec fn evolve_spec(state: OrderState, event: OrderEvent) -> OrderState {
    match (state, event) {
        (OrderState::Initial, OrderEvent::OrderPlaced(o)) => OrderState::Placed(o),
        (OrderState::Placed(o), OrderEvent::OrderShipped { .. }) => OrderState::Shipped(o),
        (OrderState::Placed(o), OrderEvent::DeliveryDateChanged { new_date, new_ship_date, .. }) =>
            OrderState::Placed(Order { delivery_date: new_date, ship_date: new_ship_date, ..o }),
        _ => state,
    }
}

/// events を順に適用できるか。
pub open spec fn applicable(state: OrderState, events: Seq<OrderEvent>) -> bool
    decreases events.len(),
{
    if events.len() == 0 {
        true
    } else {
        can_apply(state, events[0]) && applicable(evolve_spec(state, events[0]), events.skip(1))
    }
}

/// 履歴の再生（仕様）。
pub open spec fn replay_spec(state: OrderState, events: Seq<OrderEvent>) -> OrderState
    decreases events.len(),
{
    if events.len() == 0 {
        state
    } else {
        replay_spec(evolve_spec(state, events[0]), events.skip(1))
    }
}
```

`applicable(state, events)` は、「`events` を先頭から順に適用でき、途中で止まらない」です。`Seq` の長さで再帰します（`decreases`）。

### 3. `evolve` と `decide`（Red → Green）

先に、例示テストを書いて、落ちるのを見ます。

```rust
#[test]
fn a_placed_order_can_ship() {
    let r = decide(OrderState::Placed(placed_order()), OrderCommand::Ship { order_id: 1 });
    assert_eq!(r, Ok(vec![OrderEvent::OrderShipped { order_id: 1 }]));
}

#[test]
fn an_order_not_yet_placed_cannot_ship() {
    let r = decide(OrderState::Initial, OrderCommand::Ship { order_id: 1 });
    assert_eq!(r, Err(OrderError::NotPlaced { order_id: 1 }));
}

#[test]
fn a_shipped_order_cannot_ship_again() {
    let r = decide(OrderState::Shipped(placed_order()), OrderCommand::Ship { order_id: 1 });
    assert_eq!(r, Err(OrderError::AlreadyShipped { order_id: 1 }));
}

#[test]
fn shipping_another_order_is_a_mismatch() {
    let r = decide(OrderState::Placed(placed_order()), OrderCommand::Ship { order_id: 99 });
    assert_eq!(r, Err(OrderError::OrderIdMismatch { expected: 1, actual: 99 }));
}
```

次に、`evolve` と `decide` を実装します。

```rust
pub fn evolve(state: OrderState, event: OrderEvent) -> (r: OrderState)
    requires
        can_apply(state, event),
    ensures
        r == evolve_spec(state, event),
{
    match (state, event) {
        (OrderState::Initial, OrderEvent::OrderPlaced(o)) => OrderState::Placed(o),
        (OrderState::Placed(o), OrderEvent::OrderShipped { .. }) => OrderState::Shipped(o),
        (OrderState::Placed(o), OrderEvent::DeliveryDateChanged { new_date, new_ship_date, .. }) =>
            OrderState::Placed(Order { delivery_date: new_date, ship_date: new_ship_date, ..o }),
        _ => state,
    }
}
```

```rust
pub fn decide(state: OrderState, command: OrderCommand) -> (r: Result<Vec<OrderEvent>, OrderError>)
    ensures
        r is Ok ==> applicable(state, r->Ok_0@),
        // INV-09（前半）：出荷できるのは受注済の受注だけ
        command is Ship && !(state is Placed) ==> r is Err,
{
    match command {
        OrderCommand::PlaceOrder { order_id, customer, product, quantity, destination, delivery_date } => {
            match state {
                OrderState::Initial => match day_before(delivery_date) {
                    None => Err(OrderError::DeliveryDateOutOfRange { delivery_date }),
                    Some(ship_date) => {
                        let order = Order {
                            id: order_id,
                            customer,
                            product,
                            quantity,
                            destination,
                            delivery_date,
                            ship_date,
                        };
                        let mut events = Vec::new();
                        events.push(OrderEvent::OrderPlaced(order));
                        proof {
                            assert(events@ =~= seq![OrderEvent::OrderPlaced(order)]);
                            assert(events@.skip(1) =~= Seq::<OrderEvent>::empty());
                            reveal_with_fuel(applicable, 2);
                        }
                        Ok(events)
                    },
                },
                _ => Err(OrderError::AlreadyPlaced { order_id }),
            }
        },
        OrderCommand::Ship { order_id } => match state {
            OrderState::Initial => Err(OrderError::NotPlaced { order_id }),
            OrderState::Placed(o) => {
                if o.id == order_id {
                    let mut events = Vec::new();
                    events.push(OrderEvent::OrderShipped { order_id });
                    proof {
                        assert(events@ =~= seq![OrderEvent::OrderShipped { order_id }]);
                        assert(events@.skip(1) =~= Seq::<OrderEvent>::empty());
                            reveal_with_fuel(applicable, 2);
                    }
                    Ok(events)
                } else {
                    Err(OrderError::OrderIdMismatch { expected: o.id, actual: order_id })
                }
            },
            OrderState::Shipped(o) => {
                if o.id == order_id {
                    Err(OrderError::AlreadyShipped { order_id })
                } else {
                    Err(OrderError::OrderIdMismatch { expected: o.id, actual: order_id })
                }
            },
        },
        OrderCommand::ChangeDeliveryDate { order_id, new_date, stock_enough } => match state {
            OrderState::Initial => Err(OrderError::NotPlaced { order_id }),
            OrderState::Placed(o) => {
                if o.id != order_id {
                    Err(OrderError::OrderIdMismatch { expected: o.id, actual: order_id })
                } else {
                    match day_before(new_date) {
                        None => Err(OrderError::DeliveryDateOutOfRange { delivery_date: new_date }),
                        Some(new_ship_date) => {
                            if !stock_enough {
                                Err(OrderError::InsufficientStock { order_id, ship_date: new_ship_date })
                            } else {
                                let mut events = Vec::new();
                                events.push(
                                    OrderEvent::DeliveryDateChanged { order_id, new_date, new_ship_date },
                                );
                                proof {
                                    assert(events@ =~= seq![
                                        OrderEvent::DeliveryDateChanged { order_id, new_date, new_ship_date },
                                    ]);
                                    assert(events@.skip(1) =~= Seq::<OrderEvent>::empty());
                            reveal_with_fuel(applicable, 2);
                                }
                                Ok(events)
                            }
                        },
                    }
                }
            },
            OrderState::Shipped(o) => {
                if o.id == order_id {
                    Err(OrderError::AlreadyShipped { order_id })
                } else {
                    Err(OrderError::OrderIdMismatch { expected: o.id, actual: order_id })
                }
            },
        },
    }
}
```

`decide` の事後条件が、この章の約束事の中心です。

- `r is Ok ==> applicable(state, r->Ok_0@)`：`decide` が返したイベントは、必ず `state` に適用できる
- `command is Ship && !(state is Placed) ==> r is Err`：出荷できるのは、受注済の受注だけ（INV-09 の前半）

`day_before` は、第 1 章の `ship_date` と同じ考え方で、`i64::MIN` のときに `None` を返します。

```rust
/// 前日。`i64::MIN` の前日は表せない（第 1 章と同じ端）。
fn day_before(day: i64) -> (r: Option<i64>)
    ensures
        day == i64::MIN <==> r is None,
        r is Some ==> r->Some_0 + 1 == day,
{
    if day == i64::MIN {
        None
    } else {
        Some(day - 1)
    }
}
```

### 4. 履歴の再生

```rust
/// 履歴の再生。証明とテストのためだけに置く。
pub fn replay(state: OrderState, events: &Vec<OrderEvent>) -> (r: OrderState)
    requires
        applicable(state, events@),
    ensures
        r == replay_spec(state, events@),
{
    let mut s = state;
    let mut i: usize = 0;
    proof {
        assert(events@.skip(0) =~= events@);
    }
    while i < events.len()
        invariant
            0 <= i <= events.len(),
            applicable(s, events@.skip(i as int)),
            replay_spec(s, events@.skip(i as int)) == replay_spec(state, events@),
            // 先頭から i 個を適用したときの状態が s
        decreases events.len() - i,
    {
        proof {
            assert(events@.skip(i as int).skip(1) =~= events@.skip(i as int + 1));
        }
        s = evolve(s, events[i]);
        i += 1;
    }
    proof {
        assert(events@.skip(events.len() as int) =~= Seq::<OrderEvent>::empty());
    }
    s
}
```

`replay` は、ループです。ループの不変条件は、「いま見ている位置から先は、まだ適用できる」と「いまの状態から再生した結果は、最初から再生した結果と同じ」です。

### 5. INV-09 を、履歴の長さに上限なく証明する

```rust
/// 履歴の中の `OrderShipped` の数。
pub open spec fn shipped_count(events: Seq<OrderEvent>) -> int
    decreases events.len(),
{
    if events.len() == 0 {
        0
    } else {
        (if events[0] is OrderShipped { 1int } else { 0int }) + shipped_count(events.skip(1))
    }
}

/// 状態から先に出荷されうる回数の上限。
pub open spec fn ship_budget(state: OrderState) -> int {
    match state {
        OrderState::Initial => 1,
        OrderState::Placed(_) => 1,
        OrderState::Shipped(_) => 0,
    }
}
```

```rust
/// INV-09（履歴全体）：適用できるイベント列の中の `OrderShipped` は、状態に応じた上限を超えない。
/// 履歴の長さに上限はない（`Seq` の長さによる帰納）。
pub proof fn shipped_at_most_once(state: OrderState, events: Seq<OrderEvent>)
    requires
        applicable(state, events),
    ensures
        shipped_count(events) <= ship_budget(state),
    decreases events.len(),
{
    if events.len() > 0 {
        shipped_at_most_once(evolve_spec(state, events[0]), events.skip(1));
    }
}
```

証明の本体は、**3 行**です。履歴の先頭を適用した状態で、残りの履歴に、同じ補題を使います（帰納）。履歴の長さに上限は要りません。

```text
verification results:: 91 verified, 0 errors
```

### 6. Kani は、長さを区切る

同じ約束事を、Kani でも調べます。コマンドを 3 件まで、あらゆる値で送ります。

```rust
#[cfg(kani)]
mod proofs {
    use super::*;

    /// 3 コマンドまでの、あらゆる列で、出荷は多くて 1 回
    #[kani::proof]
    #[kani::unwind(5)]
    fn at_most_one_shipment_in_three_commands() {
        let mut state = OrderState::Initial;
        let mut shipped = 0u32;
        for _ in 0..3 {
            let command = match kani::any::<u8>() % 3 {
                0 => OrderCommand::PlaceOrder {
                    order_id: kani::any(),
                    customer: kani::any(),
                    product: kani::any(),
                    quantity: Quantity::new(1).unwrap(),
                    destination: kani::any(),
                    delivery_date: kani::any(),
                },
                1 => OrderCommand::Ship { order_id: kani::any() },
                _ => OrderCommand::ChangeDeliveryDate {
                    order_id: kani::any(),
                    new_date: kani::any(),
                    stock_enough: kani::any(),
                },
            };
            if let Ok(events) = decide(state, command) {
                for e in events {
                    if matches!(e, OrderEvent::OrderShipped { .. }) {
                        shipped += 1;
                    }
                    state = evolve(state, e);
                }
            }
        }
        assert!(shipped <= 1);
    }
}
```

```text
VERIFICATION:- SUCCESSFUL
Verification Time: 25.869703s
Complete - 1 successfully verified harnesses, 0 failures, 1 total.
```

3 件と決めたのは、`unwind` を有限にするためです。4 件以上は、調べていません。Verus の補題は、何件でも成り立ちます。ここが、Kani と Verus の**言える範囲**の差です。

### 7. テスト：例示と性質

```rust
#[test]
fn place_ship_ship_records_one_shipment() {
    let mut state = OrderState::Initial;
    let mut history = Vec::new();
    for c in [place_command(), OrderCommand::Ship { order_id: 1 }, OrderCommand::Ship { order_id: 1 }] {
        if let Ok(events) = decide(state, c) {
            for e in events {
                state = evolve(state, e);
                history.push(e);
            }
        }
    }
    assert!(matches!(state, OrderState::Shipped(_)));
    assert_eq!(history.len(), 2);
    assert_eq!(history[1], OrderEvent::OrderShipped { order_id: 1 });
}
```

```rust
fn arbitrary_command() -> impl Strategy<Value = OrderCommand> {
    prop_oneof![
        (any::<u64>(), any::<i64>()).prop_map(|(id, d)| OrderCommand::PlaceOrder {
            order_id: id % 3,
            customer: 1,
            product: 1,
            quantity: Quantity::new(1).unwrap(),
            destination: 1,
            delivery_date: d,
        }),
        (0u64..3).prop_map(|id| OrderCommand::Ship { order_id: id }),
        (0u64..3, any::<i64>(), any::<bool>()).prop_map(|(id, d, ok)| {
            OrderCommand::ChangeDeliveryDate { order_id: id, new_date: d, stock_enough: ok }
        }),
    ]
}

proptest! {
    #[test]
    fn at_most_one_shipment_in_any_command_sequence(cs in proptest::collection::vec(arbitrary_command(), 0..30)) {
        let mut state = OrderState::Initial;
        let mut shipped = 0;
        for c in cs {
            if let Ok(events) = decide(state, c) {
                for e in events {
                    if matches!(e, OrderEvent::OrderShipped { .. }) { shipped += 1; }
                    state = evolve(state, e);
                }
            }
        }
        prop_assert!(shipped <= 1);
    }
}
```

```text
test result: ok. 13 passed; 0 failed; 0 ignored; 0 measured; 20 filtered out; finished in 0.09s
```

proptest は、ランダムなコマンドを最大 30 件並べて、出荷が 1 回以下であることを調べます。

### 予想の答え合わせ

| 予想 | 答え |
| :-- | :-- |
| 1 | コンパイルエラー E0382（値の移動後の使用）。`ship` が `self` を消費するため |
| 2 | 書けない。`replay` の結果の状態は、実行時のイベントで決まる |
| 3 | Kani は、`unwind` で決めた 3 件まで。Verus は、長さの上限なし |
| 4 | 次の「壊してみる」のとおり。3 つとも気づく |
| 5 | Verus の補題が落ちる。1 回出荷できる状態の上限を 0 にすると、`Placed` からの出荷が上限を超える |

### 壊してみる

**出荷済の `Ship` を `Ok` にする。**

```text
test order::decider::tests::a_shipped_order_cannot_ship_again ... FAILED
test order::decider::tests::place_ship_ship_records_one_shipment ... FAILED
test order::decider::tests::at_most_one_shipment_in_any_command_sequence ... FAILED
test result: FAILED. 14 passed; 3 failed; 0 ignored; 0 measured; 15 filtered out; finished in 0.01s
```

```text
	 - Status: FAILURE
	 - Description: "assertion failed: shipped <= 1"
```

```text
   --> src/order/decider.rs:145:1
error: postcondition not satisfied
   --> src/order/decider.rs:147:9
error: postcondition not satisfied
   --> src/order/decider.rs:149:9
verification results:: 90 verified, 1 errors
```

`cargo test` は、例示テスト 2 件と性質テスト 1 件が落ちました。Kani は、`shipped <= 1` の表明が破れます。Verus は、`decide` の 2 つの事後条件（適用できるイベントを返す、出荷できるのは受注済だけ）が成り立たないと指摘します。

**上限 `ship_budget` の `Placed` を 0 にする。**

```text
error: postcondition not satisfied
   --> src/order/decider.rs:307:9
verification results:: 90 verified, 1 errors
error: aborting due to 1 previous error
```

補題の事後条件（`shipped_count(events) <= ship_budget(state)`）が成り立たなくなり、Verus が落ちます。

## 規則で言うと

| 項目 | 保証すること | 保証しないこと |
| :-- | :-- | :-- |
| Rust の型（typestate） | 型で表した状態では、二重出荷が書けない（E0382） | 実行時に決まる状態（`replay`、保存した履歴） |
| Verus（`decide`） | 返したイベントは必ず適用できる。出荷できるのは受注済だけ | `stock_enough` の中身（在庫の判定は外から渡る） |
| Verus（`shipped_at_most_once`） | **適用できる**履歴の長さに上限なく、出荷は上限以下 | 保存された履歴が `applicable` であること（読み込み側の責務） |
| Kani | コマンド 3 件まで、あらゆる値で、出荷は 1 回以下 | 4 件以上 |
| proptest | 最大 30 件の、ランダムなコマンド列で、出荷は 1 回以下 | 調べなかった列 |

**このモデルが成り立たない場面**：履歴が `applicable` でない（途中が欠けた、順序が壊れた）場合、補題は何も言いません。履歴を保存する側が、`applicable` を満たすことを守る責務は、第 9 章のイベントストア（版の照合）が一部を担います（保存するのは、`decide` が返したイベントだけ）が、**保存済みの履歴が壊れていないか**を読み込みで検査する仕組みは、この連載の Rust 版では書いていません。

## 練習問題

1. `decide` の事後条件 `r is Ok ==> applicable(state, r->Ok_0@)` を消すと、Verus は何を指摘しますか。補題 `shipped_at_most_once` は、それでも通りますか
2. `OrderState::Shipped(_) => 0` を `=> 1` に書き換えます。Verus は落ちますか。落ちるなら、どの行ですか
3. Kani のハーネスを、3 件から 5 件に増やしてください。`unwind` はいくつ必要ですか。時間はどう変わりますか
4. `TypedOrder` に `ChangeDeliveryDate`（届け日変更）を足すとき、`Placed` から `Placed` への遷移は、型でどう書きますか

<details>
<summary>ヒント</summary>

1. `decide` の事後条件がなくても、補題は `applicable` を前提にしているので、通ります。落ちるのは、`decide` の結果を補題に渡す側です（この章では書いていません）。試して確かめてください
2. 補題の事後条件は `<=` なので、上限を大きくしても落ちません。上限が緩いと、補題が「何も言わない」に近づきます。落ちる条件と、意味のある条件の違いを考えてみてください
3. ループの回数に合わせて `unwind` を増やします。時間は、組合せが増えるので長くなります。実測してください
4. `fn change_date(self, ...) -> TypedOrder<Placed>` で、`self` を消費して、新しい `Placed` を返します

</details>

## まとめ

- 受注の Decider を、`decide`・`evolve`・`replay` の 3 つに分けました。`trait Decider` は置きません
- 状態を型にすると、二重出荷は**書けなくなります**。ただし、実行時に決まる状態（履歴の再生）には使えません
- 履歴の長さに上限なしの INV-09 は、Verus が `Seq` の帰納で証明しました。Kani は、コマンド 3 件までです
- `i64::MIN` の端は、ここでも出ました。新しい失敗 `DeliveryDateOutOfRange` を、仮定 A-R2 として足しました

次の第 4 章では、在庫とロットを扱います。
