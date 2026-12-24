import { test } from 'node:test';
import assert from 'node:assert/strict';
import { resolveSeries, SERIES, parseGradleLog, verifyGradleLog, checkGradleRecord, parseCargoLog, verifyCargoLog, checkCargoRecord } from './series.js';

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

// ---------- Rust 版（cargo + Kani + Verus） ----------

const CARGO_LOG = [
  'running 3 tests',
  'test order::shipping::tests::december_25_ships_december_24 ... ok',
  'test result: ok. 3 passed; 0 failed; 0 ignored; 0 measured; 0 filtered out; finished in 0.01s',
  'running 0 tests',
  'test result: ok. 0 passed; 0 failed; 0 ignored; 0 measured; 0 filtered out; finished in 0.00s',
  'Complete - 1 successfully verified harnesses, 0 failures, 1 total.',
  'verification results:: 2 verified, 0 errors',
  'verification results:: 62 verified, 0 errors',
  'verification results:: 5 verified, 0 errors',
].join('\n');

test('SERIES: Rust 版は .rs を見て、--cargo-log= でログを受け取る', () => {
  const rust = resolveSeries(['--series=rust'], {});
  assert.equal(rust.name, 'rust');
  assert.equal(rust.logOption, '--cargo-log=');
  assert.ok(rust.sourceDirs.some((d) => d.exts.includes('.rs')));
  assert.match(rust.reportFile, /bouquet-formal-methods-rust.chapter-10\.md$/);
});

test('parseCargoLog: cargo test の件数（全ターゲットの合計）、Kani のハーネス、Verus の検証を読む', () => {
  assert.deepEqual(parseCargoLog(CARGO_LOG), {
    tests: { succeeded: 3, failed: 0 },
    kani: { verified: 1, failed: 0, total: 1 },
    verus: { verified: 2, errors: 0 },
    verusCrate: { verified: 62, errors: 0 },
    verusApplication: { verified: 5, errors: 0 },
  });
});

test('parseCargoLog: Verus の要約は 3 つ要る（第 1 章の例、domain クレート、application）', () => {
  const two = CARGO_LOG.replace(/\nverification results:: 5 verified.*/, '');
  assert.throws(() => parseCargoLog(two), /Verus.*3/);
});

test('parseCargoLog: 3 つのどれかの要約がなければ、名前を添えてエラーにする', () => {
  assert.throws(() => parseCargoLog(CARGO_LOG.replace(/.*test result.*\n?/g, '')), /cargo test/);
  assert.throws(() => parseCargoLog(CARGO_LOG.replace(/Complete.*\n/, '')), /Kani/);
  assert.throws(() => parseCargoLog(CARGO_LOG.replace(/verification results.*\n?/g, '')), /Verus/);
});

test('verifyCargoLog: 記録と同じなら問題なし、違えば件数を添えて報告する', () => {
  const record = parseCargoLog(CARGO_LOG);
  assert.deepEqual(verifyCargoLog(record, CARGO_LOG), []);
  const problems = verifyCargoLog(record, CARGO_LOG.replace(':: 2 verified', ':: 3 verified'));
  assert.equal(problems.length, 1);
  assert.match(problems[0], /Verus.*2.*3/s);
});

test('checkCargoRecord: 失敗したテスト・Kani の失敗・Verus のエラーがあれば報告する', () => {
  const ok = parseCargoLog(CARGO_LOG);
  assert.deepEqual(checkCargoRecord(ok), []);
  const bad = {
    tests: { succeeded: 1, failed: 2 },
    kani: { verified: 0, failed: 1, total: 1 },
    verus: { verified: 0, errors: 1 },
    verusCrate: { verified: 0, errors: 1 },
    verusApplication: { verified: 0, errors: 1 },
  };
  assert.equal(checkCargoRecord(bad).length, 5);
});

test('parseGradleLog: concurrency モジュールの件数があれば、読む。なければ含めない', () => {
  const log = `${GRADLE_LOG}\n[concurrency] Tests: succeeded 6, failed 0\n`;
  assert.deepEqual(parseGradleLog(log).concurrency, { succeeded: 6, failed: 0 });
  assert.equal('concurrency' in parseGradleLog(GRADLE_LOG), false);
});

test('checkGradleRecord: 失敗した並行のテストを指摘する', () => {
  const record = { tests: { succeeded: 1, failed: 0 }, proofs: { total: 1, verified: 1, refuted: 0, unknown: 0 }, concurrency: { succeeded: 5, failed: 1 } };
  assert.equal(checkGradleRecord(record).length, 1);
});
