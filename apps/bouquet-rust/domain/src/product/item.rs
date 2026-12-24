use super::values::*;
use vstd::prelude::*;

verus! {

/// 単品（花の材料）。BR-05: 仕入先は 1 つだけ持つ（型で表す）。
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Item {
    pub id: ItemId,
    pub shelf_life: ShelfLifeDays,
    pub purchase_unit: PurchaseUnit,
    pub lead_time: LeadTimeDays,
    pub supplier: SupplierId,
}

impl Item {
    /// 外部入力（数値）から単品を作る。最初に見つかった不正（品質維持日数 → 購入単位 → リードタイムの順）で `Err` を返す。
    pub fn new(id: u64, shelf_life: i64, purchase_unit: i64, lead_time: i64, supplier: u64) -> (r: Result<Item, ProductError>)
        ensures
            shelf_life <= 0 ==> r == Err::<Item, ProductError>(ProductError::NonPositiveShelfLife),
            shelf_life > 0 && purchase_unit <= 0 ==> r == Err::<Item, ProductError>(ProductError::NonPositivePurchaseUnit),
            shelf_life > 0 && purchase_unit > 0 && lead_time < 0 ==> r == Err::<Item, ProductError>(ProductError::NegativeLeadTime),
            shelf_life > 0 && purchase_unit > 0 && lead_time >= 0 ==> r is Ok,
    {
        let s = match ShelfLifeDays::new(shelf_life) {
            Ok(s) => s,
            Err(e) => return Err(e),
        };
        let p = match PurchaseUnit::new(purchase_unit) {
            Ok(p) => p,
            Err(e) => return Err(e),
        };
        let l = match LeadTimeDays::new(lead_time) {
            Ok(l) => l,
            Err(e) => return Err(e),
        };
        Ok(Item { id: ItemId(id), shelf_life: s, purchase_unit: p, lead_time: l, supplier: SupplierId(supplier) })
    }
}

} // verus!

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_valid_item_has_exactly_one_supplier() {
        let item = Item::new(1, 3, 10, 0, 7).unwrap();
        assert_eq!(item.supplier, SupplierId(7));
        assert_eq!(item.shelf_life.get(), 3);
    }

    #[test]
    fn the_first_invalid_attribute_is_reported() {
        assert_eq!(Item::new(1, 0, 10, 0, 7), Err(ProductError::NonPositiveShelfLife));
        assert_eq!(Item::new(1, 3, 0, 0, 7), Err(ProductError::NonPositivePurchaseUnit));
        assert_eq!(Item::new(1, 3, 10, -1, 7), Err(ProductError::NegativeLeadTime));
        assert_eq!(Item::new(1, 0, 0, -1, 7), Err(ProductError::NonPositiveShelfLife));
    }
}
