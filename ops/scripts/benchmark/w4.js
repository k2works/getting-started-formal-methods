import { createHash } from 'node:crypto';
import { prng } from './w1.js';

export const SEED_W4 = 20261226;
/** ロットの初期の利用可能数量（1 件の引当は 1〜5 なので、m 件でも尽きない） */
export const W4_AVAILABLE = 100000;
/** W4 の規模：[ロットの件数, イベントの件数] */
export const W4_CASES = [[100, 10000], [1000, 10000]];

/** W4（在庫のイベント再生）の入力。ロット 1..l は、利用可能 100000・引当済 0・入荷日 0・期限 1000。events は [lotId, quantity]（出荷日 100 で 1 ロットから引当）。 */
export function generateW4(l, m) {
  const rnd = prng(SEED_W4 + l * 100003 + m);
  const int = (lo, hi) => lo + Math.floor(rnd() * (hi - lo + 1));
  const events = [];
  for (let i = 0; i < m; i++) events.push([int(1, l), int(1, 5)]);
  return { l, m, events };
}

/** 仕様どおりの参考実装：各イベントで、そのロットの利用可能を減らし、引当済を増やす。戻り値は [id, available, reserved] */
export function referenceW4({ l, events }) {
  const lots = Array.from({ length: l }, (_, i) => [i + 1, W4_AVAILABLE, 0]);
  for (const [lot, q] of events) {
    lots[lot - 1][1] -= q;
    lots[lot - 1][2] += q;
  }
  return lots;
}

export function hashW4(lots) {
  return createHash('sha256').update(lots.map(([id, a, r]) => `${id}:${a}:${r}`).join(',')).digest('hex');
}
