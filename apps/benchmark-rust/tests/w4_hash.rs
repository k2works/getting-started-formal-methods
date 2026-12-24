//! W4：Rust の `replay_allocations` の最終在庫が、共通入力の期待ハッシュ（apps/benchmark-data/expected_w4.json）と一致する。

use bouquet_benchmark::{data_dir, load_w4, run_w4, w4_hash};

#[test]
fn w4_output_hash_matches_expected() {
    let expected: serde_json::Value =
        serde_json::from_str(&std::fs::read_to_string(data_dir().join("expected_w4.json")).unwrap()).unwrap();
    for (l, m) in [(100u32, 10000u32), (1000, 10000)] {
        let out = run_w4(&load_w4(l, m));
        assert_eq!(w4_hash(&out), expected[format!("{l}_{m}")]["outputSha256"].as_str().unwrap(), "l = {l}, m = {m}");
        println!("[W4 hash match] rust n={l}_{m}");
    }
}
