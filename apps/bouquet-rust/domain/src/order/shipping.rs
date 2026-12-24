// article:begin day-model
/// ドメインの日付。1970-01-01 からの日数で表す。
///
/// Scala 版は `BigInt` だった。Rust 版は `i64` なので、表せる範囲に端がある。
#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord)]
pub struct Day(pub i64);

/// 届け日：得意先が花束を受け取る日
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct DeliveryDate(pub Day);

/// 出荷日：花束を結束して出荷する日
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct ShipDate(pub Day);
// article:end day-model

// article:begin ship-date
/// 届け日から出荷日を求める。
///
/// INV-02（出典 BR-02）: 出荷日は届け日の前日である。
/// `i64::MIN` の前日は表せないので `None` を返す。
pub fn ship_date(delivery: DeliveryDate) -> Option<ShipDate> {
    delivery.0 .0.checked_sub(1).map(|d| ShipDate(Day(d)))
}
// article:end ship-date

// article:begin ship-date-tests
#[cfg(test)]
mod tests {
    use super::*;
    use proptest::prelude::*;

    #[test]
    fn december_25_ships_december_24() {
        // 2026-12-25 は 1970-01-01 から 20812 日目
        assert_eq!(ship_date(DeliveryDate(Day(20812))), Some(ShipDate(Day(20811))));
    }

    #[test]
    fn the_earliest_day_has_no_ship_date() {
        assert_eq!(ship_date(DeliveryDate(Day(i64::MIN))), None);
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
// article:end ship-date-tests

// article:begin ship-date-proof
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
// article:end ship-date-proof
