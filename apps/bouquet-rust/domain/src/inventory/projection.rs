#[cfg(verus_keep_ghost)]
use super::stock::{lot_ok, lot_sum, stock_ok, total};
use super::stock::{Lot, LOT_MAX};
use vstd::prelude::*;

verus! {

/// 入荷予定（発注が決める）。
#[derive(Clone, Copy)]
pub struct Incoming {
    pub day: i64,
    pub quantity: u64,
}

/// 出庫予定（受注の出荷日と、商品構成から求めた単品の数量）。
#[derive(Clone, Copy)]
pub struct Outgoing {
    pub day: i64,
    pub quantity: u64,
}

/// 入荷予定・出庫予定の数量の上限（A-R1 と同じ 100 万）と、件数の上限（仮定 A-R4）。
pub const PLAN_QUANTITY_MAX: u64 = 1_000_000;
pub const PLAN_COUNT_MAX: usize = 1_000_000;

// article:begin projection-spec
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
// article:end projection-spec

// article:begin projection-step-spec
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
// article:end projection-step-spec

// article:begin projection-step-lemmas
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
// article:end projection-step-lemmas

// article:begin projection-exec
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
// article:end projection-exec

} // verus!

#[cfg(test)]
mod tests {
    use super::*;
    use proptest::prelude::*;

    fn lot(available: u64, reserved: u64, expires_on: i64) -> Lot {
        Lot { id: 1, item: 1, available, reserved, arrived_on: 0, expires_on }
    }

    // article:begin projection-tests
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
    // article:end projection-tests
}
