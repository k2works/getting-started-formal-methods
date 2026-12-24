use super::stock::{Lot, Pick};
#[cfg(verus_keep_ghost)]
use super::stock::{
    lot_ok, stock_ok, sum_picks, sum_picks_push, total, total_update, usable_available, usable_on, usable_part, usable_update,
};
use vstd::prelude::*;

verus! {

// article:begin fefo-spec
/// 出荷日に使えて、利用可能数量が残っているロット。
pub open spec fn has_stock(l: Lot, day: i64) -> bool {
    usable_on(l, day) && l.available > 0
}

/// 使えるロットに利用可能数量が 1 つもなければ、使える数量の合計は 0。
proof fn usable_zero(s: Seq<Lot>, day: i64)
    requires
        forall|j: int| 0 <= j < s.len() ==> !#[trigger] has_stock(s[j], day),
    ensures
        usable_available(s, day) == 0,
    decreases s.len(),
{
    if s.len() > 0 {
        assert(!has_stock(s[0], day));
        assert(usable_part(s[0], day) == 0);
        assert(s.skip(1).len() == s.len() - 1);
        assert forall|j: int| 0 <= j < s.skip(1).len() implies !#[trigger] has_stock(s.skip(1)[j], day) by {
            assert(s.skip(1)[j] == s[j + 1]);
        }
        usable_zero(s.skip(1), day);
    }
}
// article:end fefo-spec

// article:begin earliest-usable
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
// article:end earliest-usable

// article:begin allocate-fefo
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
// article:end allocate-fefo

} // verus!

#[cfg(test)]
mod tests {
    use super::*;
    use proptest::prelude::*;

    const DAY: i64 = 100;

    fn lot(id: u64, available: u64, arrived_on: i64, expires_on: i64) -> Lot {
        Lot { id, item: 1, available, reserved: 0, arrived_on, expires_on }
    }

    // article:begin fefo-tests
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
    // article:end fefo-tests

    proptest! {
        #[test]
        fn fefo_never_leaves_an_earlier_lot_while_using_a_later_one(
            raw in proptest::collection::vec((0u64..50, 0i64..30), 1..6),
            need_ratio in 0u64..=100,
        ) {
            let lots0: Vec<Lot> = raw.iter().enumerate()
                .map(|(i, &(a, e))| lot(i as u64, a, 0, DAY + e))
                .collect();
            let usable: u64 = lots0.iter().map(|l| l.available).sum();
            let need = usable * need_ratio / 100;
            let mut lots = lots0.clone();
            allocate_fefo(&mut lots, DAY, need);
            for (j, lj) in lots0.iter().enumerate() {
                for (k, lk) in lots0.iter().enumerate() {
                    if lj.expires_on < lk.expires_on && lots[k].available < lk.available {
                        prop_assert_eq!(lots[j].available, 0);
                    }
                }
            }
        }
    }
}
