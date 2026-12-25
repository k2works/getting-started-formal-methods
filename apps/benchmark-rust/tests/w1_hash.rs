//! W1：Rust の `allocate` の出力が、共通入力の期待ハッシュ（apps/benchmark-data/expected.json）と一致する。
//! 三言語が同じ文字列から同じハッシュを作れることが、計測の前提条件。

use bouquet_benchmark::{data_dir, load_w1, output_hash, run_w1};

#[test]
fn w1_output_hash_matches_expected() {
    let expected: serde_json::Value =
        serde_json::from_str(&std::fs::read_to_string(data_dir().join("expected.json")).unwrap()).unwrap();
    for n in [10, 1000, 10000, 100000] {
        let input = load_w1(n);
        let out = run_w1(&input);
        assert_eq!(
            output_hash(&out),
            expected[n.to_string()]["outputSha256"].as_str().unwrap(),
            "n = {n}"
        );
        // 記録（gulp article:record --series=compare）が読む行。三言語で同じ形式
        println!("[W1 hash match] rust n={n}");
    }
}
