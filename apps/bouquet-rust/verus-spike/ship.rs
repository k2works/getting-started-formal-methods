use vstd::prelude::*;

verus! {

pub struct Day { pub value: int }

/// INV-02: 出荷日は届け日の前日（Scala 版と同じ。int は数学的整数）
pub open spec fn ship_date_spec(delivery: int) -> int { delivery - 1 }

/// 実装は i64。前提条件で i64::MIN を除く。
pub fn ship_date(delivery: i64) -> (res: i64)
    requires delivery > i64::MIN,
    ensures res + 1 == delivery,
{
    delivery - 1
}

fn main() {}

} // verus!
