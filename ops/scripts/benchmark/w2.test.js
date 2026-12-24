import { test } from 'node:test';
import assert from 'node:assert/strict';
import { generateW2, referenceW2, canonicalW2, hashW2 } from './w2.js';

test('W2: 同じ規模なら同じ入力ができ、注文は N 件', () => {
  assert.deepEqual(generateW2(100), generateW2(100));
  assert.equal(generateW2(100).orders.length, 100);
});

test('W2: 日付・数量は仕様の範囲（数量は正、届け日の変更先は届け日より後）', () => {
  for (const [, , , q, , delivery, newDate] of generateW2(500).orders) {
    assert.ok(q > 0 && delivery > 100 && newDate > delivery);
  }
});

test('W2: 参考実装：在庫不足の変更は失敗し、成功すれば届け日と出荷日が更新される。最後はすべて出荷済み', () => {
  const input = { n: 3, orders: [[1, 1, 1, 5, 1, 200, 210, 1], [2, 1, 1, 5, 1, 200, 210, 0], [3, 1, 1, 5, 1, 300, 310, 1]] };
  const out = referenceW2(input);
  assert.deepEqual(out, [[1, 'S', 209], [2, 'S', 199], [3, 'S', 309]]);
});

test('W2: 正規形とハッシュ', () => {
  assert.equal(canonicalW2([[1, 'S', 209], [2, 'S', 199]]), '1:S:209,2:S:199');
  assert.match(hashW2([[1, 'S', 209]]), /^[0-9a-f]{64}$/);
});
