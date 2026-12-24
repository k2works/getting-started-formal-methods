import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  extractSnippet,
  renderTemplate,
  hashSources,
  checkRecord,
  parseSbtLog,
  verifyLog,
  checkReport,
  checkLinks,
  checkSavedTests,
} from './lib.js';

const SOURCE = [
  'object Shipping {',
  '  // article:begin shipDate',
  '  def shipDate(d: Int): Int = {',
  '    d - 1',
  '  }',
  '  // article:end shipDate',
  '}',
].join('\n');

test('extractSnippet: マーカーの間の行を、共通のインデントを外して返す', () => {
  assert.equal(
    extractSnippet(SOURCE, 'shipDate'),
    ['def shipDate(d: Int): Int = {', '  d - 1', '}'].join('\n'),
  );
});

const TLA_SOURCE = [
  '---- MODULE Bouquet ----',
  '\\* article:begin change-date',
  'ChangeDate(o) ==',
  '  /\\ state[o] = "受注済"',
  '\\* article:end change-date',
  '====',
].join('\n');

test('extractSnippet: TLA+ のコメント（\\*）の目印でも取り出せる', () => {
  assert.equal(
    extractSnippet(TLA_SOURCE, 'change-date'),
    ['ChangeDate(o) ==', '  /\\ state[o] = "受注済"'].join('\n'),
  );
});

test('extractSnippet: 名前がなければ、名前を含むエラーにする', () => {
  assert.throws(() => extractSnippet(SOURCE, 'nothing'), /nothing/);
});

test('extractSnippet: 同じ名前が 2 回あればエラーにする', () => {
  const dup = `${SOURCE}\n${SOURCE}`;
  assert.throws(() => extractSnippet(dup, 'shipDate'), /shipDate/);
});

test('extractSnippet: end がなければエラーにする', () => {
  const broken = SOURCE.replace('  // article:end shipDate\n', '');
  assert.throws(() => extractSnippet(broken, 'shipDate'), /end/);
});

const readFile = (p) => {
  if (p === 'a/Shipping.scala') return SOURCE;
  throw new Error(`not found: ${p}`);
};

test('renderTemplate: {{コード:パス#名前}} を実装の原文に置き換える', () => {
  const out = renderTemplate('前\n{{コード:a/Shipping.scala#shipDate}}\n後', {
    readFile,
    record: {},
  });
  assert.equal(out, '前\ndef shipDate(d: Int): Int = {\n  d - 1\n}\n後');
});

test('renderTemplate: {{記録:a.b}} を記録ファイルの値に置き換える', () => {
  const out = renderTemplate('件数は {{記録:stainless.valid}} 件', {
    readFile,
    record: { stainless: { valid: 428 } },
  });
  assert.equal(out, '件数は 428 件');
});

test('renderTemplate: 記録にないキーはエラーにする', () => {
  assert.throws(
    () => renderTemplate('{{記録:stainless.nothing}}', { readFile, record: { stainless: {} } }),
    /stainless\.nothing/,
  );
});

test('renderTemplate: 読めないファイルはエラーにする', () => {
  assert.throws(
    () => renderTemplate('{{コード:b/None.scala#x}}', { readFile, record: {} }),
    /b\/None\.scala/,
  );
});

test('hashSources: 内容が変わるとハッシュが変わり、同じなら同じ', () => {
  const files = { 'x.scala': 'a', 'y.scala': 'b' };
  const read = (p) => files[p];
  const h1 = hashSources(['x.scala', 'y.scala'], read);
  assert.equal(h1, hashSources(['x.scala', 'y.scala'], read));
  files['y.scala'] = 'c';
  assert.notEqual(h1, hashSources(['x.scala', 'y.scala'], read));
});

test('checkRecord: 実装のハッシュが記録と違えば、古いと報告する', () => {
  const problems = checkRecord({ sourceHash: 'old' }, 'new');
  assert.equal(problems.length, 1);
  assert.match(problems[0], /古い/);
});

test('checkRecord: 同じなら問題なし', () => {
  assert.deepEqual(checkRecord({ sourceHash: 'same' }, 'same'), []);
});

const LOG = [
  '[info] ║ total: 428  valid: 428  (230 from cache, 198 trivial) invalid: 0    unknown: 0    time:    0.12   ║',
  '[info] Total number of tests run: 95',
  '[info] Tests: succeeded 95, failed 0, canceled 0, ignored 0, pending 0',
  '[info] All tests passed.',
].join('\n');

test('parseSbtLog: Stainless の件数とテストの成功数を読む', () => {
  assert.deepEqual(parseSbtLog(LOG), {
    stainless: { total: 428, valid: 428, invalid: 0, unknown: 0 },
    tests: { succeeded: 95, failed: 0 },
  });
});

test('parseSbtLog: Stainless の要約がなければエラーにする', () => {
  assert.throws(() => parseSbtLog('[info] Tests: succeeded 1, failed 0'), /Stainless/);
});

test('parseSbtLog: テストの要約がなければエラーにする', () => {
  assert.throws(() => parseSbtLog('total: 1  valid: 1  invalid: 0 unknown: 0'), /テスト/);
});

test('renderTemplate: {{出力:パス}} をファイルの内容（末尾の改行なし）に置き換える', () => {
  const out = renderTemplate('```text\n{{出力:a/out.txt}}\n```', {
    readFile: (p) => (p === 'a/out.txt' ? 'line1\nline2\n' : ''),
    record: {},
  });
  assert.equal(out, '```text\nline1\nline2\n```');
});

const RECORD = {
  stainless: { total: 428, valid: 428, invalid: 0, unknown: 0 },
  tests: { succeeded: 95, failed: 0 },
};

test('verifyLog: ログの件数が記録と同じなら問題なし', () => {
  assert.deepEqual(verifyLog(RECORD, LOG), []);
});

test('verifyLog: Stainless の件数が違えば、記録の値とログの値を示して報告する', () => {
  const log = LOG.replace('total: 428  valid: 428', 'total: 430  valid: 430');
  const problems = verifyLog(RECORD, log);
  assert.equal(problems.length, 1);
  assert.match(problems[0], /Stainless/);
  assert.match(problems[0], /428/);
  assert.match(problems[0], /430/);
});

test('verifyLog: テストの件数が違えば報告する', () => {
  const log = LOG.replace('succeeded 95', 'succeeded 96');
  const problems = verifyLog(RECORD, log);
  assert.equal(problems.length, 1);
  assert.match(problems[0], /テスト/);
});

// ---- Bolt E：application の件数、報告書の検査、リンクの検査 ----

const LOG2 = `${LOG}\n[info] Tests: succeeded 35, failed 0, canceled 0, ignored 0, pending 0`;

test('parseSbtLog: Tests: の行が 2 つあれば、2 つめを application の件数として読む', () => {
  const parsed = parseSbtLog(LOG2);
  assert.deepEqual(parsed.tests, { succeeded: 95, failed: 0 });
  assert.deepEqual(parsed.application, { succeeded: 35, failed: 0 });
});

test('parseSbtLog: Tests: の行が 1 つなら、application は無い', () => {
  assert.equal(parseSbtLog(LOG).application, undefined);
});

test('verifyLog: 記録に application があり、ログの件数が違えば報告する', () => {
  const rec = { ...RECORD, application: { succeeded: 34, failed: 0 } };
  const problems = verifyLog(rec, LOG2);
  assert.equal(problems.length, 1);
  assert.match(problems[0], /application/);
  assert.match(problems[0], /34/);
  assert.match(problems[0], /35/);
});

test('verifyLog: 記録に application があるのに、ログに無ければ報告する', () => {
  const rec = { ...RECORD, application: { succeeded: 35, failed: 0 } };
  const problems = verifyLog(rec, LOG);
  assert.equal(problems.length, 1);
  assert.match(problems[0], /application/);
});

const ids = ['INV-01', 'INV-02', 'L-01'];
const row = (id, last) => `| ${id} 説明 | 対象 | 手段 | 結果 | 証跡 | ${last} |`;
const REPORT = ['| 要求 ID | 対象 | 手段 | 結果 | 証跡 | 保証されないこと |', '| :-- | :-- | :-- | :-- | :-- | :-- |']
  .concat(ids.map((id) => row(id, '範囲の外')))
  .join('\n');

test('checkReport: 必要な要求 ID がそろい、最後の欄が空でなければ問題なし', () => {
  assert.deepEqual(checkReport(REPORT, ids), []);
});

test('checkReport: 要求 ID の行が無ければ、その ID を報告する', () => {
  const problems = checkReport(REPORT.replace(row('L-01', '範囲の外'), ''), ids);
  assert.equal(problems.length, 1);
  assert.match(problems[0], /L-01/);
});

test('checkReport: 「保証されないこと」の欄が空なら、その ID を報告する', () => {
  const problems = checkReport(REPORT.replace(row('INV-02', '範囲の外'), row('INV-02', '  ')), ids);
  assert.equal(problems.length, 1);
  assert.match(problems[0], /INV-02/);
  assert.match(problems[0], /保証されないこと/);
});

test('checkReport: 同じ要求 ID の行が 2 つあれば報告する', () => {
  const problems = checkReport(`${REPORT}\n${row('INV-01', '範囲の外')}`, ids);
  assert.equal(problems.length, 1);
  assert.match(problems[0], /INV-01/);
});

test('checkLinks: 相対リンクの先が無ければ報告する。URL・ページ内リンクは見ない', () => {
  const md = '[a](x/a.md) [b](../b.md#sec) [c](https://example.com/c) [d](#top) [e](missing.md)';
  const exists = (p) => ['docs/x/a.md', 'b.md'].includes(p);
  const problems = checkLinks(md, 'docs', exists);
  assert.equal(problems.length, 1);
  assert.match(problems[0], /missing\.md/);
});

test('extractSnippet: Markdown の HTML コメントの目印（<!-- article:begin 名前 -->）でも取り出せる', () => {
  const md = ['前文', '<!-- article:begin tbl -->', '| a | b |', '| 1 | 2 |', '<!-- article:end tbl -->', '後文'].join('\n');
  assert.equal(extractSnippet(md, 'tbl'), '| a | b |\n| 1 | 2 |');
});

test('checkReport: 列の数が見出しと違う行があれば、その ID を報告する', () => {
  const short = '| INV-02 説明 | 対象 | 手段 | 結果 | 範囲の外 |';
  const problems = checkReport(REPORT.replace(row('INV-02', '範囲の外'), short), ids);
  assert.equal(problems.length, 1);
  assert.match(problems[0], /INV-02/);
  assert.match(problems[0], /列/);
});

test('checkSavedTests: 保存した出力の「Tests: succeeded N」が、テスト名の行の数と一致すれば問題なし', () => {
  const out = ['FooSpec:', '- a', '- b', 'Tests: succeeded 2, failed 0, canceled 0, ignored 0, pending 0'].join('\n');
  assert.deepEqual(checkSavedTests(out), []);
});

test('checkSavedTests: 件数と行の数が違えば報告する（取り違えた出力を保存した場合）', () => {
  const out = ['FooSpec:', '- a', '- b', 'Tests: succeeded 29, failed 0, canceled 0, ignored 0, pending 0'].join('\n');
  const problems = checkSavedTests(out);
  assert.equal(problems.length, 1);
  assert.match(problems[0], /29/);
  assert.match(problems[0], /2/);
});

test('checkSavedTests: 失敗したテストを含む出力は、失敗の行も数える', () => {
  const out = ['FooSpec:', '- a', '- b *** FAILED ***', 'Tests: succeeded 1, failed 1, canceled 0, ignored 0, pending 0'].join('\n');
  assert.deepEqual(checkSavedTests(out), []);
});

test('checkLinks: コードブロックとインライン・コードの中は、リンクとして見ない', () => {
  const md = ['`f(x)](y` と書く', '```scala', 'xs.map(a => a)](zz)', '```', '[ok](a.md)'].join('\n');
  assert.deepEqual(checkLinks(md, 'docs', (p) => p === 'docs/a.md'), []);
});

test('checkIdCoverage: 報告書にない要求 ID を指摘する', async () => {
  const { checkIdCoverage } = await import('./lib.js');
  assert.deepEqual(checkIdCoverage('INV-01 L-01', ['INV-01'], ['INV-01', 'L-01']), []);
  assert.equal(checkIdCoverage('INV-01', ['INV-02'], ['INV-01', 'L-01']).length, 2);
});
