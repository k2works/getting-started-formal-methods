use crate::product::Quantity;
#[allow(unused_imports)]
use vstd::arithmetic::mul::*;
use vstd::prelude::*;

verus! {

/// ロット 1 つの数量（利用可能 + 引当済）の上限（仮定 A-R3）。
/// 数量の上限 100 万 × 1,000 ロット分。合計が `u64` に収まる範囲で、桁あふれを避ける。
pub const LOT_MAX: u64 = 1_000_000_000;

// article:begin lot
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
// article:end lot

// article:begin usable-on
/// 出荷日に使えるロットか（INV-06）。入荷済で、品質維持期限を過ぎていない。
pub open spec fn usable_on(l: Lot, day: i64) -> bool {
    l.arrived_on <= day && day <= l.expires_on
}

pub open spec fn usable_part(l: Lot, day: i64) -> int {
    if usable_on(l, day) { l.available as int } else { 0 }
}
// article:end usable-on

// article:begin total-of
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
// article:end total-of

// article:begin update-lemmas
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
// article:end update-lemmas

// article:begin reserve-pick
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
// article:end reserve-pick

// article:begin release-pick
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
// article:end release-pick

// article:begin consume-pick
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
// article:end consume-pick

// article:begin allocate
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
// article:end allocate

// article:begin inventory-types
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
// article:end inventory-types

pub open spec fn contains_lot(lots: Seq<Lot>, id: u64) -> bool {
    exists|i: int| 0 <= i < lots.len() && (#[trigger] lots[i]).id == id
}

/// 使える利用可能数量の合計は、ロット数 × 上限を超えない。
proof fn usable_bounded(s: Seq<Lot>, day: i64)
    requires
        stock_ok(s),
    ensures
        usable_available(s, day) <= s.len() * LOT_MAX,
    decreases s.len(),
{
    if s.len() > 0 {
        assert(lot_ok(s[0]));
        assert(stock_ok(s.skip(1))) by {
            assert forall|i: int| 0 <= i < s.skip(1).len() implies #[trigger] lot_ok(s.skip(1)[i]) by {
                assert(lot_ok(s[i + 1]));
            }
        }
        usable_bounded(s.skip(1), day);
        assert((s.len() - 1) * LOT_MAX + LOT_MAX == s.len() * LOT_MAX) by (nonlinear_arith);
    }
}

// article:begin usable-total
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
// article:end usable-total

fn copy_lots(lots: &Vec<Lot>) -> (r: Vec<Lot>)
    ensures
        r@ == lots@,
{
    let mut r: Vec<Lot> = Vec::new();
    let mut i: usize = 0;
    while i < lots.len()
        invariant
            i <= lots.len(),
            r@ == lots@.take(i as int),
        decreases lots.len() - i,
    {
        r.push(lots[i]);
        proof {
            assert(lots@.take(i as int + 1) =~= lots@.take(i as int).push(lots@[i as int]));
        }
        i += 1;
    }
    proof {
        assert(lots@.take(lots.len() as int) =~= lots@);
    }
    r
}

fn has_lot(lots: &Vec<Lot>, id: u64) -> (r: bool)
    ensures
        r == contains_lot(lots@, id),
{
    let mut i: usize = 0;
    while i < lots.len()
        invariant
            i <= lots.len(),
            forall|j: int| 0 <= j < i ==> (#[trigger] lots@[j]).id != id,
        decreases lots.len() - i,
    {
        if lots[i].id == id {
            return true;
        }
        i += 1;
    }
    false
}

// article:begin inventory-decide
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
// article:end inventory-decide

fn copy_picks(picks: &Vec<Pick>) -> (r: Vec<Pick>)
    ensures
        r@ == picks@,
{
    let mut r: Vec<Pick> = Vec::new();
    let mut i: usize = 0;
    while i < picks.len()
        invariant
            i <= picks.len(),
            r@ == picks@.take(i as int),
        decreases picks.len() - i,
    {
        r.push(picks[i]);
        proof {
            assert(picks@.take(i as int + 1) =~= picks@.take(i as int).push(picks@[i as int]));
        }
        i += 1;
    }
    proof {
        assert(picks@.take(picks.len() as int) =~= picks@);
    }
    r
}

// article:begin inventory-evolve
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
// article:end inventory-evolve

pub open spec fn only_allocations(events: Seq<InventoryEvent>) -> bool {
    forall|i: int|
        0 <= i < events.len() ==> (#[trigger] events[i] is StockAllocated || events[i] is StockReleased)
}

// article:begin inventory-replay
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
// article:end inventory-replay

} // verus!

#[cfg(test)]
mod tests {
    use super::*;
    use crate::product::Quantity;
    use proptest::prelude::*;

    const DAY: i64 = 20811;

    fn lot(id: u64, available: u64, reserved: u64, arrived_on: i64, expires_on: i64) -> Lot {
        Lot { id, item: 1, available, reserved, arrived_on, expires_on }
    }

    fn total_of(lots: &[Lot]) -> u64 {
        lots.iter().map(|l| l.available + l.reserved).sum()
    }

    // article:begin allocate-tests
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
    // article:end allocate-tests

    #[test]
    fn insufficient_stock_reports_the_shortage() {
        let lots = vec![lot(1, 3, 0, 0, 100000), lot(2, 0, 4, 0, 100000)];
        let c = InventoryCommand::Allocate { order_id: 1, ship_day: DAY, quantity: Quantity::new(5).unwrap() };
        assert_eq!(decide(&lots, &c), Err(InventoryError::InsufficientStock { order_id: 1, ship_day: DAY, short: 2 }));
    }

    #[test]
    fn a_lot_cannot_be_received_twice() {
        let lots = vec![lot(1, 3, 0, 0, 100000)];
        let c = InventoryCommand::ReceiveLot { lot: lot(1, 9, 0, 0, 100000) };
        assert_eq!(decide(&lots, &c), Err(InventoryError::DuplicateLot { lot: 1 }));
    }

    #[test]
    fn a_lot_arriving_after_it_expires_is_invalid() {
        let c = InventoryCommand::ReceiveLot { lot: lot(1, 9, 0, 10, 5) };
        assert_eq!(decide(&Vec::new(), &c), Err(InventoryError::InvalidLot { lot: 1 }));
    }

    #[test]
    fn release_gives_the_reserved_quantity_back() {
        let mut lots = vec![lot(1, 0, 5, 0, 100000)];
        release_pick(&mut lots, 1, 3);
        assert_eq!((lots[0].available, lots[0].reserved), (3, 2));
    }

    #[test]
    fn consume_takes_at_most_the_reserved_quantity() {
        let mut lots = vec![lot(1, 4, 2, 0, 100000)];
        assert_eq!(consume_pick(&mut lots, 1, 5), 2);
        assert_eq!((lots[0].available, lots[0].reserved), (4, 0));
    }

    // article:begin allocate-property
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
    // article:end allocate-property

    #[test]
    fn replaying_allocations_keeps_the_total() {
        let mut lots = vec![lot(1, 5, 0, 0, 100000), lot(2, 10, 0, 0, 100000)];
        let events = vec![
            InventoryEvent::StockAllocated { order_id: 1, ship_day: DAY, picks: vec![Pick { lot: 1, quantity: 4 }] },
            InventoryEvent::StockReleased { order_id: 1, picks: vec![Pick { lot: 1, quantity: 1 }] },
        ];
        replay_allocations(&mut lots, &events);
        assert_eq!(total_of(&lots), 15);
        assert_eq!((lots[0].available, lots[0].reserved), (2, 3));
    }
}

// article:begin allocate-proof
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
// article:end allocate-proof
