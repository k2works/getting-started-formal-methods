//! W5：ロック付きの引当の合計は、スレッド数によらず在庫ちょうど（二重引当 0）。ロック無しの超過は参考として出す（件数は実行ごとに違う）。

use bouquet_benchmark::{run_w5_locked, run_w5_unlocked, W5_STOCK};

#[test]
fn w5_locked_grants_exactly_the_stock() {
    for threads in [1usize, 4, 16] {
        assert_eq!(run_w5_locked(threads), W5_STOCK, "threads = {threads}");
        println!("[W5 hash match] rust n={threads}");
        println!("[W5 unlocked over-grant] rust threads={threads} over={}", run_w5_unlocked(threads) as i64 - W5_STOCK as i64);
    }
}
