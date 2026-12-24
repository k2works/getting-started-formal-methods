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

/// 複製済みのロットを渡して引き当てる（入力の複製を計測区間の外に出す参考値用）
pub fn run_w1_on(mut lots: Vec<Lot>, day: i64, need: u64) -> W1Output {
    let picks = allocate(&mut lots, day, need);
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

// ---------- W2：受注の状態遷移（Decider）----------

use bouquet_domain::order::{decide, evolve, OrderCommand, OrderState};
use bouquet_domain::product::Quantity;

/// 注文の 1 行：[orderId, customer, product, quantity, destination, deliveryDate, newDate, stockEnough]
pub struct W2Row {
    pub id: u64,
    pub customer: u64,
    pub product: u64,
    pub quantity: i64,
    pub destination: u64,
    pub delivery: i64,
    pub new_date: i64,
    pub stock_enough: bool,
}

pub fn load_w2(n: u32) -> Vec<W2Row> {
    let path = data_dir().join(format!("w2_{n}.json"));
    let text = std::fs::read_to_string(&path)
        .unwrap_or_else(|e| panic!("{} を読めません（node ops/scripts/benchmark/generate.js で作る）: {e}", path.display()));
    let v: serde_json::Value = serde_json::from_str(&text).unwrap();
    v["orders"]
        .as_array()
        .unwrap()
        .iter()
        .map(|r| W2Row {
            id: r[0].as_u64().unwrap(),
            customer: r[1].as_u64().unwrap(),
            product: r[2].as_u64().unwrap(),
            quantity: r[3].as_i64().unwrap(),
            destination: r[4].as_u64().unwrap(),
            delivery: r[5].as_i64().unwrap(),
            new_date: r[6].as_i64().unwrap(),
            stock_enough: r[7].as_u64().unwrap() == 1,
        })
        .collect()
}

/// 全注文の Place、全注文の Change、全注文の Ship の順に、コマンドを `decide` で決め、イベントを `evolve` で適用する。
/// 戻り値は、注文ごとの（最終状態の印、出荷日）。
pub fn run_w2(rows: &[W2Row]) -> Vec<(u64, char, i64)> {
    let mut states = vec![OrderState::Initial; rows.len()];
    let mut apply = |i: usize, cmd: OrderCommand| {
        if let Ok(events) = decide(states[i], cmd) {
            for e in events {
                states[i] = evolve(states[i], e);
            }
        }
    };
    for (i, r) in rows.iter().enumerate() {
        apply(
            i,
            OrderCommand::PlaceOrder {
                order_id: r.id,
                customer: r.customer,
                product: r.product,
                quantity: Quantity::new(r.quantity).unwrap(),
                destination: r.destination,
                delivery_date: r.delivery,
            },
        );
    }
    for (i, r) in rows.iter().enumerate() {
        apply(i, OrderCommand::ChangeDeliveryDate { order_id: r.id, new_date: r.new_date, stock_enough: r.stock_enough });
    }
    for (i, r) in rows.iter().enumerate() {
        apply(i, OrderCommand::Ship { order_id: r.id });
    }
    rows.iter()
        .zip(states.iter())
        .map(|(r, s)| match s {
            OrderState::Initial => (r.id, 'I', 0),
            OrderState::Placed(o) => (r.id, 'P', o.ship_date),
            OrderState::Shipped(o) => (r.id, 'S', o.ship_date),
        })
        .collect()
}

pub fn w2_hash(out: &[(u64, char, i64)]) -> String {
    let text: Vec<String> = out.iter().map(|(id, tag, ship)| format!("{id}:{tag}:{ship}")).collect();
    let digest = Sha256::digest(text.join(",").as_bytes());
    digest.iter().map(|b| format!("{b:02x}")).collect()
}

// ---------- W4：在庫のイベント再生 ----------

use bouquet_domain::inventory::{replay_allocations, InventoryEvent};

pub struct W4Input {
    pub lots: Vec<Lot>,
    pub events: Vec<InventoryEvent>,
}

/// ロット l 件（利用可能 100000・引当済 0・入荷日 0・期限 1000）と、StockAllocated を m 件。各イベントは出荷日 100 で 1 ロットから引き当てる。
pub fn load_w4(l: u32, m: u32) -> W4Input {
    let path = data_dir().join(format!("w4_{l}_{m}.json"));
    let text = std::fs::read_to_string(&path)
        .unwrap_or_else(|e| panic!("{} を読めません（node ops/scripts/benchmark/generate.js で作る）: {e}", path.display()));
    let v: serde_json::Value = serde_json::from_str(&text).unwrap();
    let lots = (1..=l as u64)
        .map(|id| Lot { id, item: 1, available: 100000, reserved: 0, arrived_on: 0, expires_on: 1000 })
        .collect();
    let events = v["events"]
        .as_array()
        .unwrap()
        .iter()
        .enumerate()
        .map(|(i, e)| InventoryEvent::StockAllocated {
            order_id: i as u64 + 1,
            ship_day: 100,
            picks: vec![Pick { lot: e[0].as_u64().unwrap(), quantity: e[1].as_u64().unwrap() }],
        })
        .collect();
    W4Input { lots, events }
}

/// 入力のロットを複製して再生する（`replay_allocations` はロットを書き換える）
pub fn run_w4(input: &W4Input) -> Vec<Lot> {
    let mut lots = input.lots.clone();
    replay_allocations(&mut lots, &input.events);
    lots
}

pub fn w4_hash(lots: &[Lot]) -> String {
    let text: Vec<String> = lots.iter().map(|l| format!("{}:{}:{}", l.id, l.available, l.reserved)).collect();
    let digest = Sha256::digest(text.join(",").as_bytes());
    digest.iter().map(|b| format!("{b:02x}")).collect()
}

// ---------- W5：並行の引当（ロック付きのスループットと、ロック無しの二重引当） ----------

/// 全スレッドの試行の合計と、ロットの在庫。在庫は試行の半分なので、正しく排他すれば、引当は在庫ちょうどになる。
pub const W5_ATTEMPTS: usize = 400_000;
pub const W5_STOCK: usize = 200_000;

/// 1 つの `Mutex` で「残りを見て、減らし、引当を数える」を守る。引当の合計を返す（`W5_STOCK` になるはず）。
// article:begin w5-locked
pub fn run_w5_locked(threads: usize) -> usize {
    let stock = std::sync::Mutex::new((W5_STOCK, 0usize));
    std::thread::scope(|s| {
        for _ in 0..threads {
            s.spawn(|| {
                for _ in 0..W5_ATTEMPTS / threads {
                    let mut g = stock.lock().unwrap();
                    if g.0 >= 1 {
                        g.0 -= 1;
                        g.1 += 1;
                    }
                }
            });
        }
    });
    let granted = stock.lock().unwrap().1;
    granted
}
// article:end w5-locked

/// 排他なし（読む → 判断 → 書くが別々の原子操作）。引当の合計を返す。`W5_STOCK` を超えた分が二重引当。
pub fn run_w5_unlocked(threads: usize) -> usize {
    use std::sync::atomic::{AtomicIsize, AtomicUsize, Ordering};
    let avail = AtomicIsize::new(W5_STOCK as isize);
    let granted = AtomicUsize::new(0);
    std::thread::scope(|s| {
        for _ in 0..threads {
            s.spawn(|| {
                for _ in 0..W5_ATTEMPTS / threads {
                    if avail.load(Ordering::SeqCst) >= 1 {
                        avail.fetch_sub(1, Ordering::SeqCst);
                        granted.fetch_add(1, Ordering::SeqCst);
                    }
                }
            });
        }
    });
    granted.load(Ordering::SeqCst)
}
