import { test } from 'node:test';
import assert from 'node:assert/strict';
import { generateW4, referenceW4, hashW4, W4_CASES } from './w4.js';

test('W4: 同じ規模なら同じ入力。イベントは m 件、ロットは l 件に収まる', () => {
  const a = generateW4(100, 500);
  assert.deepEqual(a, generateW4(100, 500));
  assert.equal(a.events.length, 500);
  assert.ok(a.events.every(([lot, q]) => lot >= 1 && lot <= 100 && q >= 1 && q <= 5));
});

test('W4: 参考実装：引当済が増え、総量は変わらない（INV-07）', () => {
  const input = generateW4(10, 200);
  const lots = referenceW4(input);
  assert.equal(lots.length, 10);
  assert.equal(lots.reduce((s, [, a, r]) => s + a + r, 0), 10 * 100000);
  assert.equal(lots.reduce((s, [, , r]) => s + r, 0), input.events.reduce((s, [, q]) => s + q, 0));
});

test('W4: どのロットも、引き当てて足りなくならない（事前条件）', () => {
  for (const [l, m] of W4_CASES) {
    const lots = referenceW4(generateW4(l, m));
    assert.ok(lots.every(([, available]) => available >= 0));
  }
});

test('W4: ハッシュは決まった形式', () => assert.match(hashW4([[1, 99999, 1]]), /^[0-9a-f]{64}$/));
