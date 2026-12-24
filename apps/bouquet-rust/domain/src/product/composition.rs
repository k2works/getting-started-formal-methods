use super::values::*;
#[allow(unused_imports)]
use vstd::arithmetic::mul::*;
use vstd::prelude::*;

verus! {

/// 商品構成の 1 行：単品と、花束 1 個に必要な数量。
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct CompositionLine {
    pub item: ItemId,
    pub quantity: Quantity,
}

/// 必要量の 1 行：単品と、花束を `n` 個作るのに必要な総数（数量 × 個数）。
/// `Quantity` の上限（100 万）を超えうるので、`Quantity` ではなく `u64`（上限 × 上限 = 10¹² まで）で持つ。
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct RequiredLine {
    pub item: ItemId,
    pub amount: u64,
}

/// 商品構成。BR-04: 商品（花束）は、単品と数量の組合せとして事前に定義する。
/// 仮定 A-4・A-5: 構成は空にできず、同じ単品は 1 回だけ出る。
#[derive(Debug)]
pub struct Composition {
    product: ProductId,
    lines: Vec<CompositionLine>,
}

impl Composition {
    // article:begin composition-new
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
    // article:end composition-new

    pub fn product(&self) -> (r: ProductId) {
        self.product
    }

    pub fn lines(&self) -> (r: &Vec<CompositionLine>)
        ensures
            r@ == self.spec_lines(),
            r.len() > 0,
    {
        proof {
            use_type_invariant(self);
        }
        &self.lines
    }

    /// 各行の数量を花束の個数倍にする。必要量の 1 行は、元の行の数量 × 個数になる。
    // article:begin scale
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
    // article:end scale
}

} // verus!

#[cfg(test)]
mod tests {
    use super::*;
    use proptest::prelude::*;

    fn line(item: u64, quantity: i64) -> CompositionLine {
        CompositionLine { item: ItemId(item), quantity: Quantity::new(quantity).unwrap() }
    }

    fn amounts(lines: &[RequiredLine]) -> Vec<(u64, u64)> {
        lines.iter().map(|l| (l.item.0, l.amount)).collect()
    }

    #[test]
    fn a_composition_is_made_of_items_and_quantities() {
        let c = Composition::new(ProductId(1), vec![line(1, 3), line(2, 5)]).unwrap();
        assert_eq!(c.product(), ProductId(1));
        assert_eq!(c.lines().len(), 2);
    }

    #[test]
    fn an_empty_composition_is_rejected() {
        assert_eq!(Composition::new(ProductId(1), vec![]).unwrap_err(), ProductError::EmptyComposition);
    }

    #[test]
    fn the_same_item_twice_is_rejected() {
        let r = Composition::new(ProductId(1), vec![line(1, 3), line(2, 5), line(1, 2)]);
        assert_eq!(r.unwrap_err(), ProductError::DuplicateItem(ItemId(1)));
    }

    // article:begin scale-tests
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
    // article:end scale-tests

    proptest! {
        // article:begin scale-property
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
        // article:end scale-property

        #[test]
        fn a_duplicate_item_is_rejected_wherever_it_appears(
            len in 2usize..8,
            a in 0usize..8,
            b in 0usize..8,
        ) {
            let (a, b) = (a % len, b % len);
            prop_assume!(a != b);
            let lines: Vec<_> = (0..len).map(|i| line(if i == b { a as u64 } else { i as u64 }, 1)).collect();
            prop_assert!(matches!(Composition::new(ProductId(1), lines), Err(ProductError::DuplicateItem(_))));
        }
    }
}

#[cfg(kani)]
mod proofs {
    use super::*;

    // article:begin scale-proof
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
    // article:end scale-proof
}
