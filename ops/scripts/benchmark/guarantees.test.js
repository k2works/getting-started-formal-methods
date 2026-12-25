import { test } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { compute, renderTable, levelStandard, levelKotlin, readRows, IDS } from './guarantees.js';

test('点の付け方：証明 3、保証 2、確認 1（Scala・Rust）', () => {
  assert.equal(levelStandard('証明済（引当・解放・消費）'), 3);
  assert.equal(levelStandard('排他ありで保証'), 2);
  assert.equal(levelStandard('性質テストで確認'), 1);
  assert.throws(() => levelStandard('未定'));
});

test('点の付け方：Kotlin は、有界で証明済・探索で未検出が 2、引用だけなら数えない', () => {
  assert.equal(levelKotlin('型、有界で証明済、確認'), 2);
  assert.equal(levelKotlin('探索で未検出（Lincheck）、モデルで保証（引用）'), 2);
  assert.equal(levelKotlin('確認（Kotest の例示 1 件）、モデルで保証（引用）'), 1);
  assert.equal(levelKotlin('**言えない**（引用のみ）'.replaceAll('**', '')), 0);
});

test('表の読み取り：要求 ID と状態の列', () => {
  const md = '| INV-01 ロットの数量 | 実装 | ツール | 証明済 | 根拠 | 限界 |\n| L-01 受注済 | a | b | 前提のもとで保証 | c | d |';
  const rows = readRows(md, 3);
  assert.equal(rows.get('INV-01').status, '証明済');
  assert.equal(rows.get('L-01').title, '受注済');
});

test('実際の第 10 章の表から、17 件が読め、記録済みの出力と一致する', () => {
  const r = compute();
  assert.equal(r.rows.length, 17);
  assert.deepEqual(r.rows.map((x) => x.id), IDS);
  const dir = path.join('docs', 'article', 'bouquet-formal-methods-compare', 'results');
  assert.equal(fs.readFileSync(path.join(dir, 'guarantees_table.md'), 'utf8'), renderTable(r), '`node ops/scripts/benchmark/guarantees.js` で作り直してください');
  assert.deepEqual(JSON.parse(fs.readFileSync(path.join(dir, 'guarantees.json'), 'utf8')), r);
});
