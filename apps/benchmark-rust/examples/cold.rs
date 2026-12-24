//! コールド実行：プロセスを起動して、W2（受注）を 1 回だけ実行して終わる。ピークメモリと起動〜終了の時間を、
//! `/usr/bin/time -v` で測る（ops の手順は付録 A）。使い方: cold <n>（W2 の注文の件数）
use bouquet_benchmark::{load_w2, run_w2, w2_hash};

fn main() {
    let n: u32 = std::env::args().nth(1).expect("cold <n>").parse().unwrap();
    let rows = load_w2(n);
    let out = run_w2(&rows);
    println!("{}", w2_hash(&out));
}
