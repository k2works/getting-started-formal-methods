use bouquet_benchmark::{load_w1, run_w1};
use criterion::{black_box, criterion_group, criterion_main, Criterion};

fn w1(c: &mut Criterion) {
    let mut group = c.benchmark_group("W1_allocate");
    for n in [10u32, 1000, 10000, 100000] {
        let input = load_w1(n);
        group.bench_function(format!("n={n}"), |b| b.iter(|| black_box(run_w1(black_box(&input)))));
    }
    group.finish();
}

criterion_group!(benches, w1);
criterion_main!(benches);
