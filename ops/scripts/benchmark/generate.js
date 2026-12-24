// W1 の入力を apps/benchmark-data/ に書き出す。使い方: node ops/scripts/benchmark/generate.js
import { mkdirSync, writeFileSync } from 'node:fs';
import { createHash } from 'node:crypto';
import path from 'node:path';
import { generateW1, referenceAllocate, outputHash } from './w1.js';

export const SIZES = [10, 1000, 10000, 100000];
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
writeFileSync(path.join(DIR, 'expected.json'), JSON.stringify(expected, null, 2) + '\n');
console.log(JSON.stringify(expected, null, 2));
