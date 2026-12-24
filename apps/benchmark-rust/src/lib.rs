//! 三言語比較編の W1（FEFO 引当）。ドメインの `allocate` を、共通入力で呼ぶだけの薄い殻。
//! ドメインのコードは変更しない。

use bouquet_domain::inventory::{allocate, Lot, Pick};
use sha2::{Digest, Sha256};
use std::path::PathBuf;

pub struct W1Input {
    pub day: i64,
    pub need: u64,
    pub lots: Vec<Lot>,
}

pub struct W1Output {
    pub lots: Vec<Lot>,
    pub picks: Vec<Pick>,
}

/// 共通入力の置き場（apps/benchmark-data）
pub fn data_dir() -> PathBuf {
    PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("..").join("benchmark-data")
}

/// `ops/scripts/benchmark/generate.js` が作る `w1_<n>.json` を読む
pub fn load_w1(n: u32) -> W1Input {
    let path = data_dir().join(format!("w1_{n}.json"));
    let text = std::fs::read_to_string(&path)
        .unwrap_or_else(|e| panic!("{} を読めません（node ops/scripts/benchmark/generate.js で作る）: {e}", path.display()));
    let v: serde_json::Value = serde_json::from_str(&text).unwrap();
    let lots = v["lots"]
        .as_array()
        .unwrap()
        .iter()
        .map(|l| Lot {
            id: l[0].as_u64().unwrap(),
            item: l[1].as_u64().unwrap(),
            available: l[2].as_u64().unwrap(),
            reserved: l[3].as_u64().unwrap(),
            arrived_on: l[4].as_i64().unwrap(),
            expires_on: l[5].as_i64().unwrap(),
        })
        .collect();
    W1Input { day: v["day"].as_i64().unwrap(), need: v["need"].as_u64().unwrap(), lots }
}

/// 入力を複製して引き当てる（入力そのものは変えない）
pub fn run_w1(input: &W1Input) -> W1Output {
    let mut lots = input.lots.clone();
    let picks = allocate(&mut lots, input.day, input.need);
    W1Output { lots, picks }
}

/// 出力の正規形：`id:available:reserved` をカンマでつなぎ、`|` のあとに `lot:quantity` をつなぐ
pub fn canonical_output(out: &W1Output) -> String {
    let a: Vec<String> = out.lots.iter().map(|l| format!("{}:{}:{}", l.id, l.available, l.reserved)).collect();
    let b: Vec<String> = out.picks.iter().map(|p| format!("{}:{}", p.lot, p.quantity)).collect();
    format!("{}|{}", a.join(","), b.join(","))
}

pub fn output_hash(out: &W1Output) -> String {
    let digest = Sha256::digest(canonical_output(out).as_bytes());
    digest.iter().map(|b| format!("{b:02x}")).collect()
}
