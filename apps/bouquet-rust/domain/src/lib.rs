//! 花束問題（Rust 版）R0 スパイク: INV-02「出荷日は届け日の前日」。

/// 1970-01-01 からの日数。
#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord)]
pub struct Day(pub i64);

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct DeliveryDate(pub Day);

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct ShipDate(pub Day);

/// 届け日から出荷日を求める。INV-02: 出荷日は届け日の前日。
///
/// `i64::MIN` では 1 日戻せない。Scala 版（BigInt）にない前提条件で、Rust 版の最初の違い。
pub fn ship_date(delivery: DeliveryDate) -> Option<ShipDate> {
    delivery.0 .0.checked_sub(1).map(|d| ShipDate(Day(d)))
}

#[cfg(test)]
mod tests {
    use super::*;
    use proptest::prelude::*;

    #[test]
    fn june_10_ships_june_9() {
        assert_eq!(ship_date(DeliveryDate(Day(10))), Some(ShipDate(Day(9))));
    }

    proptest! {
        #[test]
        fn ship_date_is_the_day_before(d in any::<i64>()) {
            match ship_date(DeliveryDate(Day(d))) {
                Some(s) => prop_assert_eq!(s.0 .0 + 1, d),
                None => prop_assert_eq!(d, i64::MIN),
            }
        }
    }
}

#[cfg(kani)]
mod proofs {
    use super::*;

    #[kani::proof]
    fn ship_date_is_the_day_before() {
        let d: i64 = kani::any();
        match ship_date(DeliveryDate(Day(d))) {
            Some(s) => assert!(s.0 .0 + 1 == d),
            None => assert!(d == i64::MIN),
        }
    }
}
