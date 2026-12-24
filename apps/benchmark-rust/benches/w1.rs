use bouquet_benchmark::{load_w1, load_w2, load_w4, run_w1, run_w1_on, run_w2, run_w4, run_w5_locked};
use criterion::{black_box, criterion_group, criterion_main, BatchSize, Criterion};
use std::time::Duration;

/// 採点に使う値：入力の複製（clone）を計測区間に含む。JVM 側が結果の新しいリストを作る形に近い。
fn w1(c: &mut Criterion) {
    let mut group = c.benchmark_group("W1_allocate");
    group.warm_up_time(Duration::from_secs(3));
    for n in [10u32, 1000, 10000, 100000] {
        group.sample_size(if n >= 100000 { 20 } else { 50 });
        let input = load_w1(n);
        group.bench_function(format!("n={n}"), |b| b.iter(|| black_box(run_w1(black_box(&input)))));
    }
    group.finish();
}

/// 参考値：入力の複製を計測区間の外に出す（`iter_batched`）。
fn w1_no_clone(c: &mut Criterion) {
    let mut group = c.benchmark_group("W1_allocate_no_clone");
    group.warm_up_time(Duration::from_secs(3));
    for n in [10u32, 1000, 10000, 100000] {
        group.sample_size(if n >= 100000 { 20 } else { 50 });
        let input = load_w1(n);
        group.bench_function(format!("n={n}"), |b| {
            b.iter_batched(
                || input.lots.clone(),
                |lots| black_box(run_w1_on(lots, input.day, input.need)),
                BatchSize::LargeInput,
            )
        });
    }
    group.finish();
}

/// W2：受注の状態遷移。注文の件数 n、コマンドは 3n 個。
fn w2(c: &mut Criterion) {
    let mut group = c.benchmark_group("W2_orders");
    group.warm_up_time(Duration::from_secs(3));
    for n in [1000u32, 30000, 300000] {
        group.sample_size(if n >= 300000 { 20 } else { 50 });
        let rows = load_w2(n);
        group.bench_function(format!("n={n}"), |b| b.iter(|| black_box(run_w2(black_box(&rows)))));
    }
    group.finish();
}

/// W4：在庫のイベント再生。ロット l 件、イベント m 件。入力のロットの複製（l 件）を計測区間に含む。
fn w4(c: &mut Criterion) {
    let mut group = c.benchmark_group("W4_replay");
    group.warm_up_time(Duration::from_secs(3));
    for (l, m) in [(100u32, 10000u32), (1000, 10000)] {
        group.sample_size(20);
        let input = load_w4(l, m);
        group.bench_function(format!("n={l}_{m}"), |b| b.iter(|| black_box(run_w4(black_box(&input)))));
    }
    group.finish();
}

/// W5：並行の引当（ロック付き）。スレッド 1・4・16、合計 400,000 回の試行。
fn w5(c: &mut Criterion) {
    let mut group = c.benchmark_group("W5_locked");
    group.warm_up_time(Duration::from_secs(3));
    group.sample_size(20);
    for threads in [1usize, 4, 16] {
        group.bench_function(format!("t={threads}"), |b| b.iter(|| black_box(run_w5_locked(black_box(threads)))));
    }
    group.finish();
}

criterion_group!(benches, w1, w1_no_clone, w2, w4, w5);
criterion_main!(benches);
