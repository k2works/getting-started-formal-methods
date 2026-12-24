//! W2：Rust の `decide`・`evolve` の最終状態が、共通入力の期待ハッシュ（apps/benchmark-data/expected_w2.json）と一致する。

use bouquet_benchmark::{data_dir, load_w2, run_w2, w2_hash};

#[test]
fn w2_output_hash_matches_expected() {
    let expected: serde_json::Value =
        serde_json::from_str(&std::fs::read_to_string(data_dir().join("expected_w2.json")).unwrap()).unwrap();
    for n in [1000, 30000, 300000] {
        let out = run_w2(&load_w2(n));
        assert_eq!(w2_hash(&out), expected[n.to_string()]["outputSha256"].as_str().unwrap(), "n = {n}");
        println!("[W2 hash match] rust n={n}");
    }
}
