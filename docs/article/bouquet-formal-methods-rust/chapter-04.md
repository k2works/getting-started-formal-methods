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
test result: ok. 66 passed; 0 failed; ...
Complete - 7 successfully verified harnesses, 0 failures, 7 total.
verification results:: 152 verified, 0 errors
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
| Verus（`allocate`） | ロット数に上限なく、総量は変わらず、引き当てた数の合計は要求と同じで、使えないロットは変わらない | ロットの並び（FEFO。この版は、並べ替えを実装していない） |
| Verus（`replay_allocations`） | 引当・解放のイベント列は、何件でも総量を変えない | 消費を含む履歴（消費は総量を減らす） |
| Kani | 2 ロットまで、総量と引き当てた数の合計 | 3 ロット以上、**表明に書かなかった性質** |
| proptest | 調べた入力で、総量と使えないロットの不変 | 調べなかった入力 |

**このモデルが成り立たない場面**：ロットの並び（期限の早い順）を実装していないので、廃棄が増える運用の評価はできません。Scala 版は挿入で並べていますが、安全性の証明は並びを前提にしていないので、Rust 版では並べ替えを後回しにしました（計画の仮定として記録します）。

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
- 在庫推移（INV-12）と、期限の早い順（FEFO）の並べ替えは、この版では実装していません

次の第 5 章では、発注と購入単位を扱います。
