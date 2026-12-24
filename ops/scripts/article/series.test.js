import { test } from 'node:test';
import assert from 'node:assert/strict';
import { resolveSeries, SERIES, parseGradleLog, verifyGradleLog, checkGradleRecord } from './series.js';

test('resolveSeries: 指定がなければ Scala 版（bouquet）', () => {
  assert.equal(resolveSeries([], {}).name, 'bouquet');
});

test('resolveSeries: --series=kotlin で Kotlin 版を選ぶ。環境変数 ARTICLE_SERIES でも選べる（引数が優先）', () => {
  assert.equal(resolveSeries(['--series=kotlin'], {}).name, 'kotlin');
  assert.equal(resolveSeries([], { ARTICLE_SERIES: 'kotlin' }).name, 'kotlin');
  assert.equal(resolveSeries(['--series=bouquet'], { ARTICLE_SERIES: 'kotlin' }).name, 'bouquet');
});

test('resolveSeries: 知らない名前は、選べる名前を添えてエラーにする', () => {
  assert.throws(() => resolveSeries(['--series=cobol'], {}), /cobol.*bouquet.*kotlin/s);
});

test('SERIES: どの連載も、記事・記録・実装の置き場所と、ログの読み方を持つ', () => {
  for (const s of Object.values(SERIES)) {
    assert.ok(s.articleDir && s.recordFile, `${s.name}: articleDir・recordFile`);
    assert.ok(s.sourceDirs.length > 0, `${s.name}: sourceDirs`);
    assert.equal(typeof s.parseLog, 'function');
    assert.equal(typeof s.verifyLog, 'function');
    assert.equal(typeof s.checkRecord, 'function');
    assert.ok(s.logOption.startsWith('--'));
  }
});

test('SERIES: Kotlin 版の実装は .kt、bmc4j・Kotest の置き場を見る。Scala 版は .scala', () => {
  assert.ok(SERIES.kotlin.sourceDirs.every((d) => d.exts.some((e) => e === '.kt' || e === '.tla' || e === '.cfg' || e === '.pml')));
  assert.ok(SERIES.bouquet.sourceDirs.some((d) => d.exts.includes('.scala')));
});

const GRADLE_LOG = [
  '> Task :domain-test:test',
  '[domain-test] Tests: succeeded 12, failed 0',
  '> Task :domain-proofs:test',
  'bmc4j: verifying proofs with JBMC (unwind=auto (cap 16), parallelism=4)',
  'bmc4j: 7 proofs -> 7 verified, 0 refuted, 0 unknown (46.5s)',
  '[domain-proofs] Tests: succeeded 7, failed 0',
].join('\n');

test('parseGradleLog: モジュールごとのテストの件数と、bmc4j の要約を読む', () => {
  assert.deepEqual(parseGradleLog(GRADLE_LOG), {
    tests: { succeeded: 12, failed: 0 },
    proofs: { total: 7, verified: 7, refuted: 0, unknown: 0 },
  });
});

test('parseGradleLog: テストの要約がなければエラーにする', () => {
  assert.throws(() => parseGradleLog('bmc4j: 1 proofs -> 1 verified, 0 refuted, 0 unknown (1s)'), /テスト/);
});

test('parseGradleLog: bmc4j の要約がなければエラーにする', () => {
  assert.throws(() => parseGradleLog('[domain-test] Tests: succeeded 1, failed 0'), /bmc4j/);
});

test('verifyGradleLog: 記録と同じなら問題なし、違えば件数を添えて報告する', () => {
  const record = parseGradleLog(GRADLE_LOG);
  assert.deepEqual(verifyGradleLog(record, GRADLE_LOG), []);
  const changed = GRADLE_LOG.replace('succeeded 12', 'succeeded 13');
  const problems = verifyGradleLog(record, changed);
  assert.equal(problems.length, 1);
  assert.match(problems[0], /テスト.*12.*13/s);
});

test('checkGradleRecord: 失敗したテスト・反駁された証明・不明があれば報告する', () => {
  const ok = { tests: { succeeded: 1, failed: 0 }, proofs: { total: 1, verified: 1, refuted: 0, unknown: 0 } };
  assert.deepEqual(checkGradleRecord(ok), []);
  const bad = { tests: { succeeded: 1, failed: 2 }, proofs: { total: 3, verified: 0, refuted: 2, unknown: 1 } };
  assert.equal(checkGradleRecord(bad).length, 3);
});
