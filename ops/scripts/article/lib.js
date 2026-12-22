import { createHash } from 'node:crypto';

/**
 * 実装側に書く、記事に差し込む範囲の目印。
 * コメントの書き方は、Scala・Promela は `//`、TLA+ は `\*`。
 */
const COMMENT_PREFIXES = ['//', '\\*'];
const isMarker = (line, kind, name) =>
  COMMENT_PREFIXES.some((prefix) => line.trim() === `${prefix} article:${kind} ${name}`);
const isBegin = (line, name) => isMarker(line, 'begin', name);
const isEnd = (line, name) => isMarker(line, 'end', name);

/** テンプレートの差し込み記法 */
const PLACEHOLDER = /\{\{(コード|記録|出力):([^}]+)\}\}/g;

/** 行頭の空白の、共通部分を外す */
function dedent(lines) {
  const indents = lines.filter((l) => l.trim() !== '').map((l) => l.match(/^ */)[0].length);
  const common = indents.length === 0 ? 0 : Math.min(...indents);
  return lines.map((l) => l.slice(common));
}

/**
 * 実装の原文から、名前付きの範囲を取り出す。
 * 範囲は `// article:begin 名前`（TLA+ は `\\* article:begin 名前`）と、対応する end の間の行。
 */
export function extractSnippet(source, name) {
  const lines = source.split('\n');
  const begins = lines.flatMap((l, i) => (isBegin(l, name) ? [i] : []));
  if (begins.length === 0) throw new Error(`範囲 "${name}" の begin が見つかりません`);
  if (begins.length > 1) throw new Error(`範囲 "${name}" の begin が ${begins.length} 回あります`);
  const start = begins[0] + 1;
  const endIndex = lines.findIndex((l, i) => i >= start && isEnd(l, name));
  if (endIndex === -1) throw new Error(`範囲 "${name}" の end が見つかりません`);
  return dedent(lines.slice(start, endIndex)).join('\n');
}

/** "a.b.c" の形で、記録の値を取り出す */
function lookup(record, keyPath) {
  const value = keyPath.split('.').reduce((acc, k) => (acc == null ? undefined : acc[k]), record);
  if (value === undefined) throw new Error(`記録に "${keyPath}" がありません`);
  return String(value);
}

/**
 * テンプレートの `{{コード:パス#名前}}`・`{{記録:キー}}`・`{{出力:パス}}` を置き換える。
 * 手で転記しないための仕組み。
 */
export function renderTemplate(template, { readFile, record }) {
  return template.replace(PLACEHOLDER, (_, kind, arg) => {
    if (kind === '記録') return lookup(record, arg.trim());
    if (kind === '出力') return readFile(arg.trim()).replace(/\n+$/, '');
    const [file, name] = arg.split('#');
    return extractSnippet(readFile(file.trim()), name.trim());
  });
}

/** 記事の元になる実装ファイル群のハッシュ。記録が古くなったことを見つける */
export function hashSources(paths, readFile) {
  const h = createHash('sha256');
  for (const p of [...paths].sort()) {
    h.update(p);
    h.update('\0');
    h.update(readFile(p));
    h.update('\0');
  }
  return h.digest('hex');
}

/** 記録と、いまの実装のハッシュを突き合わせる */
export function checkRecord(record, currentHash) {
  return record.sourceHash === currentHash
    ? []
    : ['記録ファイルが古いです（実装が変わっています）。`gulp article:record` で更新してください'];
}

/** sbt のログから、Stainless の検証条件の件数とテストの成功数を読む */
export function parseSbtLog(log) {
  const s = log.match(/total:\s*(\d+)\s+valid:\s*(\d+).*?invalid:\s*(\d+)\s+unknown:\s*(\d+)/);
  if (!s) throw new Error('ログに Stainless の要約（total: … valid: …）がありません');
  const t = log.match(/Tests: succeeded (\d+), failed (\d+)/);
  if (!t) throw new Error('ログにテストの要約（Tests: succeeded …）がありません');
  const [total, valid, invalid, unknown] = s.slice(1).map(Number);
  return {
    stainless: { total, valid, invalid, unknown },
    tests: { succeeded: Number(t[1]), failed: Number(t[2]) },
  };
}

/** CI の sbt のログを、記録ファイルの件数と突き合わせる。記事の数値が実測とずれていないかを CI で守る */
export function verifyLog(record, log) {
  const actual = parseSbtLog(log);
  const problems = [];
  const same = (a, b) => JSON.stringify(a) === JSON.stringify(b);
  if (!same(record.stainless, actual.stainless)) {
    problems.push(
      `Stainless の件数が記録と違います。記録: ${JSON.stringify(record.stainless)}、実測: ${JSON.stringify(actual.stainless)}`,
    );
  }
  if (!same(record.tests, actual.tests)) {
    problems.push(
      `テストの件数が記録と違います。記録: ${JSON.stringify(record.tests)}、実測: ${JSON.stringify(actual.tests)}`,
    );
  }
  return problems;
}
