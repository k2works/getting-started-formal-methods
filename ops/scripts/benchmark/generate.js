// W1 の入力を apps/benchmark-data/ に書き出す。使い方: node ops/scripts/benchmark/generate.js
import { mkdirSync, writeFileSync } from 'node:fs';
import { createHash } from 'node:crypto';
import path from 'node:path';
import { generateW1, referenceAllocate, outputHash } from './w1.js';
import { generateW2, referenceW2, hashW2 } from './w2.js';
import { generateW4, referenceW4, hashW4, W4_CASES } from './w4.js';

export const SIZES = [10, 1000, 10000, 100000];
/** W2 の注文の件数（コマンドは 3 倍） */
export const W2_SIZES = [1000, 30000, 300000];
const DIR = path.join(import.meta.dirname, '..', '..', '..', 'apps', 'benchmark-data');

mkdirSync(DIR, { recursive: true });
const expected = {};
for (const n of SIZES) {
  const input = generateW1(n);
  const text = JSON.stringify(input);
  writeFileSync(path.join(DIR, `w1_${n}.json`), text);
  expected[n] = {
    inputSha256: createHash('sha256').update(text).digest('hex'),
    outputSha256: outputHash(referenceAllocate(input)),
  };
}
const expectedW2 = {};
for (const n of W2_SIZES) {
  const input = generateW2(n);
  const text = JSON.stringify(input);
  writeFileSync(path.join(DIR, `w2_${n}.json`), text);
  expectedW2[n] = { inputSha256: createHash('sha256').update(text).digest('hex'), outputSha256: hashW2(referenceW2(input)) };
}
writeFileSync(path.join(DIR, 'expected_w2.json'), JSON.stringify(expectedW2, null, 2) + '\n');
const expectedW4 = {};
for (const [l, m] of W4_CASES) {
  const input = generateW4(l, m);
  const text = JSON.stringify(input);
  writeFileSync(path.join(DIR, `w4_${l}_${m}.json`), text);
  expectedW4[`${l}_${m}`] = { inputSha256: createHash('sha256').update(text).digest('hex'), outputSha256: hashW4(referenceW4(input)) };
}
writeFileSync(path.join(DIR, 'expected_w4.json'), JSON.stringify(expectedW4, null, 2) + '\n');
writeFileSync(path.join(DIR, 'expected.json'), JSON.stringify(expected, null, 2) + '\n');
console.log(JSON.stringify(expected, null, 2));
