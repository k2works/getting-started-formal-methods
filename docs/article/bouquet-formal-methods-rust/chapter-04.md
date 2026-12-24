# 第 4 章 在庫とロット：総量は変わらない、使えないロットには触らない

約束事 INV-01・06・07 を守ります。在庫は、ロット（同じ入荷で入った単品の数量のまとまり）の並びです。引当（利用可能から引当済へ移す）をしても、ロットの総量は変わらず、出荷日に使えないロットには触りません。この章は、**ループを証明する**章です。第 3 章の履歴の再帰と違い、ここでは `Vec<Lot>` を書き換えながら進みます。

## この章の地図

```plantuml
@startuml
title 第 4 章で作るもの

[Lot\n利用可能・引当済・入荷日・期限] as L
[reserve_pick\nrelease_pick\nconsume_pick] as P
[allocate\n先頭から need 個] as A
[decide\nReceiveLot / Allocate / Release / Consume] as D
[evolve\nreplay_allocations] as E

L --> P
L --> A
P --> E
A --> D
D --> E
@enduml
```

| 概念 | コード |
| :-- | :-- |
| INV-01 数量は負にならない、入荷日は期限を超えない | `Lot`（`u64`）と `lot_ok` |
| INV-06 出荷日に使えないロットには触らない | `allocate`・`reserve_pick` の事後条件 |
| INV-07 引当しても総量は変わらない | 同じ事後条件と、補題 `total_update` |
| 仮定 A-R3 ロットの数量は上限以下 | `LOT_MAX` = 1,000,000,000 |

前提：第 3 章を読んでいること。Verus の `ensures`・`spec fn`・補題が分かれば足ります。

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

1. `Vec<Lot>` の中のロットを 1 つ書き換えたとき、ロット全体の総量は、どう変わりますか。Verus は、これを自分で知っていますか
2. ロットの並びを、期限の早い順にしないと、引当の安全性（総量が変わらない）は崩れますか
3. 引当で「使えるか」の判定を、うっかり外したとします。`cargo test`・Kani・Verus のうち、見つけられないものはありますか
4. 引当で、引当済に足す行を、うっかり落としたとします。同じ 3 つは、どうなりますか

## 考え方

### ロットと 3 つの総量

`Lot` は、`available`（利用可能）と `reserved`（引当済）を、どちらも `u64` で持ちます。負の値は、型で書けません（INV-01 の前半）。入荷日が期限を超えないこと（INV-01 の後半）と、数量の上限は、`lot_ok` で言います。

```rust
/// ロット：同じ入荷で入った単品の数量のまとまり。
///
/// INV-01: 数量（利用可能・引当済）は負にならない（`u64`）。入荷日は品質維持期限を超えない（`stock_ok`）。
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Lot {
    pub id: u64,
    pub item: u64,
    pub available: u64,
    pub reserved: u64,
    pub arrived_on: i64,
    pub expires_on: i64,
}

/// どのロットから何個引き当てたか。
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Pick {
    pub lot: u64,
    pub quantity: u64,
}

pub open spec fn lot_sum(l: Lot) -> int {
    l.available + l.reserved
}

/// INV-01：ロットは、数量が上限以下で、入荷日が品質維持期限を超えない。
pub open spec fn lot_ok(l: Lot) -> bool {
    lot_sum(l) <= LOT_MAX && l.arrived_on <= l.expires_on
}

pub open spec fn stock_ok(lots: Seq<Lot>) -> bool {
    forall|i: int| 0 <= i < lots.len() ==> #[trigger] lot_ok(lots[i])
}
```

上限 `LOT_MAX` は、第 2 章の A-R1 と同じ理由の仮定（A-R3）です。ロットの数量の合計が `u64` に収まる範囲に区切って、桁あふれを避けます。

3 つの総量を、実行されない関数（`spec fn`）で書きます。

```rust
/// 出荷日に使えるロットか（INV-06）。入荷済で、品質維持期限を過ぎていない。
pub open spec fn usable_on(l: Lot, day: i64) -> bool {
    l.arrived_on <= day && day <= l.expires_on
}

pub open spec fn usable_part(l: Lot, day: i64) -> int {
    if usable_on(l, day) { l.available as int } else { 0 }
}
```

```rust
/// ロットの総量（利用可能 + 引当済）の合計。INV-07 の対象。
pub open spec fn total(lots: Seq<Lot>) -> int
    decreases lots.len(),
{
    if lots.len() == 0 { 0 } else { lot_sum(lots[0]) + total(lots.skip(1)) }
}

/// 出荷日に使えるロットの利用可能数量の合計。
pub open spec fn usable_available(lots: Seq<Lot>, day: i64) -> int
    decreases lots.len(),
{
    if lots.len() == 0 { 0 } else { usable_part(lots[0], day) + usable_available(lots.skip(1), day) }
}

pub open spec fn sum_picks(picks: Seq<Pick>) -> int
    decreases picks.len(),
{
    if picks.len() == 0 { 0 } else { picks[0].quantity + sum_picks(picks.skip(1)) }
}
```

`total` は、ロットの総量（利用可能 + 引当済）の合計です。INV-07 は、この値が引当の前後で変わらないことです。

### 1 つのロットを書き換える補題

ループは、ロットを 1 つずつ書き換えます。書き換えたあとの総量を、Verus は**自分では知りません**。`Seq` の `update` と、再帰で定義した `total` の関係は、補題で教えます。

```rust
/// 1 つのロットを入れ替えたとき、総量は「古い分を引いて、新しい分を足した」値になる。
pub proof fn total_update(s: Seq<Lot>, i: int, x: Lot)
    requires
        0 <= i < s.len(),
    ensures
        total(s.update(i, x)) == total(s) - lot_sum(s[i]) + lot_sum(x),
    decreases s.len(),
{
    if i > 0 {
        total_update(s.skip(1), i - 1, x);
        assert(s.update(i, x).skip(1) =~= s.skip(1).update(i - 1, x));
    } else {
        assert(s.update(0, x).skip(1) =~= s.skip(1));
    }
}

/// 同じく、出荷日に使える利用可能数量の合計。
pub proof fn usable_update(s: Seq<Lot>, i: int, x: Lot, day: i64)
    requires
        0 <= i < s.len(),
    ensures
        usable_available(s.update(i, x), day)
            == usable_available(s, day) - usable_part(s[i], day) + usable_part(x, day),
    decreases s.len(),
{
    if i > 0 {
        usable_update(s.skip(1), i - 1, x, day);
        assert(s.update(i, x).skip(1) =~= s.skip(1).update(i - 1, x));
    } else {
        assert(s.update(0, x).skip(1) =~= s.skip(1));
    }
}

/// 末尾に 1 つ足したときの、引当数の合計。
pub proof fn sum_picks_push(s: Seq<Pick>, p: Pick)
    ensures
        sum_picks(s.push(p)) == sum_picks(s) + p.quantity,
    decreases s.len(),
{
    assert(s.push(p).len() == s.len() + 1);
    reveal_with_fuel(sum_picks, 3);
    if s.len() == 0 {
        assert(s.push(p)[0] == p);
        assert(s.push(p).skip(1) =~= Seq::<Pick>::empty());
    } else {
        assert(s.push(p)[0] == s[0]);
        sum_picks_push(s.skip(1), p);
        assert(s.push(p).skip(1) =~= s.skip(1).push(p));
    }
}

/// 使える利用可能数量の合計は、負にならない。
pub proof fn usable_nonneg(s: Seq<Lot>, day: i64)
    ensures
        usable_available(s, day) >= 0,
    decreases s.len(),
{
    if s.len() > 0 {
        usable_nonneg(s.skip(1), day);
    }
}
```

補題の中身は、第 3 章と同じく**長さによる帰納**です。先頭を書き換える場合と、2 つ目以降を書き換える場合に分けます。

## プログラミング

### 1. 例示テスト（Red → Green）

```rust
#[test]
fn allocate_takes_from_the_first_lots() {
    let mut lots = vec![lot(1, 5, 0, 0, 100000), lot(2, 10, 0, 0, 100000)];
    let picks = allocate(&mut lots, DAY, 8);
    assert_eq!(picks, vec![Pick { lot: 1, quantity: 5 }, Pick { lot: 2, quantity: 3 }]);
    assert_eq!((lots[0].available, lots[0].reserved), (0, 5));
    assert_eq!((lots[1].available, lots[1].reserved), (7, 3));
}

#[test]
fn allocate_does_not_touch_an_expired_lot() {
    let expired = lot(1, 5, 0, 0, DAY - 1);
    let mut lots = vec![expired, lot(2, 10, 0, 0, 100000)];
    let picks = allocate(&mut lots, DAY, 4);
    assert_eq!(picks, vec![Pick { lot: 2, quantity: 4 }]);
    assert_eq!(lots[0], expired);
}

#[test]
fn allocate_does_not_touch_a_lot_that_has_not_arrived() {
    let future = lot(1, 5, 0, DAY + 1, 100000);
    let mut lots = vec![future, lot(2, 10, 0, 0, 100000)];
    allocate(&mut lots, DAY, 4);
    assert_eq!(lots[0], future);
}
```

### 2. 1 つのロットから引き当てる

```rust
/// `pick` の分を、該当ロット（出荷日に使えるもの）の利用可能から引当済へ移す。
/// 足りなければ、利用可能の範囲で移す（全域関数）。
pub fn reserve_pick(lots: &mut Vec<Lot>, lot_id: u64, quantity: u64, day: i64)
    requires
        stock_ok(old(lots)@),
    ensures
        stock_ok(final(lots)@),
        final(lots)@.len() == old(lots)@.len(),
        // INV-07：総量は変わらない
        total(final(lots)@) == total(old(lots)@),
        // INV-06：出荷日に使えないロットは変わらない
        forall|j: int|
            0 <= j < old(lots)@.len() && !usable_on(old(lots)@[j], day)
                ==> final(lots)@[j] == old(lots)@[j],
{
    let n = lots.len();
    let mut i: usize = 0;
    while i < n
        invariant
            n == lots@.len(),
            i <= n,
            lots@ == old(lots)@,
            stock_ok(lots@),
        decreases n - i,
    {
        let l = lots[i];
        proof {
            assert(lot_ok(lots@[i as int]));
        }
        if l.id == lot_id && l.arrived_on <= day && day <= l.expires_on {
            let take = if quantity <= l.available { quantity } else { l.available };
            let moved = Lot {
                available: l.available - take,
                reserved: l.reserved + take,
                ..l
            };
            proof {
                assert(lot_ok(moved));
                total_update(lots@, i as int, moved);
                assert(stock_ok(lots@.update(i as int, moved))) by {
                    assert forall|j: int| 0 <= j < lots@.len() implies #[trigger] lot_ok(
                        lots@.update(i as int, moved)[j],
                    ) by {
                        if j == i as int {
                            assert(lot_ok(moved));
                        } else {
                            assert(lots@.update(i as int, moved)[j] == lots@[j]);
                        }
                    }
                }
            }
            lots.set(i, moved);
            return;
        }
        i += 1;
    }
}
```

ループの不変条件（`invariant`）は、3 つです。「ここまで、ロットは書き換えていない」「`stock_ok` が成り立つ」「`i` は範囲内」。書き換えるのは、見つけた 1 回だけで、書き換えたらすぐに `return` します。書き換えの直前に、補題 `total_update` を呼び、総量が変わらないことを Verus に教えます。

### 3. 先頭から順に引き当てる

```rust
/// 先頭のロットから順に、`need` 個を利用可能から引当済へ移す。どのロットから何個かを返す。
///
/// ロットの並びは、証明の前提にしない（ADR 0004）。足りることは、呼び出し側が確かめる。
pub fn allocate(lots: &mut Vec<Lot>, day: i64, need: u64) -> (picks: Vec<Pick>)
    requires
        stock_ok(old(lots)@),
        need <= usable_available(old(lots)@, day),
    ensures
        stock_ok(final(lots)@),
        final(lots)@.len() == old(lots)@.len(),
        // INV-07：総量は変わらない
        total(final(lots)@) == total(old(lots)@),
        // 引き当てた数の合計が、要求と同じ
        sum_picks(picks@) == need,
        // 使えるロットの利用可能数量が、要求の分だけ減る
        usable_available(final(lots)@, day) == usable_available(old(lots)@, day) - need,
        // INV-06：出荷日に使えないロットは変わらない
        forall|j: int|
            0 <= j < old(lots)@.len() && !usable_on(old(lots)@[j], day)
                ==> final(lots)@[j] == old(lots)@[j],
{
    let n = lots.len();
    let mut picks: Vec<Pick> = Vec::new();
    let mut remaining = need;
    let mut i: usize = 0;
    proof {
        assert(old(lots)@.skip(0) =~= old(lots)@);
    }
    while i < n
        invariant
            n == lots@.len(),
            i <= n,
            stock_ok(lots@),
            remaining <= need,
            // まだ見ていないロット（i 以降）は、そのまま
            forall|j: int| i <= j < n ==> lots@[j] == old(lots)@[j],
            lots@.len() == old(lots)@.len(),
            // 見ていないロットで、残りは賄える
            remaining <= usable_available(old(lots)@.skip(i as int), day),
            total(lots@) == total(old(lots)@),
            usable_available(lots@, day) == usable_available(old(lots)@, day) - (need - remaining),
            sum_picks(picks@) == need - remaining,
            forall|j: int|
                0 <= j < n && !usable_on(old(lots)@[j], day) ==> lots@[j] == old(lots)@[j],
        decreases n - i,
    {
        let l = lots[i];
        proof {
            assert(lot_ok(lots@[i as int]));
            assert(old(lots)@.skip(i as int).skip(1) =~= old(lots)@.skip(i as int + 1));
            assert(old(lots)@.skip(i as int)[0] == old(lots)@[i as int]);
            assert(lots@[i as int] == old(lots)@[i as int]);
            usable_nonneg(old(lots)@.skip(i as int + 1), day);
        }
        if l.arrived_on <= day && day <= l.expires_on && l.available > 0 && remaining > 0 {
            let take = if l.available >= remaining { remaining } else { l.available };
            let moved = Lot { available: l.available - take, reserved: l.reserved + take, ..l };
            proof {
                assert(lot_ok(moved));
                total_update(lots@, i as int, moved);
                usable_update(lots@, i as int, moved, day);
                assert forall|j: int|
                    0 <= j < n && !usable_on(old(lots)@[j], day) implies lots@.update(i as int, moved)[j]
                    == old(lots)@[j] by {
                    if j == i as int {
                        assert(usable_on(old(lots)@[i as int], day));
                    }
                }
                assert(stock_ok(lots@.update(i as int, moved))) by {
                    assert forall|j: int| 0 <= j < lots@.len() implies #[trigger] lot_ok(
                        lots@.update(i as int, moved)[j],
                    ) by {
                        if j == i as int {
                            assert(lot_ok(moved));
                        } else {
                            assert(lots@.update(i as int, moved)[j] == lots@[j]);
                        }
                    }
                }
            }
            let ghost prev = picks@;
            lots.set(i, moved);
            picks.push(Pick { lot: l.id, quantity: take });
            proof {
                sum_picks_push(prev, Pick { lot: l.id, quantity: take });
            }
            remaining = remaining - take;
        }
        i += 1;
    }
    proof {
        assert(old(lots)@.skip(n as int) =~= Seq::<Lot>::empty());
    }
    picks
}
```

この関数のループの不変条件が、この章でいちばん大事です。

- **まだ見ていないロットは、そのまま**：`forall j >= i, lots[j] == old[j]`
- **残りは、まだ賄える**：`remaining <= usable_available(old.skip(i))`
- **総量は変わらない**：`total(lots) == total(old)`
- **引き当てた数の合計**：`sum_picks(picks) == need - remaining`
- **使えないロットは、変わらない**：`!usable_on(old[j]) ==> lots[j] == old[j]`

最後に `i == n` になったとき、「残りは、まだ賄える」の右辺は、空の列の合計（0）になります。だから `remaining == 0` で、引き当てた数の合計は `need` に等しくなります。

```text
verification results:: 141 verified, 0 errors
```

### 4. 解放と消費

解放（`release_pick`）は、引当済を利用可能へ戻します。消費（`consume_pick`）は、引当済から取り除いて、在庫から出ていきます。

```rust
/// `pick` の分を、該当ロットの引当済から利用可能へ戻す。引当済より多ければ引当済の範囲で戻す（全域関数）。
pub fn release_pick(lots: &mut Vec<Lot>, lot_id: u64, quantity: u64)
    requires
        stock_ok(old(lots)@),
    ensures
        stock_ok(final(lots)@),
        final(lots)@.len() == old(lots)@.len(),
        total(final(lots)@) == total(old(lots)@),
{
    let n = lots.len();
    let mut i: usize = 0;
    while i < n
        invariant
            n == lots@.len(),
            i <= n,
            lots@ == old(lots)@,
            stock_ok(lots@),
        decreases n - i,
    {
        let l = lots[i];
        proof {
            assert(lot_ok(lots@[i as int]));
        }
        if l.id == lot_id {
            let back = if quantity <= l.reserved { quantity } else { l.reserved };
            let moved = Lot { available: l.available + back, reserved: l.reserved - back, ..l };
            proof {
                assert(lot_ok(moved));
                total_update(lots@, i as int, moved);
                assert(stock_ok(lots@.update(i as int, moved))) by {
                    assert forall|j: int| 0 <= j < lots@.len() implies #[trigger] lot_ok(
                        lots@.update(i as int, moved)[j],
                    ) by {
                        if j == i as int {
                            assert(lot_ok(moved));
                        } else {
                            assert(lots@.update(i as int, moved)[j] == lots@[j]);
                        }
                    }
                }
            }
            lots.set(i, moved);
            return;
        }
        i += 1;
    }
}
```

```rust
/// `pick` の分を、該当ロットの引当済から消費する（在庫から出ていく）。消費した数量を返す。
/// 引当済の範囲で消費する（全域関数）。
pub fn consume_pick(lots: &mut Vec<Lot>, lot_id: u64, quantity: u64) -> (took: u64)
    requires
        stock_ok(old(lots)@),
    ensures
        stock_ok(final(lots)@),
        final(lots)@.len() == old(lots)@.len(),
        took <= quantity,
        // 消費した分だけ、総量が減る
        total(final(lots)@) == total(old(lots)@) - took,
{
    let n = lots.len();
    let mut i: usize = 0;
    while i < n
        invariant
            n == lots@.len(),
            i <= n,
            lots@ == old(lots)@,
            stock_ok(lots@),
        decreases n - i,
    {
        let l = lots[i];
        proof {
            assert(lot_ok(lots@[i as int]));
        }
        if l.id == lot_id {
            let took = if quantity <= l.reserved { quantity } else { l.reserved };
            let moved = Lot { reserved: l.reserved - took, ..l };
            proof {
                assert(lot_ok(moved));
                total_update(lots@, i as int, moved);
                assert(stock_ok(lots@.update(i as int, moved))) by {
                    assert forall|j: int| 0 <= j < lots@.len() implies #[trigger] lot_ok(
                        lots@.update(i as int, moved)[j],
                    ) by {
                        if j == i as int {
                            assert(lot_ok(moved));
                        } else {
                            assert(lots@.update(i as int, moved)[j] == lots@[j]);
                        }
                    }
                }
            }
            lots.set(i, moved);
            return took;
        }
        i += 1;
    }
    0
}
```

解放は総量を変えません。消費は、消費した分だけ総量が減ります。どちらも、足りなければ**ある範囲で**動く全域関数です（Scala 版の ADR 0004 と同じ）。

### 5. Decider と履歴

```rust
#[derive(Debug, PartialEq, Eq)]
pub enum InventoryCommand {
    /// 入荷済のロットを在庫に加える（入荷の登録そのものは unit-purchase）。
    ReceiveLot { lot: Lot },
    /// 出荷日に使えるロットから quantity を引き当てる。
    Allocate { order_id: u64, ship_day: i64, quantity: Quantity },
    /// 届け日変更：引当済を利用可能へ戻す。
    Release { order_id: u64, picks: Vec<Pick> },
    /// 出荷：引当済を消費する。
    Consume { order_id: u64, picks: Vec<Pick> },
}

#[derive(Debug, PartialEq, Eq)]
pub enum InventoryEvent {
    LotReceived { lot: Lot },
    StockAllocated { order_id: u64, ship_day: i64, picks: Vec<Pick> },
    StockReleased { order_id: u64, picks: Vec<Pick> },
    StockConsumed { order_id: u64, picks: Vec<Pick> },
}

#[derive(Debug, PartialEq, Eq)]
pub enum InventoryError {
    DuplicateLot { lot: u64 },
    /// ロットが INV-01・仮定 A-R3 を満たさない（Scala 版は `require` で落ちる）
    InvalidLot { lot: u64 },
    /// `short` は不足している数量（要求 − 出荷日に使える利用可能数量）。
    InsufficientStock { order_id: u64, ship_day: i64, short: u64 },
}
```

```rust
pub fn decide(lots: &Vec<Lot>, command: &InventoryCommand) -> (r: Result<Vec<InventoryEvent>, InventoryError>)
    requires
        stock_ok(lots@),
    ensures
        // 引当が通ったとき、引き当てた数の合計は、要求と同じ
        command is Allocate && r is Ok ==> (r->Ok_0@.len() == 1 && r->Ok_0@[0] is StockAllocated
            && sum_picks(r->Ok_0@[0]->StockAllocated_picks@) == command->Allocate_quantity.spec_value()),
        // 入荷が通ったとき、ロットは INV-01 を満たし、すでに在庫にない
        command is ReceiveLot && r is Ok ==> (lot_ok(command->ReceiveLot_lot)
            && !contains_lot(lots@, command->ReceiveLot_lot.id)),
{
    match command {
        InventoryCommand::ReceiveLot { lot } => {
            if lot.available as u128 + lot.reserved as u128 > LOT_MAX as u128 || lot.arrived_on > lot.expires_on {
                Err(InventoryError::InvalidLot { lot: lot.id })
            } else if has_lot(lots, lot.id) {
                Err(InventoryError::DuplicateLot { lot: lot.id })
            } else {
                let mut events = Vec::new();
                events.push(InventoryEvent::LotReceived { lot: *lot });
                Ok(events)
            }
        },
        InventoryCommand::Allocate { order_id, ship_day, quantity } => {
            let usable = usable_total(lots, *ship_day);
            let need = quantity.get();
            if usable < need as u128 {
                Err(InventoryError::InsufficientStock {
                    order_id: *order_id,
                    ship_day: *ship_day,
                    short: (need as u128 - usable) as u64,
                })
            } else {
                let mut copy = copy_lots(lots);
                let picks = allocate(&mut copy, *ship_day, need);
                let mut events = Vec::new();
                events.push(InventoryEvent::StockAllocated { order_id: *order_id, ship_day: *ship_day, picks });
                Ok(events)
            }
        },
        InventoryCommand::Release { order_id, picks } => {
            let mut events = Vec::new();
            events.push(InventoryEvent::StockReleased { order_id: *order_id, picks: copy_picks(picks) });
            Ok(events)
        },
        InventoryCommand::Consume { order_id, picks } => {
            let mut events = Vec::new();
            events.push(InventoryEvent::StockConsumed { order_id: *order_id, picks: copy_picks(picks) });
            Ok(events)
        },
    }
}
```

`decide` は、引当が通ったとき、引き当てた数の合計が要求と同じだと事後条件で言います。出荷日に使える数量は、`usable_total` が数えます。

```rust
/// 出荷日に使える利用可能数量の合計。
pub fn usable_total(lots: &Vec<Lot>, day: i64) -> (r: u128)
    requires
        stock_ok(lots@),
    ensures
        r == usable_available(lots@, day),
{
    let n = lots.len();
    proof {
        usable_bounded(lots@, day);
        lemma_mul_upper_bound(n as int, usize::MAX as int, LOT_MAX as int, LOT_MAX as int);
    }
    let mut acc: u128 = 0;
    let mut i: usize = 0;
    proof {
        assert(lots@.skip(0) =~= lots@);
    }
    while i < n
        invariant
            n == lots@.len(),
            i <= n,
            stock_ok(lots@),
            acc + usable_available(lots@.skip(i as int), day) == usable_available(lots@, day),
            usable_available(lots@, day) <= n * LOT_MAX,
            n * LOT_MAX <= usize::MAX * LOT_MAX,
        decreases n - i,
    {
        let l = lots[i];
        proof {
            assert(lots@.skip(i as int).skip(1) =~= lots@.skip(i as int + 1));
            assert(lots@.skip(i as int)[0] == lots@[i as int]);
            usable_nonneg(lots@.skip(i as int + 1), day);
        }
        if l.arrived_on <= day && day <= l.expires_on {
            acc = acc + l.available as u128;
        }
        i += 1;
    }
    proof {
        assert(lots@.skip(n as int) =~= Seq::<Lot>::empty());
    }
    acc
}
```

合計の型は `u128` です。ロット数 × `LOT_MAX` が、`u64` に収まる保証はないからです（第 2 章の掛け算の補題を、ここでも使います）。

```rust
/// 全域関数（ADR 0004）：適用できないイベントは、在庫を変えない。
pub fn evolve(lots: &mut Vec<Lot>, event: &InventoryEvent)
    requires
        stock_ok(old(lots)@),
        event is LotReceived ==> lot_ok(event->LotReceived_lot),
    ensures
        stock_ok(final(lots)@),
        // INV-07：引当・解放では、総量は変わらない
        (event is StockAllocated || event is StockReleased) ==> total(final(lots)@) == total(old(lots)@),
        // 出荷（消費）では、総量は増えない
        event is StockConsumed ==> total(final(lots)@) <= total(old(lots)@),
{
    match event {
        InventoryEvent::LotReceived { lot } => {
            if !has_lot(lots, lot.id) {
                proof {
                    assert(stock_ok(lots@.push(*lot))) by {
                        assert forall|j: int| 0 <= j < lots@.push(*lot).len() implies #[trigger] lot_ok(
                            lots@.push(*lot)[j],
                        ) by {
                            if j < lots@.len() {
                                assert(lot_ok(lots@[j]));
                            }
                        }
                    }
                }
                lots.push(*lot);
            }
        },
        InventoryEvent::StockAllocated { ship_day, picks, .. } => {
            let mut k: usize = 0;
            while k < picks.len()
                invariant
                    k <= picks.len(),
                    stock_ok(lots@),
                    total(lots@) == total(old(lots)@),
                decreases picks.len() - k,
            {
                reserve_pick(lots, picks[k].lot, picks[k].quantity, *ship_day);
                k += 1;
            }
        },
        InventoryEvent::StockReleased { picks, .. } => {
            let mut k: usize = 0;
            while k < picks.len()
                invariant
                    k <= picks.len(),
                    stock_ok(lots@),
                    total(lots@) == total(old(lots)@),
                decreases picks.len() - k,
            {
                release_pick(lots, picks[k].lot, picks[k].quantity);
                k += 1;
            }
        },
        InventoryEvent::StockConsumed { picks, .. } => {
            let mut k: usize = 0;
            while k < picks.len()
                invariant
                    k <= picks.len(),
                    stock_ok(lots@),
                    total(lots@) <= total(old(lots)@),
                decreases picks.len() - k,
            {
                let _took = consume_pick(lots, picks[k].lot, picks[k].quantity);
                k += 1;
            }
        },
    }
}
```

```rust
/// INV-07（履歴全体）：引当・解放のイベント列を再生しても、総量は変わらない。
/// 履歴の長さに上限はない。
pub fn replay_allocations(lots: &mut Vec<Lot>, events: &Vec<InventoryEvent>)
    requires
        stock_ok(old(lots)@),
        only_allocations(events@),
    ensures
        stock_ok(final(lots)@),
        total(final(lots)@) == total(old(lots)@),
{
    let mut i: usize = 0;
    while i < events.len()
        invariant
            i <= events.len(),
            stock_ok(lots@),
            total(lots@) == total(old(lots)@),
            only_allocations(events@),
        decreases events.len() - i,
    {
        evolve(lots, &events[i]);
        i += 1;
    }
}
```

`replay_allocations` が、INV-07 の履歴全体版です。**引当と解放のイベントだけの履歴**なら、何件あっても総量は変わらない、と事後条件で言います。

### 6. 性質テストと Kani

```rust
fn arbitrary_lots() -> impl Strategy<Value = Vec<Lot>> {
    proptest::collection::vec(
        (0u64..1000, 0u64..1000, 0i64..40, 0i64..40).prop_map(|(a, r, from, len)| (a, r, from, from + len)),
        0..8,
    )
    .prop_map(|v| {
        v.into_iter()
            .enumerate()
            .map(|(i, (a, r, from, to))| lot(i as u64, a, r, from, to))
            .collect()
    })
}

proptest! {
    #[test]
    fn allocation_keeps_the_total_and_the_unusable_lots(lots in arbitrary_lots(), day in 0i64..40, percent in 0u64..=100) {
        let usable: u64 = lots.iter().filter(|l| l.arrived_on <= day && day <= l.expires_on).map(|l| l.available).sum();
        let need = usable * percent / 100;
        let mut after = lots.clone();
        let picks = allocate(&mut after, day, need);
        prop_assert_eq!(total_of(&after), total_of(&lots));
        prop_assert_eq!(picks.iter().map(|p| p.quantity).sum::<u64>(), need);
        for (a, b) in after.iter().zip(lots.iter()) {
            if !(b.arrived_on <= day && day <= b.expires_on) {
                prop_assert_eq!(a, b);
            }
        }
    }
}
```

```rust
#[cfg(kani)]
mod proofs {
    use super::*;

    /// 2 ロットまで、あらゆる数量・期間・出荷日・要求で、引当は総量を変えない
    #[kani::proof]
    #[kani::unwind(4)]
    fn allocation_keeps_the_total_for_two_lots() {
        let mut lots = Vec::new();
        for id in 0..2u64 {
            let l = Lot {
                id,
                item: 1,
                available: kani::any(),
                reserved: kani::any(),
                arrived_on: kani::any(),
                expires_on: kani::any(),
            };
            kani::assume(l.available as u128 + l.reserved as u128 <= LOT_MAX as u128 && l.arrived_on <= l.expires_on);
            lots.push(l);
        }
        let day: i64 = kani::any();
        let need: u64 = kani::any();
        let usable = usable_total(&lots, day);
        kani::assume(need as u128 <= usable);
        let before: u128 = lots.iter().map(|l| l.available as u128 + l.reserved as u128).sum();
        let picks = allocate(&mut lots, day, need);
        let after: u128 = lots.iter().map(|l| l.available as u128 + l.reserved as u128).sum();
        assert!(before == after);
        assert!(picks.iter().map(|p| p.quantity as u128).sum::<u128>() == need as u128);
        // 空振りしないことの確認：実際に引き当てた場合と、2 ロットにまたがる場合に到達する
        kani::cover!(need > 0 && !picks.is_empty());
        kani::cover!(picks.len() == 2);
    }
}
```

```text
test result: FAILED. 9 passed; 1 failed; 0 ignored; 0 measured; 33 filtered out; finished in 0.04s
VERIFICATION:- SUCCESSFUL
Verification Time: 25.476742s
Complete - 1 successfully verified harnesses, 0 failures, 1 total.
```

Kani のハーネスは、**2 ロットまで**です。ロット数を 3 以上にすると、時間が急に増えるので、2 に区切りました。Verus は、ロット数に上限がありません。

### 7. 期限の早いロットから使う（FEFO）

`allocate` は、並びの先頭から順に引き当てます。並びを期限の早い順にするのは、呼び出し側の責任でした（ADR 0004）。ここでは、**並べ替えをせずに**、毎回「使えて、残っているロットのうち、期限がいちばん早いもの」を選ぶ `allocate_fefo` を足します。並べ替えが総量を変えないことの証明（多重集合の等しさ）を避けられるからです。

選ぶ関数は、事後条件で「選んだものが、使える候補のうち期限が最小」と言います。

```rust
/// 使えて、利用可能数量が残っているロットのうち、期限がいちばん早いものの添字。
fn earliest_usable(lots: &Vec<Lot>, day: i64) -> (r: Option<usize>)
    ensures
        r is Some ==> r->Some_0 < lots.len() && has_stock(lots@[r->Some_0 as int], day),
        r is Some ==> forall|j: int|
            0 <= j < lots.len() && #[trigger] has_stock(lots@[j], day)
                ==> lots@[r->Some_0 as int].expires_on <= lots@[j].expires_on,
        r is None ==> forall|j: int| 0 <= j < lots.len() ==> !#[trigger] has_stock(lots@[j], day),
{
    let mut best: Option<usize> = None;
    let mut i: usize = 0;
    while i < lots.len()
        invariant
            i <= lots.len(),
            best is Some ==> best->Some_0 < i && has_stock(lots@[best->Some_0 as int], day),
            best is Some ==> forall|j: int|
                0 <= j < i && #[trigger] has_stock(lots@[j], day)
                    ==> lots@[best->Some_0 as int].expires_on <= lots@[j].expires_on,
            best is None ==> forall|j: int| 0 <= j < i ==> !#[trigger] has_stock(lots@[j], day),
        decreases lots.len() - i,
    {
        let l = lots[i];
        if l.arrived_on <= day && day <= l.expires_on && l.available > 0 {
            let better = match best {
                None => true,
                Some(m) => l.expires_on < lots[m].expires_on,
            };
            if better {
                best = Some(i);
            }
        }
        i += 1;
    }
    best
}
```

引当は、これを繰り返します。事後条件の最後が FEFO の主張です。**引き当てたロットより期限の早い、使えるロットは、空になっている**。

```rust
/// 期限の早いロットから順に、`need` 個を利用可能から引当済へ移す（FEFO）。
///
/// 並べ替えはしない。毎回、「使えて、残っているロットのうち期限がいちばん早いもの」を選ぶ。
pub fn allocate_fefo(lots: &mut Vec<Lot>, day: i64, need: u64) -> (picks: Vec<Pick>)
    requires
        stock_ok(old(lots)@),
        need <= usable_available(old(lots)@, day),
    ensures
        stock_ok(final(lots)@),
        final(lots)@.len() == old(lots)@.len(),
        total(final(lots)@) == total(old(lots)@),
        sum_picks(picks@) == need,
        usable_available(final(lots)@, day) == usable_available(old(lots)@, day) - need,
        // INV-06：使えないロットは変わらない
        forall|j: int|
            0 <= j < old(lots)@.len() && !usable_on(old(lots)@[j], day)
                ==> final(lots)@[j] == old(lots)@[j],
        // INV-07（FEFO）：引き当てたロットより期限の早い、使えるロットは、空になっている
        forall|j: int, k: int|
            0 <= j < old(lots)@.len() && 0 <= k < old(lots)@.len() && usable_on(old(lots)@[j], day)
                && usable_on(old(lots)@[k], day) && final(lots)@[k].available < old(lots)@[k].available
                && old(lots)@[j].expires_on < old(lots)@[k].expires_on
                ==> #[trigger] final(lots)@[j].available == 0 && #[trigger] final(lots)@[k].available
                    < old(lots)@[k].available,
{
    let mut picks: Vec<Pick> = Vec::new();
    let mut remaining = need;
    while remaining > 0
        invariant
            stock_ok(lots@),
            need <= usable_available(old(lots)@, day),
            lots@.len() == old(lots)@.len(),
            remaining <= need,
            total(lots@) == total(old(lots)@),
            usable_available(lots@, day) == usable_available(old(lots)@, day) - (need - remaining),
            sum_picks(picks@) == need - remaining,
            forall|i: int|
                0 <= i < lots@.len() ==> lots@[i].arrived_on == old(lots)@[i].arrived_on
                    && lots@[i].expires_on == old(lots)@[i].expires_on,
            forall|j: int|
                0 <= j < lots@.len() && !usable_on(old(lots)@[j], day) ==> lots@[j] == old(lots)@[j],
            forall|j: int, k: int|
                0 <= j < lots@.len() && 0 <= k < lots@.len() && usable_on(old(lots)@[j], day)
                    && usable_on(old(lots)@[k], day) && lots@[k].available < old(lots)@[k].available
                    && old(lots)@[j].expires_on < old(lots)@[k].expires_on
                    ==> #[trigger] lots@[j].available == 0 && #[trigger] lots@[k].available
                        < old(lots)@[k].available,
        decreases remaining,
    {
        let found = earliest_usable(lots, day);
        match found {
            None => {
                proof {
                    assert(forall|j: int| 0 <= j < lots@.len() ==> !#[trigger] has_stock(lots@[j], day));
                    usable_zero(lots@, day);
                    assert(usable_available(lots@, day) == 0);
                    assert(remaining > 0);
                    assert(need <= usable_available(old(lots)@, day));
                    assert(false);
                }
            },
            Some(m) => {
                let l = lots[m];
                proof {
                    assert(lot_ok(lots@[m as int]));
                }
                let take = if l.available < remaining { l.available } else { remaining };
                let moved = Lot { available: l.available - take, reserved: l.reserved + take, ..l };
                let p = Pick { lot: l.id, quantity: take };
                proof {
                    assert(lot_ok(moved));
                    total_update(lots@, m as int, moved);
                    usable_update(lots@, m as int, moved, day);
                    sum_picks_push(picks@, p);
                    assert(stock_ok(lots@.update(m as int, moved))) by {
                        assert forall|j: int| 0 <= j < lots@.len() implies #[trigger] lot_ok(
                            lots@.update(m as int, moved)[j],
                        ) by {
                            if j != m as int {
                                assert(lots@.update(m as int, moved)[j] == lots@[j]);
                            }
                        }
                    }
                }
                let ghost before = lots@;
                lots.set(m, moved);
                proof {
                    assert(lots@ == before.update(m as int, moved));
                    assert forall|j: int, k: int|
                        0 <= j < lots@.len() && 0 <= k < lots@.len() && usable_on(old(lots)@[j], day)
                            && usable_on(old(lots)@[k], day) && lots@[k].available < old(lots)@[k].available
                            && old(lots)@[j].expires_on < old(lots)@[k].expires_on
                    implies #[trigger] lots@[j].available == 0 && #[trigger] lots@[k].available
                        < old(lots)@[k].available by {
                        assert(before[j].expires_on == old(lots)@[j].expires_on);
                        assert(before[k].expires_on == old(lots)@[k].expires_on);
                        assert(before[m as int].expires_on == old(lots)@[m as int].expires_on);
                        if j == m as int {
                            // m を選んだので available > 0。ここに来るなら、k は前から減っていた
                            assert(k != m as int);
                            assert(before[k].available < old(lots)@[k].available);
                            assert(before[j].available == 0);
                            assert(false);
                        } else if k == m as int {
                            assert(before[j].available == 0 || !has_stock(before[j], day));
                            assert(before[j].available == 0);
                        } else {
                            assert(before[k].available < old(lots)@[k].available);
                        }
                    }
                }
                picks.push(p);
                remaining = remaining - take;
            },
        }
    }
    picks
}
```

ループの不変条件に、同じ式を置くのが肝です。選んだロット `m` について、(1) `m` より期限の早い候補は、空か使えない（選び方の事後条件から）、(2) 前に引き当てたロットの手前は、すでに空（不変条件から）、の 2 つで、1 周後も成り立ちます。

例示テストは、並びが期限の遅い順でも、期限の早いロットから使うことを確かめます。

```rust
#[test]
fn the_lot_that_expires_first_is_used_first() {
    // 並びは、期限の遅い順。FEFO なら、後ろのロット 2（期限 110）から使う
    let mut lots = vec![lot(1, 5, 0, 200), lot(2, 5, 0, 110)];
    let picks = allocate_fefo(&mut lots, DAY, 3);
    assert_eq!(picks, vec![Pick { lot: 2, quantity: 3 }]);
    assert_eq!((lots[0].available, lots[1].available), (5, 2));
}

#[test]
fn the_next_lot_is_used_when_the_first_is_empty() {
    let mut lots = vec![lot(1, 5, 0, 200), lot(2, 4, 0, 110), lot(3, 9, 0, 150)];
    let picks = allocate_fefo(&mut lots, DAY, 10);
    assert_eq!(
        picks,
        vec![Pick { lot: 2, quantity: 4 }, Pick { lot: 3, quantity: 6 }]
    );
    assert_eq!((lots[0].available, lots[1].available, lots[2].available), (5, 0, 3));
}

#[test]
fn an_expired_or_not_yet_arrived_lot_is_skipped_even_if_it_expires_first() {
    let mut lots = vec![lot(1, 5, 0, 99), lot(2, 5, 101, 300), lot(3, 5, 0, 200)];
    let picks = allocate_fefo(&mut lots, DAY, 2);
    assert_eq!(picks, vec![Pick { lot: 3, quantity: 2 }]);
    assert_eq!((lots[0].available, lots[1].available), (5, 5));
}
```

**壊してみる（期限の遅いものを選ぶ）。** 選ぶ条件の `<` を `>` にします。

```text
test inventory::fefo::tests::the_lot_that_expires_first_is_used_first ... FAILED
test inventory::fefo::tests::the_next_lot_is_used_when_the_first_is_empty ... FAILED
test inventory::fefo::tests::fefo_never_leaves_an_earlier_lot_while_using_a_later_one ... FAILED
test result: FAILED. 1 passed; 3 failed; 0 ignored; 0 measured; 56 filtered out; finished in 0.00s
```

```text
error: invariant not satisfied at end of loop body
verification results:: 175 verified, 1 errors
error: aborting due to 1 previous error
```

テストも Verus も見つけます。Verus が指摘するのは、「選んだロットが候補の最小」という事後条件ではなく、**ループの不変条件**（FEFO の主張）が 1 周後に保てないことです。

### 8. 予定在庫（INV-12）

予定在庫は、保存せずに、現在の在庫・入荷予定・出庫予定から求めます。

```rust
/// day 以前に入荷予定日が来る数量。
pub open spec fn planned_in(s: Seq<Incoming>, day: int) -> int
    decreases s.len(),
{
    if s.len() == 0 { 0 } else {
        planned_in(s.drop_last(), day) + if s.last().day <= day { s.last().quantity as int } else { 0 }
    }
}

/// day 以前に出荷日が来る数量。
pub open spec fn planned_out(s: Seq<Outgoing>, day: int) -> int
    decreases s.len(),
{
    if s.len() == 0 { 0 } else {
        planned_out(s.drop_last(), day) + if s.last().day <= day { s.last().quantity as int } else { 0 }
    }
}

/// day の前日までに品質維持期限を過ぎる在庫（利用可能の分。引当済は出荷で使うので含めない）。
pub open spec fn planned_expiry(s: Seq<Lot>, day: int) -> int
    decreases s.len(),
{
    if s.len() == 0 { 0 } else {
        planned_expiry(s.drop_last(), day) + if s.last().expires_on < day { s.last().available as int } else { 0 }
    }
}

/// 任意の日の予定在庫 = 現在の在庫 + 入荷予定 − 出庫予定 − 廃棄予定（INV-12）。負になりうる。
pub open spec fn projected_stock(lots: Seq<Lot>, inc: Seq<Incoming>, out: Seq<Outgoing>, day: int) -> int {
    total(lots) + planned_in(inc, day) - planned_out(out, day) - planned_expiry(lots, day)
}
```

「1 日進めると、その日の入荷・出庫・廃棄の分だけ増減する」という漸化式を、Verus で証明します。Scala 版の第 4 章は、これを 1 つの事後条件に書くと 600 秒たっても終わらず、補題に分けて通しました。Rust 版は、**最初から 3 つの補題（入荷・出庫・廃棄）に分けて書きました**。再帰を、リストの末尾から畳む形（`drop_last`）にそろえると、帰納法が 1 行で書けます。

```rust
/// ちょうど day に入荷予定日が来る数量。
pub open spec fn arriving_on(s: Seq<Incoming>, day: int) -> int
    decreases s.len(),
{
    if s.len() == 0 { 0 } else {
        arriving_on(s.drop_last(), day) + if s.last().day == day { s.last().quantity as int } else { 0 }
    }
}

/// ちょうど day に出荷日が来る数量。
pub open spec fn leaving_on(s: Seq<Outgoing>, day: int) -> int
    decreases s.len(),
{
    if s.len() == 0 { 0 } else {
        leaving_on(s.drop_last(), day) + if s.last().day == day { s.last().quantity as int } else { 0 }
    }
}

/// 品質維持期限が day の前日の在庫（day から廃棄対象になる）。
pub open spec fn expiring_after(s: Seq<Lot>, day: int) -> int
    decreases s.len(),
{
    if s.len() == 0 { 0 } else {
        expiring_after(s.drop_last(), day) + if s.last().expires_on + 1 == day { s.last().available as int } else { 0 }
    }
}
```

```rust
pub proof fn planned_in_step(s: Seq<Incoming>, day: int)
    ensures
        planned_in(s, day + 1) == planned_in(s, day) + arriving_on(s, day + 1),
    decreases s.len(),
{
    if s.len() > 0 {
        planned_in_step(s.drop_last(), day);
    }
}

pub proof fn planned_out_step(s: Seq<Outgoing>, day: int)
    ensures
        planned_out(s, day + 1) == planned_out(s, day) + leaving_on(s, day + 1),
    decreases s.len(),
{
    if s.len() > 0 {
        planned_out_step(s.drop_last(), day);
    }
}

pub proof fn planned_expiry_step(s: Seq<Lot>, day: int)
    ensures
        planned_expiry(s, day + 1) == planned_expiry(s, day) + expiring_after(s, day + 1),
    decreases s.len(),
{
    if s.len() > 0 {
        planned_expiry_step(s.drop_last(), day);
    }
}

/// INV-12 の漸化式：1 日進めると、予定在庫は、その日の入荷・出庫・廃棄の分だけ増減する。
pub proof fn projection_step(lots: Seq<Lot>, inc: Seq<Incoming>, out: Seq<Outgoing>, day: int)
    ensures
        projected_stock(lots, inc, out, day + 1)
            == projected_stock(lots, inc, out, day) + arriving_on(inc, day + 1) - leaving_on(out, day + 1)
            - expiring_after(lots, day + 1),
{
    planned_in_step(inc, day);
    planned_out_step(out, day);
    planned_expiry_step(lots, day);
}
```

実行する関数は、同じ式を `i128` で計算し、件数と数量に上限を置いて、桁あふれしないことを示します（仮定 A-R4：件数 100 万以下、1 件の数量 100 万以下）。

```rust
/// `total` は先頭から畳む形、ここの仕様は末尾から畳む形。同じ値になることを示す。
pub proof fn total_drop_last(s: Seq<Lot>)
    requires
        s.len() > 0,
    ensures
        total(s) == total(s.drop_last()) + lot_sum(s.last()),
    decreases s.len(),
{
    if s.len() > 1 {
        total_drop_last(s.skip(1));
        assert(s.skip(1).drop_last() =~= s.drop_last().skip(1));
        assert(s.skip(1).last() == s.last());
    } else {
        assert(s.drop_last() =~= Seq::<Lot>::empty());
        assert(s.skip(1) =~= Seq::<Lot>::empty());
    }
}

/// 予定在庫を計算する。件数と数量に上限を置くので、桁あふれしない（仮定 A-R4）。
pub fn projected_stock_exec(lots: &Vec<Lot>, inc: &Vec<Incoming>, out: &Vec<Outgoing>, day: i64) -> (r: i128)
    requires
        stock_ok(lots@),
        lots.len() <= PLAN_COUNT_MAX,
        inc.len() <= PLAN_COUNT_MAX,
        out.len() <= PLAN_COUNT_MAX,
        forall|i: int| 0 <= i < inc.len() ==> (#[trigger] inc@[i]).quantity <= PLAN_QUANTITY_MAX,
        forall|i: int| 0 <= i < out.len() ==> (#[trigger] out@[i]).quantity <= PLAN_QUANTITY_MAX,
    ensures
        r == projected_stock(lots@, inc@, out@, day as int),
{
    let mut total_now: i128 = 0;
    let mut expiry: i128 = 0;
    let mut i: usize = 0;
    while i < lots.len()
        invariant
            i <= lots.len(),
            lots.len() <= PLAN_COUNT_MAX,
            stock_ok(lots@),
            total_now == total(lots@.take(i as int)),
            expiry == planned_expiry(lots@.take(i as int), day as int),
            0 <= total_now <= i * LOT_MAX,
            0 <= expiry <= i * LOT_MAX,
        decreases lots.len() - i,
    {
        let l = lots[i];
        proof {
            assert(lot_ok(lots@[i as int]));
            let t = lots@.take(i as int + 1);
            assert(t.drop_last() =~= lots@.take(i as int));
            assert(t.last() == lots@[i as int]);
            total_drop_last(t);
        }
        total_now = total_now + l.available as i128 + l.reserved as i128;
        if l.expires_on < day {
            expiry = expiry + l.available as i128;
        }
        i += 1;
    }
    proof {
        assert(lots@.take(lots.len() as int) =~= lots@);
    }
    let mut planned_in_now: i128 = 0;
    let mut j: usize = 0;
    while j < inc.len()
        invariant
            j <= inc.len(),
            inc.len() <= PLAN_COUNT_MAX,
            forall|k: int| 0 <= k < inc.len() ==> (#[trigger] inc@[k]).quantity <= PLAN_QUANTITY_MAX,
            planned_in_now == planned_in(inc@.take(j as int), day as int),
            0 <= planned_in_now <= j * PLAN_QUANTITY_MAX,
        decreases inc.len() - j,
    {
        proof {
            let t = inc@.take(j as int + 1);
            assert(t.drop_last() =~= inc@.take(j as int));
            assert(t.last() == inc@[j as int]);
        }
        if inc[j].day <= day {
            planned_in_now = planned_in_now + inc[j].quantity as i128;
        }
        j += 1;
    }
    proof {
        assert(inc@.take(inc.len() as int) =~= inc@);
    }
    let mut planned_out_now: i128 = 0;
    let mut k: usize = 0;
    while k < out.len()
        invariant
            k <= out.len(),
            out.len() <= PLAN_COUNT_MAX,
            forall|m: int| 0 <= m < out.len() ==> (#[trigger] out@[m]).quantity <= PLAN_QUANTITY_MAX,
            planned_out_now == planned_out(out@.take(k as int), day as int),
            0 <= planned_out_now <= k * PLAN_QUANTITY_MAX,
        decreases out.len() - k,
    {
        proof {
            let t = out@.take(k as int + 1);
            assert(t.drop_last() =~= out@.take(k as int));
            assert(t.last() == out@[k as int]);
        }
        if out[k].day <= day {
            planned_out_now = planned_out_now + out[k].quantity as i128;
        }
        k += 1;
    }
    proof {
        assert(out@.take(out.len() as int) =~= out@);
    }
    total_now + planned_in_now - planned_out_now - expiry
}
```

テストは、例と漸化式の両方を調べます。

```rust
#[test]
fn projected_stock_adds_incoming_and_subtracts_outgoing_and_expiry() {
    let lots = vec![lot(10, 5, 11), lot(20, 0, 100)];
    let inc = vec![Incoming { day: 12, quantity: 7 }];
    let out = vec![Outgoing { day: 11, quantity: 4 }, Outgoing { day: 13, quantity: 2 }];
    // 10 日目：15 + 20 = 35、入荷・出庫・廃棄はまだ
    assert_eq!(projected_stock_exec(&lots, &inc, &out, 10), 35);
    // 12 日目：35 + 入荷 7 − 出庫 4 − 廃棄（期限 11 の利用可能 10）= 28
    assert_eq!(projected_stock_exec(&lots, &inc, &out, 12), 28);
}

#[test]
fn projected_stock_can_be_negative() {
    let lots = vec![lot(1, 0, 100)];
    let out = vec![Outgoing { day: 5, quantity: 3 }];
    assert_eq!(projected_stock_exec(&lots, &vec![], &out, 5), -2);
}

#[test]
fn the_recurrence_holds_on_an_example() {
    let lots = vec![lot(10, 5, 11), lot(20, 0, 12)];
    let inc = vec![Incoming { day: 12, quantity: 7 }];
    let out = vec![Outgoing { day: 12, quantity: 4 }];
    let step = |day: i64| {
        let arriving: i128 = inc.iter().filter(|i| i.day == day).map(|i| i.quantity as i128).sum();
        let leaving: i128 = out.iter().filter(|o| o.day == day).map(|o| o.quantity as i128).sum();
        let expiring: i128 = lots.iter().filter(|l| l.expires_on + 1 == day).map(|l| l.available as i128).sum();
        arriving - leaving - expiring
    };
    for day in 9..14 {
        assert_eq!(
            projected_stock_exec(&lots, &inc, &out, day + 1),
            projected_stock_exec(&lots, &inc, &out, day) + step(day + 1)
        );
    }
}

proptest! {
    #[test]
    fn the_recurrence_holds_for_any_plan(
        av in proptest::collection::vec((0u64..1000, 0u64..1000, -20i64..40), 0..6),
        inc in proptest::collection::vec((-20i64..40, 0u64..1000), 0..6),
        out in proptest::collection::vec((-20i64..40, 0u64..1000), 0..6),
        day in -20i64..40,
    ) {
        let lots: Vec<Lot> = av.iter().map(|&(a, r, e)| lot(a, r, e)).collect();
        let inc: Vec<Incoming> = inc.iter().map(|&(d, q)| Incoming { day: d, quantity: q }).collect();
        let out: Vec<Outgoing> = out.iter().map(|&(d, q)| Outgoing { day: d, quantity: q }).collect();
        let arriving: i128 = inc.iter().filter(|i| i.day == day + 1).map(|i| i.quantity as i128).sum();
        let leaving: i128 = out.iter().filter(|o| o.day == day + 1).map(|o| o.quantity as i128).sum();
        let expiring: i128 = lots.iter().filter(|l| l.expires_on + 1 == day + 1).map(|l| l.available as i128).sum();
        prop_assert_eq!(
            projected_stock_exec(&lots, &inc, &out, day + 1),
            projected_stock_exec(&lots, &inc, &out, day) + arriving - leaving - expiring
        );
    }
}
```

**壊してみる（廃棄予定を引き忘れる）。**

```text
test inventory::projection::tests::the_recurrence_holds_on_an_example ... FAILED
test inventory::projection::tests::projected_stock_adds_incoming_and_subtracts_outgoing_and_expiry ... FAILED
test inventory::projection::tests::the_recurrence_holds_for_any_plan ... FAILED
test result: FAILED. 1 passed; 3 failed; 0 ignored; 0 measured; 52 filtered out; finished in 0.00s
```

```text
error: postcondition not satisfied
verification results:: 170 verified, 1 errors
```

テスト 3 件と Verus の事後条件（計算結果 = 仕様）が、見つけます。

### 予想の答え合わせ

| 予想 | 答え |
| :-- | :-- |
| 1 | 「古い分を引いて、新しい分を足した」値になる。Verus は自分では知らず、補題 `total_update` で教える |
| 2 | 崩れない。証明は、ロットの並びを前提にしていない（Scala 版の ADR 0004 と同じ） |
| 3 | **Kani は見つけられない**。このハーネスが言っているのは、総量と引き当てた数の合計だけで、使えないロットに触らないことは言っていない（下で確かめます） |
| 4 | 3 つとも見つける |

### 壊してみる

**使えるかの判定を外す。**

```text
test inventory::stock::tests::allocate_does_not_touch_an_expired_lot ... FAILED
test inventory::stock::tests::allocate_does_not_touch_a_lot_that_has_not_arrived ... FAILED
test inventory::stock::tests::allocation_keeps_the_total_and_the_unusable_lots ... FAILED
test result: FAILED. 7 passed; 3 failed; 0 ignored; 0 measured; 33 filtered out; finished in 0.00s
```

```text
VERIFICATION:- SUCCESSFUL
Complete - 1 successfully verified harnesses, 0 failures, 1 total.
```

```text
error: assertion failed
verification results:: 140 verified, 1 errors
error: aborting due to 1 previous error
```

`cargo test` と Verus は見つけます。**Kani は通ります**。ハーネスが、INV-06（使えないロットは触らない）を、表明していないからです。有界検査は、「書いた表明」の範囲でしか調べません。

**引当済に足す行を落とす（総量が変わる）。**

```text
test inventory::stock::tests::allocate_takes_from_the_first_lots ... FAILED
test inventory::stock::tests::allocation_keeps_the_total_and_the_unusable_lots ... FAILED
test result: FAILED. 8 passed; 2 failed; 0 ignored; 0 measured; 33 filtered out; finished in 0.00s
```

```text
	 - Status: FAILURE
VERIFICATION:- FAILED
Complete - 0 successfully verified harnesses, 1 failures, 1 total.
```

```text
error: invariant not satisfied at end of loop body
verification results:: 140 verified, 1 errors
error: aborting due to 1 previous error
```

こちらは 3 つとも見つけます。Verus は、ループの不変条件（総量が変わらない）が、1 周ごとに保てないと指摘します。

## 規則で言うと

| 項目 | 保証すること | 保証しないこと |
| :-- | :-- | :-- |
| 型（`u64`） | 数量は負にならない（INV-01 の前半） | 入荷日と期限の前後（`lot_ok` の条件。`decide` の `ReceiveLot` が確かめる） |
| Verus（`allocate`） | ロット数に上限なく、総量は変わらず、引き当てた数の合計は要求と同じで、使えないロットは変わらない | ロットの並び（呼び出し側の責任） |
| Verus（`allocate_fefo`） | 引き当てたロットより期限の早い、使えるロットは空。総量・使えないロットは `allocate` と同じ | 同じ期限のロットの順（どれが先でもよい）。ロット数・数量に上限（`LOT_MAX`） |
| Verus（予定在庫） | 1 日進めたときの漸化式（INV-12）。計算結果 = 仕様 | 件数 100 万・数量 100 万の上限（A-R4）の外。入荷予定・出庫予定が正しいこと（発注・受注が決める） |
| Verus（`replay_allocations`） | 引当・解放のイベント列は、何件でも総量を変えない | 消費を含む履歴（消費は総量を減らす） |
| Kani | 2 ロットまで、総量と引き当てた数の合計 | 3 ロット以上、**表明に書かなかった性質** |
| proptest | 調べた入力で、総量と使えないロットの不変 | 調べなかった入力 |

**このモデルが成り立たない場面**：同じ期限のロットは、どちらから使っても FEFO の主張を満たすので、先に使われるのは添字の小さい方です。業務上、入荷の早い方を先にしたいなら、別の規則になります。Scala 版は挿入で並べていますが、Rust 版は並べ替えをせず、毎回、最小を選びます（並べ替えの証明を避けるため）。

## 練習問題

1. 補題 `total_update` の呼び出しを、`reserve_pick` から消してみてください。Verus は何と言いますか
2. `allocate` のループの不変条件 `remaining <= usable_available(old.skip(i))` を消すと、どこが落ちますか
3. Kani のハーネスに、使えないロットが変わらないことの表明を足してください。足したあと、「使えるかの判定を外す」誤実装は見つかりますか
4. ロットを 3 つにして、Kani の時間を測ってください。`unwind` はいくつが要りますか

<details>
<summary>ヒント</summary>

1. 総量が変わらないという事後条件が、成り立たないと指摘されます。試して確かめてください
2. 最後に `remaining == 0` を言えなくなり、「引き当てた数の合計が要求と同じ」という事後条件が落ちるはずです
3. 変更前のロットの列を、別の `Vec` に写しておいて、`!usable` のロットだけ比べます
4. この連載では測っていません。手元で確かめてください

</details>

## まとめ

- ロットの並びを `Vec<Lot>` で書き、引当・解放・消費を、ループで書き換えました
- Verus は、ロット数に上限なく、総量の保存と、使えないロットへの不干渉を証明しました。ループを証明するには、「書き換えたら総量がどう変わるか」を言う補題が要ります
- Kani は、2 ロットまでで、**書いた表明だけ**を調べます。使えないロットの不干渉は、表明に書かなかったので、誤実装を見逃しました
- 期限の早い順（FEFO）は、並べ替えずに「毎回、最小を選ぶ」形で書き、Verus が「早いロットは空」を証明しました。選ぶ条件の向きを逆にすると、不変条件が保てず、テストも Verus も落ちます
- 予定在庫の漸化式（INV-12）は、最初から 3 つの補題に分け、末尾から畳む形にそろえて、帰納法 1 行で証明しました

次の第 5 章では、発注と購入単位を扱います。
