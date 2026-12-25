import { test } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { ratioScore, sizeScore, concurrencyScore, maturityScore, parseCriterion, parseCold, parseJmh, renderAll, readInputs } from './scores.js';
import { countSource, stripRustTestBlocks } from './loc.js';

test('実行性能の式：2 倍遅いごとに 1 点減、下限 1', () => {
  assert.equal(ratioScore(10, 10), 5);
  assert.equal(ratioScore(20, 10), 4);
  assert.equal(ratioScore(40, 10), 3);
  assert.equal(ratioScore(1e9, 10), 1);
});

test('記述量の式：比率 1 で 5 点、1.25 で 4 点、2 以上で 1 点', () => {
  assert.equal(sizeScore(1), 5);
  assert.equal(sizeScore(1.25), 4);
  assert.equal(sizeScore(2), 1);
  assert.equal(sizeScore(3), 1);
});

test('並行安全性は加点式、成熟は減点式（下限 1）', () => {
  assert.equal(concurrencyScore({ dataRacePrevented: true, implementationSearch: true, designModelChecked: true }), 5);
  assert.equal(concurrencyScore({ dataRacePrevented: false, implementationSearch: false, designModelChecked: true }), 1);
  assert.equal(maturityScore({ pre1CoreTools: ['a'], workarounds: ['x', 'y'] }), 3);
  assert.equal(maturityScore({ pre1CoreTools: ['a', 'b', 'c'], workarounds: ['x', 'y', 'z', 'w', 'v'] }), 1);
});

test('Criterion の出力：名前と time が同じ行・別の行の両方を読む', () => {
  const t = parseCriterion('W1_allocate/n=10        time:   [56.399 ns 57.558 ns 59.132 ns]\nW1_allocate_no_clone/n=10\n                        time:   [42.057 ns 42.139 ns 42.233 ns]\nW2_orders/n=1000        time:   [88.287 µs 95.585 µs 104.46 µs]\nW5_locked/t=1           time:   [7.3287 ms 7.5755 ms 7.8619 ms]');
  assert.ok(Math.abs(t['W1_allocate/n=10'] - 0.057558) < 1e-9);
  assert.ok(Math.abs(t['W1_allocate_no_clone/n=10'] - 0.042139) < 1e-9);
  assert.equal(t['W2_orders/n=1000'], 95.585);
  assert.equal(t['W5_locked/t=1'], 7575.5);
});

test('JMH の JSON：メソッド名とパラメータ値', () => {
  const j = JSON.stringify([{ benchmark: 'bouquet.benchmark.W2Benchmark.orders', params: { n: '1000' }, primaryMetric: { score: 356.1 } }]);
  assert.deepEqual(parseJmh(j), { 'orders/1000': 356.1 });
});

test('コールド実行の記録：3 回の中央値', () => {
  const c = parseCold(['rust   n=300000: 0.275s 119052KB / 0.230s 119020KB / 0.220s 118944KB ; n=1000: 0.004s 13448KB', 'kotlin n=300000: 1.397s 503940KB / 1.393s 533876KB / 1.350s 608616KB ; n=1000: 0.304s 62696KB', 'scala  n=300000: 1.607s 516484KB / 1.657s 564744KB / 1.720s 550684KB ; n=1000: 0.439s 72428KB  (java)'].join('\n'));
  assert.equal(c.kotlin.rssKB, 533876);
  assert.equal(c.rust.startSeconds, 0.004);
});

test('行数：コメントと空行を除き、Rust のテスト・Kani のブロックを除く', () => {
  const rs = '// c\nfn a() {}\n\n#[cfg(test)]\nmod tests {\n    fn t() {}\n}\nfn b() {}\n';
  assert.equal(stripRustTestBlocks(rs).includes('fn t'), false);
  assert.equal(countSource(rs, 'rust').code, 2);
  assert.deepEqual(countSource('fun f() {\n  require(x)\n}\n/** doc */\n', 'kotlin'), { code: 3, annotation: 1 });
});

test('保存した出力が、いまの入力から作り直したものと一致する', () => {
  const dir = path.join('docs', 'article', 'bouquet-formal-methods-compare', 'results');
  const { files } = renderAll(readInputs());
  for (const [name, text] of Object.entries(files)) {
    assert.equal(fs.readFileSync(path.join(dir, name), 'utf8'), text, `${name} が古いです。node ops/scripts/benchmark/scores.js で作り直してください`);
  }
});
