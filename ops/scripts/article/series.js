import fs from 'node:fs';
import path from 'node:path';
import { parseSbtLog, verifyLog, checkSavedTests } from './lib.js';

/**
 * 連載ごとの設定。記事検査・生成の gulp タスクは、`--series=<名前>`（または環境変数 ARTICLE_SERIES）で選んだ設定を使う。
 * 新しい言語版を足すときは、ここに設定を 1 つ足す（タスクは変えない）。
 *
 * 設定の項目:
 * - articleDir: 記事（テンプレート `_templates/*.md.tmpl` と生成物、`results/`）の置き場所
 * - recordFile: CI の実行結果の記録。記事の数値はここからだけ差し込む
 * - sourceDirs: 記事が差し込む実装の置き場所と拡張子（変わると記録は古くなる）
 * - reportFile: 検証報告書（なければ null で、報告書の検査を飛ばす）
 * - linkChecked: リンク先の実在を検査する生成物
 * - logOption: `article:record`・`article:verify-log` が受け取る、ビルドログの引数名
 * - parseLog / verifyLog / checkRecord: ログの読み方、記録とログの突き合わせ、記録そのものの検査（ビルドツール・検証ツールごとに違う）
 * - savedTestsPattern: 保存したテストの出力の名前（件数と行の数を検査する）
 */

const chapters = (n) => Array.from({ length: n }, (_, i) => `chapter-${String(i).padStart(2, '0')}.md`);

// ---------- Scala 版（sbt + Stainless） ----------

const scalaCheckRecord = (record) => {
  const problems = [];
  if (record.stainless.invalid !== 0 || record.stainless.unknown !== 0) {
    problems.push(`Stainless に invalid または unknown があります: ${JSON.stringify(record.stainless)}`);
  }
  if (record.tests.failed !== 0) problems.push(`失敗したテストが ${record.tests.failed} 件あります`);
  if (record.application && record.application.failed !== 0) {
    problems.push(`application の失敗したテストが ${record.application.failed} 件あります`);
  }
  return problems;
};

// ---------- Kotlin 版（Gradle + Kotest + bmc4j） ----------

/**
 * Gradle のログから、Kotest のテスト件数と、bmc4j の証明の件数を読む。
 * テスト件数は、`[domain-test] Tests: succeeded N, failed M`（build.gradle.kts が出す行）。
 * 証明の件数は、bmc4j が出す `bmc4j: N proofs -> A verified, B refuted, C unknown`。
 */
export function parseGradleLog(log) {
  const t = log.match(/\[domain-test\]\s*Tests: succeeded (\d+), failed (\d+)/);
  if (!t) throw new Error('ログにテストの要約（[domain-test] Tests: succeeded …）がありません');
  const p = log.match(/bmc4j: (\d+) proofs -> (\d+) verified, (\d+) refuted, (\d+) unknown/);
  if (!p) throw new Error('ログに bmc4j の要約（bmc4j: N proofs -> …）がありません');
  const [total, verified, refuted, unknown] = p.slice(1).map(Number);
  const result = { tests: { succeeded: Number(t[1]), failed: Number(t[2]) }, proofs: { total, verified, refuted, unknown } };
  // concurrency モジュール（Lincheck）のテスト件数。ログにあるときだけ読む
  for (const module of ['concurrency', 'application']) {
    const c = log.match(new RegExp(`\\[${module}\\]\\s*Tests: succeeded (\\d+), failed (\\d+)`));
    if (c) result[module] = { succeeded: Number(c[1]), failed: Number(c[2]) };
  }
  return result;
}

export function verifyGradleLog(record, log) {
  const actual = parseGradleLog(log);
  const problems = [];
  const same = (a, b) => JSON.stringify(a) === JSON.stringify(b);
  if (!same(record.tests, actual.tests)) {
    problems.push(`テストの件数が記録と違います。記録: ${JSON.stringify(record.tests)}、実測: ${JSON.stringify(actual.tests)}`);
  }
  if (!same(record.application, actual.application)) {
    problems.push(`application のテストの件数が記録と違います。記録: ${JSON.stringify(record.application)}、実測: ${JSON.stringify(actual.application)}`);
  }
  if (!same(record.concurrency, actual.concurrency)) {
    problems.push(`並行のテストの件数が記録と違います。記録: ${JSON.stringify(record.concurrency)}、実測: ${JSON.stringify(actual.concurrency)}`);
  }
  if (!same(record.proofs, actual.proofs)) {
    problems.push(`証明の件数が記録と違います。記録: ${JSON.stringify(record.proofs)}、実測: ${JSON.stringify(actual.proofs)}`);
  }
  return problems;
}

export function checkGradleRecord(record) {
  const problems = [];
  if (record.tests.failed !== 0) problems.push(`失敗したテストが ${record.tests.failed} 件あります`);
  if (record.application && record.application.failed !== 0) problems.push(`失敗した application のテストが ${record.application.failed} 件あります`);
  if (record.concurrency && record.concurrency.failed !== 0) problems.push(`失敗した並行のテストが ${record.concurrency.failed} 件あります`);
  if (record.proofs.refuted !== 0) problems.push(`反駁された証明が ${record.proofs.refuted} 件あります`);
  if (record.proofs.unknown !== 0) problems.push(`結果が unknown の証明が ${record.proofs.unknown} 件あります`);
  return problems;
}

// ---------- Rust 版（cargo + Kani + Verus） ----------

/**
 * cargo test・cargo kani・verus の出力を 1 つにつないだログから、件数を読む。
 * テスト: `test result: ok. N passed; M failed`（ターゲットごとに出るので合計する）
 * Kani: `Complete - N successfully verified harnesses, M failures, T total.`
 * Verus: `verification results:: N verified, M errors`（3 回出る。1 つ目は第 1 章の例 `verus/ship_date.rs`、2 つ目は domain クレート、3 つ目は application の store.rs）
 */
export function parseCargoLog(log) {
  const results = [...log.matchAll(/test result: \w+\. (\d+) passed; (\d+) failed/g)];
  if (results.length === 0) throw new Error('ログに cargo test の要約（test result: …）がありません');
  const sum = (i) => results.reduce((n, m) => n + Number(m[i]), 0);
  const k = log.match(/Complete - (\d+) successfully verified harnesses, (\d+) failures, (\d+) total/);
  if (!k) throw new Error('ログに Kani の要約（Complete - N successfully verified harnesses …）がありません');
  const v = [...log.matchAll(/verification results:: (\d+) verified, (\d+) errors/g)];
  if (v.length < 3) throw new Error(`ログに Verus の要約（verification results:: …）が 3 つ要ります（${v.length} 個）。1 つ目は第 1 章の例、2 つ目は domain クレート、3 つ目は application の store.rs`);
  return {
    tests: { succeeded: sum(1), failed: sum(2) },
    kani: { verified: Number(k[1]), failed: Number(k[2]), total: Number(k[3]) },
    verus: { verified: Number(v[0][1]), errors: Number(v[0][2]) },
    verusCrate: { verified: Number(v[1][1]), errors: Number(v[1][2]) },
    verusApplication: { verified: Number(v[2][1]), errors: Number(v[2][2]) },
  };
}

export function verifyCargoLog(record, log) {
  const actual = parseCargoLog(log);
  const problems = [];
  const same = (a, b) => JSON.stringify(a) === JSON.stringify(b);
  const names = { tests: 'テスト', kani: 'Kani', verus: 'Verus（例）', verusCrate: 'Verus（クレート）', verusApplication: 'Verus（application）' };
  for (const key of Object.keys(names)) {
    if (!same(record[key], actual[key])) {
      problems.push(`${names[key]}の件数が記録と違います。記録: ${JSON.stringify(record[key])}、実測: ${JSON.stringify(actual[key])}`);
    }
  }
  return problems;
}

export function checkCargoRecord(record) {
  const problems = [];
  if (record.tests.failed !== 0) problems.push(`失敗したテストが ${record.tests.failed} 件あります`);
  if (record.kani.failed !== 0) problems.push(`失敗した Kani のハーネスが ${record.kani.failed} 件あります`);
  if (record.verus.errors !== 0) problems.push(`Verus（例）のエラーが ${record.verus.errors} 件あります`);
  if (record.verusCrate.errors !== 0) problems.push(`Verus（クレート）のエラーが ${record.verusCrate.errors} 件あります`);
  if (record.verusApplication.errors !== 0) problems.push(`Verus（application）のエラーが ${record.verusApplication.errors} 件あります`);
  return problems;
}

// ---------- Souther 版（souther examples + 十分性の測定） ----------

/**
 * `souther examples --format json` の出力（記録に使うレポート）から、版・十分性・behavior と例の件数を読む。
 * コマンドの前に JAVA_TOOL_OPTIONS の通知などが付いていても、最初の `{` から読む。
 */
export function parseSoutherReport(text) {
  const start = text.indexOf('{');
  let report;
  try {
    report = JSON.parse(start === -1 ? text : text.slice(start));
  } catch {
    throw new Error('レポートが JSON ではありません。`souther examples --format json` の出力を渡してください');
  }
  const behaviors = report.modules.flatMap((m) => m.behaviors ?? []);
  const count = (b) => (Array.isArray(b.rowsThatDoNotHold) ? b.rowsThatDoNotHold.length : Number(b.rowsThatDoNotHold ?? 0));
  const sum = (f) => behaviors.reduce((n, b) => n + f(b), 0);
  return {
    souther: { version: report.compilerVersion, schemaVersion: report.schemaVersion },
    adequacy: report.adequacy,
    behaviors: { total: behaviors.length, implemented: behaviors.filter((b) => b.implementation === 'implemented').length },
    rows: { total: sum((b) => b.rows), pending: sum((b) => b.pending), failing: sum(count) },
  };
}

export function verifySoutherReport(record, text) {
  const actual = parseSoutherReport(text);
  const problems = [];
  const same = (a, b) => JSON.stringify(a) === JSON.stringify(b);
  if (!same(record.souther, actual.souther)) {
    problems.push(`Souther の版が記録と違います。記録: ${JSON.stringify(record.souther)}、実測: ${JSON.stringify(actual.souther)}（${actual.souther.version}）`);
  }
  for (const [key, name] of [['adequacy', 'adequacy'], ['behaviors', 'behavior の件数'], ['rows', 'rows（例の件数）']]) {
    if (!same(record[key], actual[key])) {
      problems.push(`${name}が記録と違います。記録: ${JSON.stringify(record[key])}、実測: ${JSON.stringify(actual[key])}`);
    }
  }
  return problems;
}

export function checkSoutherRecord(record) {
  const problems = [];
  if (record.adequacy !== 'satisfied') problems.push(`adequacy が satisfied ではありません（${record.adequacy}）`);
  if (record.rows.pending !== 0) problems.push(`実装を待つ（保留の）例が ${record.rows.pending} 件あります`);
  if (record.rows.failing !== 0) problems.push(`成り立たない例が ${record.rows.failing} 件あります`);
  return problems;
}

// ---------- 三言語比較編（W1 の出力ハッシュ一致） ----------

/**
 * 言語ごとに、W1 の出力ハッシュが共通入力の期待ハッシュと一致するはずの規模。
 * Scala は、再帰が深く 100000 が実用外（10 分以上かかる）なので 10000 まで（C0 報告書）。
 */
export const W1_SIZES = {
  scala: [10, 1000, 10000],
  kotlin: [10, 1000, 10000, 100000],
  rust: [10, 1000, 10000, 100000],
  // ベンチ側に置く、`ensuring`・`require` を外した同じアルゴリズムの実装（参考値。採点には使わない）
  'scala-noensuring': [10, 1000, 10000, 100000],
};

/** W2（受注）の出力ハッシュが一致するはずの注文の件数。三言語とも同じ。 */
export const W2_SIZES = {
  scala: [1000, 30000, 300000],
  kotlin: [1000, 30000, 300000],
  rust: [1000, 30000, 300000],
};

/**
 * W4（在庫のイベント再生）の「ロット数_イベント数」。Scala は 1000 ロットの再生が 7 分以上かかり
 * 打ち切ったので、100 ロットだけ（記事に書く）。
 */
export const W4_SIZES = {
  scala: ['100_10000'],
  kotlin: ['100_10000', '1000_10000'],
  rust: ['100_10000', '1000_10000'],
};

/** W5（並行の引当）のスレッド数。ロック付きの引当の合計が在庫ちょうどになることを、三言語で確かめる。 */
export const W5_SIZES = {
  scala: [1, 4, 16],
  kotlin: [1, 4, 16],
  rust: [1, 4, 16],
};

const WORKLOADS = { w1: W1_SIZES, w2: W2_SIZES, w4: W4_SIZES, w5: W5_SIZES };

/**
 * 三言語のテスト出力をつないだログから、`[W1 hash match] <言語> n=<規模>`（W2・W4 も同じ形）の行を読む。
 * 各言語のテストは、期待ハッシュと一致したあとにこの行を出す。
 */
export function parseCompareLog(log) {
  const record = {};
  for (const [wl, table] of Object.entries(WORKLOADS)) {
    record[wl] = {};
    for (const lang of Object.keys(table)) {
      const sizes = [...log.matchAll(new RegExp(`\\[${wl.toUpperCase()} hash match\\] ${lang} n=(\\w+)`, 'g'))].map((m) =>
        /^\d+$/.test(m[1]) ? Number(m[1]) : m[1],
      );
      if (sizes.length === 0) throw new Error(`ログに ${lang} の ${wl.toUpperCase()} の一致の行（[${wl.toUpperCase()} hash match] ${lang} n=…）がありません`);
      record[wl][lang] = [...new Set(sizes)].sort((a, b) => (typeof a === 'number' ? a - b : a.localeCompare(b, 'en', { numeric: true })));
    }
  }
  return record;
}

export function verifyCompareLog(record, log) {
  const actual = parseCompareLog(log);
  return Object.entries(WORKLOADS).flatMap(([wl, table]) =>
    Object.keys(table)
      .filter((lang) => JSON.stringify(record[wl]?.[lang]) !== JSON.stringify(actual[wl][lang]))
      .map((lang) => `${lang} の ${wl.toUpperCase()} の一致が記録と違います。記録: ${JSON.stringify(record[wl]?.[lang])}、実測: ${JSON.stringify(actual[wl][lang])}`),
  );
}

export function checkCompareRecord(record) {
  const problems = [];
  for (const [wl, table] of Object.entries(WORKLOADS)) {
    for (const [lang, want] of Object.entries(table)) {
      const got = record[wl]?.[lang] ?? [];
      const missing = want.filter((n) => !got.includes(n));
      if (missing.length > 0) problems.push(`${lang} の ${wl.toUpperCase()} で、出力ハッシュの一致を確かめていない規模があります: ${missing.join('、')}`);
    }
  }
  return problems;
}

// ---------- ガイド（言語別の導入ガイド。件数は 4 連載の記録から集める） ----------

/** ガイドが件数を借りる、4 連載の記録ファイル */
export const GUIDE_RECORDS = {
  bouquet: path.join('docs', 'article', 'bouquet-formal-methods', 'results', 'bouquet.json'),
  kotlin: path.join('docs', 'article', 'bouquet-formal-methods-kotlin', 'results', 'bouquet-kotlin.json'),
  rust: path.join('docs', 'article', 'bouquet-formal-methods-rust', 'results', 'bouquet-rust.json'),
  souther: path.join('docs', 'article', 'bouquet-formal-methods-souther', 'results', 'bouquet-souther.json'),
};

const readText = (p) => fs.readFileSync(p, 'utf8');

/** 4 連載の記録から、時刻とハッシュを除いた件数を集める。ガイドの数値は、ここからだけ差し込む */
export function buildGuideRecord(read = readText) {
  const records = {};
  for (const [name, file] of Object.entries(GUIDE_RECORDS)) {
    const { recordedAt, sourceHash, ...counts } = JSON.parse(read(file));
    records[name] = counts;
  }
  return { records };
}

/** ガイドの記録が、いまの 4 連載の記録とずれていないか（ログではなく、元の記録と突き合わせる） */
export function verifyGuideRecord(record, read = readText) {
  const actual = buildGuideRecord(read).records;
  return Object.keys(GUIDE_RECORDS)
    .filter((name) => JSON.stringify(record.records?.[name]) !== JSON.stringify(actual[name]))
    .map((name) => `${name} 連載の件数が、ガイドの記録と違います。\`gulp article:record --series=guide\` で更新してください`);
}

/** 各連載の記録の検査は、その連載の article:check が行う */
export const checkGuideRecord = () => [];

// ---------- 設定 ----------

export const SERIES = {
  bouquet: {
    name: 'bouquet',
    articleDir: path.join('docs', 'article', 'bouquet-formal-methods'),
    recordFile: path.join('docs', 'article', 'bouquet-formal-methods', 'results', 'bouquet.json'),
    sourceDirs: [
      { dir: path.join('apps', 'bouquet', 'domain', 'src'), exts: ['.scala'] },
      { dir: path.join('apps', 'bouquet', 'domain-test', 'src'), exts: ['.scala'] },
      { dir: path.join('apps', 'bouquet', 'application', 'src'), exts: ['.scala'] },
      { dir: path.join('apps', 'bouquet', 'verification'), exts: ['.tla', '.cfg', '.pml'] },
    ],
    reportFile: path.join('docs', 'development', 'bouquet', 'verification_report.md'),
    linkChecked: [...chapters(11), 'appendix-a.md', 'appendix-b.md', 'index.md'],
    logOption: '--sbt-log=',
    parseLog: parseSbtLog,
    verifyLog,
    checkRecord: scalaCheckRecord,
    checkSavedTests,
  },
  kotlin: {
    name: 'kotlin',
    articleDir: path.join('docs', 'article', 'bouquet-formal-methods-kotlin'),
    recordFile: path.join('docs', 'article', 'bouquet-formal-methods-kotlin', 'results', 'bouquet-kotlin.json'),
    sourceDirs: [{ dir: path.join('apps', 'bouquet-kotlin'), exts: ['.kt', '.kts'] }],
    reportFile: null,
    linkChecked: [...chapters(11), 'appendix-a.md', 'appendix-b.md', 'index.md'],
    requiredIds: {
      reportChapter: 'chapter-10.md',
      ids: [...Array.from({ length: 15 }, (_, i) => `INV-${String(i + 1).padStart(2, '0')}`), 'L-01', 'L-02'],
    },
    logOption: '--gradle-log=',
    parseLog: parseGradleLog,
    verifyLog: verifyGradleLog,
    checkRecord: checkGradleRecord,
    checkSavedTests,
  },
  rust: {
    name: 'rust',
    articleDir: path.join('docs', 'article', 'bouquet-formal-methods-rust'),
    recordFile: path.join('docs', 'article', 'bouquet-formal-methods-rust', 'results', 'bouquet-rust.json'),
    sourceDirs: [{ dir: path.join('apps', 'bouquet-rust'), exts: ['.rs', '.toml'] }],
    reportFile: path.join('docs', 'article', 'bouquet-formal-methods-rust', 'chapter-10.md'),
    linkChecked: [...chapters(11), 'appendix-a.md', 'appendix-b.md', 'index.md'],
    logOption: '--cargo-log=',
    parseLog: parseCargoLog,
    verifyLog: verifyCargoLog,
    checkRecord: checkCargoRecord,
    checkSavedTests,
  },
  souther: {
    name: 'souther',
    articleDir: path.join('docs', 'article', 'bouquet-formal-methods-souther'),
    recordFile: path.join('docs', 'article', 'bouquet-formal-methods-souther', 'results', 'bouquet-souther.json'),
    sourceDirs: [{ dir: path.join('apps', 'bouquet-souther'), exts: ['.sou', '.java', '.sh'] }],
    reportFile: path.join('docs', 'article', 'bouquet-formal-methods-souther', 'chapter-07.md'),
    linkChecked: [...chapters(8), 'appendix-a.md', 'appendix-b.md', 'index.md'],
    requiredIds: {
      reportChapter: 'chapter-07.md',
      ids: [...Array.from({ length: 15 }, (_, i) => `INV-${String(i + 1).padStart(2, '0')}`), 'L-01', 'L-02'],
    },
    logOption: '--souther-report=',
    parseLog: parseSoutherReport,
    verifyLog: verifySoutherReport,
    checkRecord: checkSoutherRecord,
    checkSavedTests,
  },
  guide: {
    name: 'guide',
    articleDir: path.join('docs', 'article', 'bouquet-formal-methods-guide'),
    recordFile: path.join('docs', 'article', 'bouquet-formal-methods-guide', 'results', 'bouquet-guide.json'),
    sourceDirs: [],
    sourceFiles: Object.values(GUIDE_RECORDS),
    reportFile: null,
    linkChecked: ['scala.md', 'kotlin.md', 'rust.md', 'souther.md', 'index.md'],
    logOption: null,
    buildRecord: buildGuideRecord,
    parseLog: () => ({}),
    verifyLog: (record) => verifyGuideRecord(record),
    checkRecord: checkGuideRecord,
    checkSavedTests,
  },
  compare: {
    name: 'compare',
    articleDir: path.join('docs', 'article', 'bouquet-formal-methods-compare'),
    recordFile: path.join('docs', 'article', 'bouquet-formal-methods-compare', 'results', 'bouquet-compare.json'),
    sourceDirs: [
      { dir: path.join('apps', 'benchmark-scala', 'src'), exts: ['.scala'] },
      { dir: path.join('apps', 'benchmark-kotlin', 'src'), exts: ['.kt'] },
      { dir: path.join('apps', 'benchmark-rust', 'src'), exts: ['.rs'] },
      { dir: path.join('apps', 'benchmark-rust', 'tests'), exts: ['.rs'] },
      { dir: path.join('apps', 'benchmark-rust', 'benches'), exts: ['.rs'] },
      { dir: path.join('ops', 'scripts', 'benchmark'), exts: ['.js'] },
    ],
    reportFile: null,
    linkChecked: [...chapters(8), 'appendix-a.md', 'appendix-b.md', 'index.md'],
    logOption: '--compare-log=',
    parseLog: parseCompareLog,
    verifyLog: verifyCompareLog,
    checkRecord: checkCompareRecord,
    checkSavedTests,
  },
};

/** `--series=<名前>`（引数が優先）か環境変数 ARTICLE_SERIES で連載を選ぶ。指定がなければ Scala 版 */
export function resolveSeries(argv, env) {
  const arg = argv.find((a) => a.startsWith('--series='));
  const name = arg ? arg.slice('--series='.length) : env.ARTICLE_SERIES || 'bouquet';
  const series = SERIES[name];
  if (!series) throw new Error(`連載 "${name}" はありません。選べる名前: ${Object.keys(SERIES).join('、')}`);
  return series;
}
