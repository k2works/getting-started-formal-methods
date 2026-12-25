import { createHash } from 'node:crypto';
import { prng } from './w1.js';

/** W2（受注の状態遷移）の入力。注文 n 件。各注文に PlaceOrder → ChangeDeliveryDate → Ship の 3 コマンドを順に与える。 */
export const SEED_W2 = 20261225;

/** orders の行: [orderId, customer, product, quantity, destination, deliveryDate, newDate, stockEnough(0/1)] */
export function generateW2(n) {
  const rnd = prng(SEED_W2 + n);
  const int = (lo, hi) => lo + Math.floor(rnd() * (hi - lo + 1));
  const orders = [];
  for (let id = 1; id <= n; id++) {
    const delivery = int(101, 400);
    orders.push([id, int(1, 500), int(1, 50), int(1, 20), int(1, 100), delivery, delivery + int(1, 14), id % 7 === 0 ? 0 : 1]);
  }
  return { n, orders };
}

/**
 * 仕様どおりの参考実装。コマンドは、全注文の Place、全注文の Change、全注文の Ship の順。
 * 在庫不足の変更は失敗し（状態は変わらない）、成功すれば届け日と出荷日（前日）が変わる。出力は [id, 'S', 最終の出荷日]。
 */
export function referenceW2({ orders }) {
  const state = orders.map(([id, , , , , delivery]) => ({ id, shipDate: delivery - 1 }));
  orders.forEach(([, , , , , , newDate, stockEnough], i) => {
    if (stockEnough) state[i].shipDate = newDate - 1;
  });
  return state.map((s) => [s.id, 'S', s.shipDate]);
}

export function canonicalW2(rows) {
  return rows.map(([id, tag, shipDate]) => `${id}:${tag}:${shipDate}`).join(',');
}

export function hashW2(rows) {
  return createHash('sha256').update(canonicalW2(rows)).digest('hex');
}
