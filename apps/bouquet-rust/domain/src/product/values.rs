use vstd::prelude::*;

verus! {

// article:begin quantity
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
// article:end quantity

/// 品質維持日数：入荷後に花束へ使える日数（1 以上）。
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct ShelfLifeDays {
    value: u64,
}

impl ShelfLifeDays {
    #[verifier::type_invariant]
    spec fn well_formed(self) -> bool {
        0 < self.value
    }

    pub closed spec fn spec_value(self) -> u64 {
        self.value
    }

    pub fn new(value: i64) -> (r: Result<ShelfLifeDays, ProductError>)
        ensures
            value <= 0 ==> r == Err::<ShelfLifeDays, ProductError>(ProductError::NonPositiveShelfLife),
            value > 0 ==> (r is Ok && r->Ok_0.spec_value() == value),
    {
        if value <= 0 {
            Err(ProductError::NonPositiveShelfLife)
        } else {
            Ok(ShelfLifeDays { value: value as u64 })
        }
    }

    pub fn get(&self) -> (r: u64)
        ensures
            r == self.spec_value(),
            0 < r,
    {
        proof {
            use_type_invariant(self);
        }
        self.value
    }
}

/// 購入単位：発注できる数量の単位（1 以上）。
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct PurchaseUnit {
    value: u64,
}

impl PurchaseUnit {
    #[verifier::type_invariant]
    spec fn well_formed(self) -> bool {
        0 < self.value
    }

    pub closed spec fn spec_value(self) -> u64 {
        self.value
    }

    pub fn new(value: i64) -> (r: Result<PurchaseUnit, ProductError>)
        ensures
            value <= 0 ==> r == Err::<PurchaseUnit, ProductError>(ProductError::NonPositivePurchaseUnit),
            value > 0 ==> (r is Ok && r->Ok_0.spec_value() == value),
    {
        if value <= 0 {
            Err(ProductError::NonPositivePurchaseUnit)
        } else {
            Ok(PurchaseUnit { value: value as u64 })
        }
    }

    pub fn get(&self) -> (r: u64)
        ensures
            r == self.spec_value(),
            0 < r,
    {
        proof {
            use_type_invariant(self);
        }
        self.value
    }
}

/// リードタイム：発注から入荷までの日数（0 以上。当日入荷を許す）。
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct LeadTimeDays {
    value: u64,
}

impl LeadTimeDays {
    pub closed spec fn spec_value(self) -> u64 {
        self.value
    }

    pub fn new(value: i64) -> (r: Result<LeadTimeDays, ProductError>)
        ensures
            value < 0 ==> r == Err::<LeadTimeDays, ProductError>(ProductError::NegativeLeadTime),
            value >= 0 ==> (r is Ok && r->Ok_0.spec_value() == value),
    {
        if value < 0 {
            Err(ProductError::NegativeLeadTime)
        } else {
            Ok(LeadTimeDays { value: value as u64 })
        }
    }

    pub fn get(&self) -> (r: u64)
        ensures
            r == self.spec_value(),
    {
        self.value
    }
}

} // verus!

#[cfg(test)]
mod tests {
    use super::*;
    use proptest::prelude::*;

    // article:begin value-object-tests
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
    // article:end value-object-tests

    proptest! {
        // article:begin quantity-property
        #[test]
        fn quantity_new_succeeds_exactly_inside_the_range(n in -2_000_000i64..=2_000_000) {
            let ok = Quantity::new(n).is_ok();
            prop_assert_eq!(ok, 1 <= n && n <= MAX_QUANTITY as i64);
        }
        // article:end quantity-property
    }
}

#[cfg(kani)]
mod proofs {
    use super::*;

    // article:begin quantity-proof
    #[kani::proof]
    fn quantity_new_succeeds_exactly_inside_the_range() {
        let n: i64 = kani::any();
        let ok = Quantity::new(n).is_ok();
        assert!(ok == (1 <= n && n <= MAX_QUANTITY as i64));
    }
    // article:end quantity-proof
}
