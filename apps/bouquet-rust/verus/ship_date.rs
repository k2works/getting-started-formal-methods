use vstd::prelude::*;

verus! {

// article:begin verus-ship-date
/// INV-02: 出荷日は届け日の前日。`int` は数学的な整数（桁あふれがない）。
/// 実装は `i64`。`i64::MIN` の前日は表せないので、前提条件で除く。
pub fn ship_date(delivery: i64) -> (res: i64)
    requires
        delivery > i64::MIN,
    ensures
        res + 1 == delivery,
{
    delivery - 1
}
// article:end verus-ship-date

fn main() {}

} // verus!
