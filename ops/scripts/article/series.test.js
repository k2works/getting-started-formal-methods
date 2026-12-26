import { test } from 'node:test';
import assert from 'node:assert/strict';
import { resolveSeries, SERIES, parseGradleLog, verifyGradleLog, checkGradleRecord, parseCargoLog, verifyCargoLog, checkCargoRecord, parseSoutherReport, verifySoutherReport, checkSoutherRecord, parseCompareLog, verifyCompareLog, checkCompareRecord, W1_SIZES, W2_SIZES, W4_SIZES, W5_SIZES, buildGuideRecord, verifyGuideRecord, checkGuideRecord, GUIDE_RECORDS } from './series.js';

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
    assert.ok(s.sourceDirs.length + (s.sourceFiles ?? []).length > 0, `${s.name}: sourceDirs`);
    assert.equal(typeof s.parseLog, 'function');
    assert.equal(typeof s.verifyLog, 'function');
    assert.equal(typeof s.checkRecord, 'function');
    assert.ok(s.logOption === null || s.logOption.startsWith('--'));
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

// ---------- Souther 版（souther examples --format json） ----------

const SOUTHER_REPORT = JSON.stringify({
  schemaVersion: 28,
  compilerVersion: '0.5.1',
  status: 'complete',
  adequacy: 'satisfied',
  keptOpenBy: [],
  modules: [
    {
      module: 'bouquet.ship',
      behaviors: [{ name: 'shipDateOf', implementation: 'implemented', rows: 3, pending: 0, rowsThatDoNotHold: [] }],
    },
    {
      module: 'bouquet.order',
      behaviors: [
        { name: 'ship', implementation: 'implemented', rows: 2, pending: 0, rowsThatDoNotHold: [] },
        { name: 'afterReserve', implementation: 'implemented', rows: 1, pending: 0, rowsThatDoNotHold: [] },
      ],
    },
  ],
});

test('SERIES: Souther 版は .sou・.java・.sh を見て、--souther-report= でレポートを受け取る', () => {
  const s = resolveSeries(['--series=souther'], {});
  assert.equal(s.name, 'souther');
  assert.deepEqual(s.sourceDirs.map((d) => d.exts), [['.sou', '.java', '.sh']]);
  assert.equal(s.requiredIds.reportChapter, 'chapter-07.md');
  assert.equal(s.logOption, '--souther-report=');
});

test('parseSoutherReport: 版・adequacy・behavior と例の件数を読む', () => {
  assert.deepEqual(parseSoutherReport(SOUTHER_REPORT), {
    souther: { version: '0.5.1', schemaVersion: 28 },
    adequacy: 'satisfied',
    behaviors: { total: 3, implemented: 3 },
    rows: { total: 6, pending: 0, failing: 0 },
  });
});

test('parseSoutherReport: 先頭の余計な行（JAVA_TOOL_OPTIONS の通知など）は読み飛ばす', () => {
  const noisy = `Picked up JAVA_TOOL_OPTIONS: -Xss1m\n${SOUTHER_REPORT}`;
  assert.equal(parseSoutherReport(noisy).behaviors.total, 3);
});

test('parseSoutherReport: JSON でなければ、エラーにする', () => {
  assert.throws(() => parseSoutherReport('bouquet.ship  measurement: complete'), /souther examples --format json/);
});

test('verifySoutherReport: 記録と同じなら問題なし、違えば項目を添えて報告する', () => {
  const record = parseSoutherReport(SOUTHER_REPORT);
  assert.deepEqual(verifySoutherReport(record, SOUTHER_REPORT), []);
  const changed = SOUTHER_REPORT.replace('"rows":3', '"rows":4');
  const problems = verifySoutherReport(record, changed);
  assert.equal(problems.length, 1);
  assert.match(problems[0], /rows/);
});

test('verifySoutherReport: Souther の版が変わっていたら、版を添えて報告する', () => {
  const record = parseSoutherReport(SOUTHER_REPORT);
  const newer = SOUTHER_REPORT.replace('"compilerVersion":"0.5.1"', '"compilerVersion":"0.6.0"');
  assert.ok(verifySoutherReport(record, newer).some((p) => /0\.6\.0/.test(p)));
});

test('checkSoutherRecord: adequacy が満たされず、例が保留・失敗していれば報告する', () => {
  const ok = parseSoutherReport(SOUTHER_REPORT);
  assert.deepEqual(checkSoutherRecord(ok), []);
  const bad = { ...ok, adequacy: 'not_satisfied', rows: { total: 6, pending: 2, failing: 1 } };
  const problems = checkSoutherRecord(bad);
  assert.equal(problems.length, 3);
  assert.ok(problems.some((p) => /adequacy/.test(p)));
  assert.ok(problems.some((p) => /保留/.test(p)));
  assert.ok(problems.some((p) => /成り立たない/.test(p)));
});

// ---------- 三言語比較編（W1 の出力ハッシュ一致） ----------

const COMPARE_LOG = [
  ...W1_SIZES.scala.map((n) => `[W1 hash match] scala n=${n}`),
  ...W1_SIZES.kotlin.map((n) => `[W1 hash match] kotlin n=${n}`),
  ...W1_SIZES.rust.map((n) => `[W1 hash match] rust n=${n}`),
  ...W1_SIZES['scala-noensuring'].map((n) => `[W1 hash match] scala-noensuring n=${n}`),
  ...['scala', 'kotlin', 'rust'].flatMap((l) => W2_SIZES[l].map((n) => `[W2 hash match] ${l} n=${n}`)),
  ...['scala', 'kotlin', 'rust'].flatMap((l) => W5_SIZES[l].map((n) => `[W5 hash match] ${l} n=${n}`)),
  ...['scala', 'kotlin', 'rust'].flatMap((l) => W4_SIZES[l].map((n) => `[W4 hash match] ${l} n=${n}`)),
].join('\n');

test('compare: ログから、言語ごとに出力ハッシュが一致した規模を読む', () => {
  const r = parseCompareLog(COMPARE_LOG);
  assert.deepEqual(r.w1.scala, [10, 1000, 10000]);
  assert.deepEqual(r.w1.kotlin, [10, 1000, 10000, 100000]);
  assert.deepEqual(r.w1.rust, [10, 1000, 10000, 100000]);
  assert.deepEqual(r.w1['scala-noensuring'], [10, 1000, 10000, 100000]);
  assert.deepEqual(r.w2.rust, [1000, 30000, 300000]);
  assert.deepEqual(r.w4.scala, ['100_10000']);
  assert.deepEqual(r.w4.kotlin, ['100_10000', '1000_10000']);
});

test('compare: 三言語の行がそろっていなければ、読む時点で失敗する', () => {
  assert.throws(() => parseCompareLog('[W1 hash match] rust n=10'), /scala/);
});

test('compare: 規模が足りないと、記録の検査で指摘する（一致の確認が抜けた）', () => {
  const r = parseCompareLog(COMPARE_LOG);
  assert.deepEqual(checkCompareRecord(r), []);
  const lacking = { ...r, w1: { ...r.w1, rust: [10, 1000] } };
  assert.match(checkCompareRecord(lacking).join('\n'), /rust.*10000.*100000/s);
});

test('compare: ログが記録とずれていれば指摘する', () => {
  const r = parseCompareLog(COMPARE_LOG);
  assert.deepEqual(verifyCompareLog(r, COMPARE_LOG), []);
  const other = COMPARE_LOG.replace('[W1 hash match] rust n=100000', '');
  assert.match(verifyCompareLog(r, other).join('\n'), /rust/);
});

test('SERIES: compare は三言語のベンチと生成器を実装の範囲に持つ', () => {
  const s = SERIES.compare;
  const dirs = s.sourceDirs.map((d) => d.dir).join(' ');
  for (const name of ['benchmark-scala', 'benchmark-kotlin', 'benchmark-rust', 'benchmark']) assert.ok(dirs.includes(name), name);
});

// ---------- ガイド（言語別の導入ガイド） ----------

const fakeRead = (name) => JSON.stringify({ recordedAt: 'x', sourceHash: 'y', marker: name, tests: { succeeded: 1, failed: 0 } });

test('guide: 4 連載の記録から、時刻とハッシュを除いた件数を集める', () => {
  const r = buildGuideRecord(fakeRead);
  assert.deepEqual(Object.keys(r.records).sort(), ['bouquet', 'kotlin', 'rust', 'souther']);
  assert.deepEqual(r.records.rust, { marker: GUIDE_RECORDS.rust, tests: { succeeded: 1, failed: 0 } });
  assert.equal(r.records.rust.sourceHash, undefined);
});

test('guide: 元の記録が変わっていれば、ずれを指摘する', () => {
  const record = buildGuideRecord(fakeRead);
  assert.deepEqual(verifyGuideRecord(record, fakeRead), []);
  const changed = (name) => fakeRead(name).replace('"succeeded":1', '"succeeded":2');
  assert.match(verifyGuideRecord(record, changed).join('\n'), /bouquet/);
});

test('guide: 元の連載の記録が読めなければ失敗する', () => {
  assert.throws(() => buildGuideRecord(() => { throw new Error('ENOENT'); }), /ENOENT/);
});

test('guide: 検査は、元の連載ごとの検査（件数ゼロ失敗）に任せ、ここでは何も足さない', () => {
  assert.deepEqual(checkGuideRecord(buildGuideRecord(fakeRead)), []);
});

test('SERIES: guide は buildRecord を持ち、記録元 4 件を実装の範囲（ファイル）に持つ。ログは使わない', () => {
  const s = SERIES.guide;
  assert.equal(typeof s.buildRecord, 'function');
  assert.equal(s.sourceFiles.length, 4);
  assert.equal(s.logOption, null);
  assert.ok(s.linkChecked.includes('scala.md') && s.linkChecked.includes('index.md'));
});
