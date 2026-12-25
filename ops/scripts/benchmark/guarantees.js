/**
 * 三言語比較編 第 1 章：要求 ID ごとの「最も強い保証」を、各連載の第 10 章の表から読み、点にする。
 * 手で転記しない。点の付け方は、採点式（保証の強さ）のとおり：
 *   証明 3、有界検査・モデル検査 2、性質テスト・型 1、なし 0。
 * 各連載の表の「保証の状態」のことばから、決まった規則で点にする（下の level*）。
 * 使い方: node ops/scripts/benchmark/guarantees.js  → results/guarantees_table.md と guarantees.json を書く
 */
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', '..', '..');
const ARTICLES = path.join(ROOT, 'docs', 'article');
const OUT_DIR = path.join(ARTICLES, 'bouquet-formal-methods-compare', 'results');

/** 言語ごとの、第 10 章のファイルと、「保証の状態」の列（0 始まり）。Kotlin の表は、状態の列が 1 つ手前 */
export const SOURCES = {
  scala: { file: path.join(ARTICLES, 'bouquet-formal-methods', 'chapter-10.md'), col: 3 },
  kotlin: { file: path.join(ARTICLES, 'bouquet-formal-methods-kotlin', 'chapter-10.md'), col: 2 },
  rust: { file: path.join(ARTICLES, 'bouquet-formal-methods-rust', 'chapter-10.md'), col: 3 },
};

export const LANGS = Object.keys(SOURCES);

/** Scala・Rust：証明済 → 3、保証（モデル検査）→ 2、確認（テスト）→ 1 */
export function levelStandard(status) {
  if (status.includes('証明済')) return 3;
  if (status.includes('保証')) return 2;
  if (status.includes('確認')) return 1;
  throw new Error(`保証の状態を点にできません: ${status}`);
}

/** Kotlin：言えない → 0、有界で証明済・探索で未検出 → 2、確認 → 1。「モデルで保証（引用）」は Scala 版の結果の引用なので、数えない */
export function levelKotlin(status) {
  if (status.includes('言えない')) return 0;
  if (status.includes('有界で証明済') || status.includes('探索で未検出')) return 2;
  if (status.includes('確認')) return 1;
  throw new Error(`保証の状態を点にできません: ${status}`);
}

const LEVEL = { scala: levelStandard, kotlin: levelKotlin, rust: levelStandard };

/** 第 10 章から、要求 ID ごとの { title, status } を読む */
export function readRows(markdown, col) {
  const rows = new Map();
  for (const line of markdown.split('\n')) {
    if (!/^\| (INV-\d\d|L-0\d) /.test(line)) continue;
    const cells = line.trim().replace(/^\||\|$/g, '').split('|').map((c) => c.trim());
    const [id, ...title] = cells[0].split(' ');
    rows.set(id, { title: title.join(' '), status: cells[col].replaceAll('**', '') });
  }
  return rows;
}

export const IDS = [...Array.from({ length: 15 }, (_, i) => `INV-${String(i + 1).padStart(2, '0')}`), 'L-01', 'L-02'];

export function compute(read = (f) => fs.readFileSync(f, 'utf8')) {
  const perLang = Object.fromEntries(LANGS.map((l) => [l, readRows(read(SOURCES[l].file), SOURCES[l].col)]));
  const rows = IDS.map((id) => {
    const row = { id, title: perLang.scala.get(id)?.title };
    for (const l of LANGS) {
      const r = perLang[l].get(id);
      if (!r) throw new Error(`${l} の第 10 章の表に ${id} がありません`);
      row[l] = { status: r.status, level: LEVEL[l](r.status) };
    }
    return row;
  });
  const total = Object.fromEntries(LANGS.map((l) => [l, rows.reduce((a, r) => a + r[l].level, 0)]));
  /** 平均 ÷ 3 × 5（小数 2 桁） */
  const score = Object.fromEntries(LANGS.map((l) => [l, Math.round((total[l] / rows.length / 3) * 5 * 100) / 100]));
  return { rows, total, score };
}

const MARK = ['なし', '型・テスト', '有界・モデル', '証明'];

export function renderTable({ rows, total, score }) {
  const lines = ['| 要求 ID | Scala | Kotlin | Rust |', '| :-- | :-- | :-- | :-- |'];
  for (const r of rows) {
    lines.push(`| ${r.id} ${r.title} | ${LANGS.map((l) => `${r[l].level}（${r[l].status}）`).join(' | ')} |`);
  }
  lines.push(`| **合計（51 点満点）** | ${LANGS.map((l) => `**${total[l]}**`).join(' | ')} |`);
  lines.push(`| **保証の強さ（5 点満点）** | ${LANGS.map((l) => `**${score[l].toFixed(2)}**`).join(' | ')} |`);
  return lines.join('\n') + '\n';
}

export { MARK };

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const result = compute();
  fs.mkdirSync(OUT_DIR, { recursive: true });
  fs.writeFileSync(path.join(OUT_DIR, 'guarantees_table.md'), renderTable(result));
  fs.writeFileSync(path.join(OUT_DIR, 'guarantees.json'), JSON.stringify(result, null, 2) + '\n');
  console.log('書きました:', path.relative(ROOT, OUT_DIR), result.total, result.score);
}
