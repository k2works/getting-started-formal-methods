import { createHash } from 'node:crypto';

/** 三言語のベンチが読む W1（FEFO 引当）の入力。固定シードで決まる。 */
export const SEED_BASE = 20261224;
export const DAY = 100;

/** mulberry32：シードから決まる乱数（言語に依存しない、32 ビット整数だけの式） */
export function prng(seed) {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

/**
 * ロット n 件と、出荷日・要求数量を作る。lots は [id, item, available, reserved, arrivedOn, expiresOn]。
 * 期限の早い順（同じ期限は id 順）に並べる。Scala・Kotlin・Rust の allocate が先頭から順に引き当てる前提。
 */
export function generateW1(n) {
  const rnd = prng(SEED_BASE + n);
  const int = (lo, hi) => lo + Math.floor(rnd() * (hi - lo + 1));
  const lots = [];
  for (let id = 1; id <= n; id++) {
    const arrivedOn = int(0, 120);
    const expiresOn = arrivedOn + int(10, 300);
    lots.push([id, int(1, 5), int(0, 500), int(0, 100), arrivedOn, expiresOn]);
  }
  lots.sort((x, y) => x[5] - y[5] || x[0] - y[0]);
  const usable = lots
    .filter(([, , , , a, e]) => a <= DAY && DAY <= e)
    .reduce((s, l) => s + l[2], 0);
  return { n, day: DAY, need: Math.max(1, Math.floor(usable / 2)), lots };
}

/** 仕様どおりの参照実装（先頭から順に、使えて残りのあるロットから引き当てる） */
export function referenceAllocate({ lots, day, need }) {
  let left = need;
  const picks = [];
  const out = lots.map((l) => {
    const [id, item, available, reserved, arrivedOn, expiresOn] = l;
    if (arrivedOn <= day && day <= expiresOn && available > 0 && left > 0) {
      const take = Math.min(available, left);
      picks.push([id, take]);
      left -= take;
      return [id, item, available - take, reserved + take, arrivedOn, expiresOn];
    }
    return l;
  });
  return { lots: out, picks };
}

/** 出力の正規形：`id:available:reserved` をカンマでつなぎ、`|` のあとに `lot:quantity` をつなぐ */
export function canonicalOutput({ lots, picks }) {
  const a = lots.map(([id, , available, reserved]) => `${id}:${available}:${reserved}`).join(',');
  const b = picks.map(([lot, q]) => `${lot}:${q}`).join(',');
  return `${a}|${b}`;
}

export function outputHash(out) {
  return createHash('sha256').update(canonicalOutput(out)).digest('hex');
}
