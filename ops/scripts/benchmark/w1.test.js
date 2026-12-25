import { test } from 'node:test';
import assert from 'node:assert/strict';
import { generateW1, referenceAllocate, outputHash, canonicalOutput } from './w1.js';

test('同じシードと規模なら、同じ入力ができる', () => {
  assert.deepEqual(generateW1(10), generateW1(10));
});

test('ロットは期限の早い順に並び、不変条件（INV-01）を満たす', () => {
  const { lots } = generateW1(1000);
  assert.equal(lots.length, 1000);
  for (let i = 0; i < lots.length; i++) {
    const [, , available, reserved, arrivedOn, expiresOn] = lots[i];
    assert.ok(available >= 0 && reserved >= 0 && arrivedOn <= expiresOn);
    if (i > 0) assert.ok(lots[i - 1][5] <= expiresOn);
  }
});

test('要求数量は、使える利用可能数量以下（事前条件）で、0 より大きい', () => {
  const { lots, day, need } = generateW1(1000);
  const usable = lots
    .filter(([, , , , a, e]) => a <= day && day <= e)
    .reduce((s, l) => s + l[2], 0);
  assert.ok(need > 0 && need <= usable);
});

test('参照実装：引当後も総量は変わらず、引当数量の合計は need に等しい', () => {
  const input = generateW1(1000);
  const { lots, picks } = referenceAllocate(input);
  const total = (ls) => ls.reduce((s, l) => s + l[2] + l[3], 0);
  assert.equal(total(lots), total(input.lots));
  assert.equal(picks.reduce((s, [, q]) => s + q, 0), input.need);
});

test('出力の正規形とハッシュは決まった形式（三言語が同じ文字列を作る）', () => {
  const out = { lots: [[1, 7, 3, 4, 0, 9], [2, 7, 0, 5, 0, 9]], picks: [[1, 2]] };
  assert.equal(canonicalOutput(out), '1:3:4,2:0:5|1:2');
  assert.match(outputHash(out), /^[0-9a-f]{64}$/);
});
