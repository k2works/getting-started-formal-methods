import { createHash } from 'node:crypto';
import path from 'node:path';

/**
 * 実装側に書く、記事に差し込む範囲の目印。
 * コメントの書き方は、Scala・Promela は `//`、TLA+ は `\*`、Markdown は `<!-- … -->`。
 */
const COMMENT_PREFIXES = ['//', '\\*'];
const isMarker = (line, kind, name) =>
  COMMENT_PREFIXES.some((prefix) => line.trim() === `${prefix} article:${kind} ${name}`) ||
  line.trim() === `<!-- article:${kind} ${name} -->`;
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

/** sbt のログから、Stainless の検証条件の件数とテストの成功数を読む。Tests: の行が 2 つあれば、2 つめは application の件数 */
export function parseSbtLog(log) {
  const s = log.match(/total:\s*(\d+)\s+valid:\s*(\d+).*?invalid:\s*(\d+)\s+unknown:\s*(\d+)/);
  if (!s) throw new Error('ログに Stainless の要約（total: … valid: …）がありません');
  const tests = [...log.matchAll(/Tests: succeeded (\d+), failed (\d+)/g)].map((m) => ({
    succeeded: Number(m[1]),
    failed: Number(m[2]),
  }));
  if (tests.length === 0) throw new Error('ログにテストの要約（Tests: succeeded …）がありません');
  const [total, valid, invalid, unknown] = s.slice(1).map(Number);
  const parsed = { stainless: { total, valid, invalid, unknown }, tests: tests[0] };
  if (tests.length >= 2) parsed.application = tests[1];
  return parsed;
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
  if (record.application) {
    if (!actual.application) {
      problems.push('記録に application の件数がありますが、ログに application のテストの要約がありません');
    } else if (!same(record.application, actual.application)) {
      problems.push(
        `application のテストの件数が記録と違います。記録: ${JSON.stringify(record.application)}、実測: ${JSON.stringify(actual.application)}`,
      );
    }
  }
  return problems;
}

/** 検証報告書に求める要求 ID（INV-01〜15、L-01・L-02） */
export const REQUIRED_IDS = [
  ...Array.from({ length: 15 }, (_, i) => `INV-${String(i + 1).padStart(2, '0')}`),
  'L-01',
  'L-02',
];

/**
 * 検証報告書の結果表を検査する。要求 ID の行がそろい（重複なし）、最後の欄「保証されないこと」が空でないこと。
 * 表の行は、先頭の欄が要求 ID で始まるものだけを見る。
 */
export function checkReport(markdown, requiredIds = REQUIRED_IDS) {
  const rows = new Map();
  const problems = [];
  let headerWidth = 0;
  for (const line of markdown.split('\n')) {
    if (!line.trim().startsWith('|')) continue;
    const cells = line.trim().replace(/^\||\|$/g, '').split('|').map((c) => c.trim());
    if (cells[0] === '要求 ID') headerWidth = cells.length;
    const id = (cells[0].match(/^(INV-\d\d|L-\d\d)\b/) || [])[1];
    if (!id) continue;
    if (rows.has(id)) problems.push(`${id} の行が 2 つあります`);
    if (headerWidth && cells.length !== headerWidth) {
      problems.push(`${id} の行の列の数が ${cells.length} です（見出しは ${headerWidth}）`);
    }
    rows.set(id, cells);
  }
  for (const id of requiredIds) {
    const cells = rows.get(id);
    if (!cells) problems.push(`${id} の行がありません`);
    else if (cells[cells.length - 1] === '') problems.push(`${id} の「保証されないこと」の欄が空です`);
  }
  return problems;
}

/** Markdown の相対リンクの先が存在するかを検査する。URL とページ内リンクは見ない */
export function checkLinks(markdown, baseDir, exists) {
  const problems = [];
  const prose = markdown.replace(/^```[\s\S]*?^```/gm, '').replace(/`[^`\n]*`/g, '');
  for (const m of prose.matchAll(/\]\(([^)#\s]+)(?:#[^)]*)?\)/g)) {
    const target = m[1];
    if (/^[a-z][a-z0-9+.-]*:/i.test(target)) continue;
    const resolved = path.posix.normalize(path.posix.join(baseDir, target));
    if (!exists(resolved)) problems.push(`リンク先がありません: ${target}（${resolved}）`);
  }
  return problems;
}

/**
 * 保存したテストの出力（`Tests: succeeded N`）の件数が、同じ出力にあるテスト名の行（`- ` で始まる行）の数と一致するかを検査する。
 * 別のコマンドの出力を取り違えて保存すると、件数と行の数がずれる。
 */
export function checkSavedTests(text) {
  const m = text.match(/Tests: succeeded (\d+), failed (\d+)/);
  if (!m) return [];
  const lines = text.split('\n').filter((l) => l.startsWith('- ')).length;
  const total = Number(m[1]) + Number(m[2]);
  return total === lines ? [] : [`Tests の件数（成功 ${m[1]} + 失敗 ${m[2]}）と、テスト名の行の数（${lines}）が違います`];
}

/**
 * 検証報告書（章）に、要求 ID がそろっているかを検査する。
 * required の ID が報告書にあること、ほかの章に出てくる INV-nn・L-nn が報告書にあることを確かめる。
 */
export function checkIdCoverage(reportText, otherTexts, required) {
  const problems = [];
  const idPattern = /\b(?:INV-\d{2}|L-\d{2})\b/g;
  const inReport = new Set(reportText.match(idPattern) ?? []);
  for (const id of required) {
    if (!inReport.has(id)) problems.push(`報告書に要求 ID ${id} がありません`);
  }
  const seen = new Set(otherTexts.flatMap((t) => t.match(idPattern) ?? []));
  for (const id of [...seen].sort()) {
    if (!inReport.has(id)) problems.push(`章に出てくる要求 ID ${id} が、報告書にありません`);
  }
  return problems;
}
