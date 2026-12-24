use crate::product::{LeadTimeDays, PurchaseUnit, Quantity};
use vstd::prelude::*;

verus! {

// article:begin purchase-order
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
// article:end purchase-order

// article:begin is-multiple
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
// article:end is-multiple

// article:begin meets-lead-time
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
// article:end meets-lead-time

// article:begin place-order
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
// article:end place-order

} // verus!

#[cfg(test)]
mod tests {
    use super::*;
    use proptest::prelude::*;

    fn q(v: i64) -> Quantity {
        Quantity::new(v).unwrap()
    }
    fn u(v: i64) -> PurchaseUnit {
        PurchaseUnit::new(v).unwrap()
    }
    fn lt(v: i64) -> LeadTimeDays {
        LeadTimeDays::new(v).unwrap()
    }

    // article:begin purchase-tests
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
    // article:end purchase-tests

    // article:begin purchase-property
    proptest! {
        #[test]
        fn accepted_exactly_when_both_invariants_hold(
            quantity in 1i64..1000, unit in 1i64..50, lead in 0i64..30, ordered in -1000i64..1000, expected in -1000i64..1100,
        ) {
            let r = place_order(1, 1, 1, q(quantity), u(unit), lt(lead), ordered, expected);
            prop_assert_eq!(r.is_ok(), quantity % unit == 0 && expected >= ordered + lead);
        }
    }
    // article:end purchase-property
}

// article:begin purchase-proof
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
// article:end purchase-proof
