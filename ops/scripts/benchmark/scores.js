/**
 * 三言語比較編 第 5〜7 章：採点式（comparison_scoring_formula.md）のとおりに、7 つの軸の点を計算する。
 * 入力は、保存した生データ（results/raw/）、第 1 章の点（guarantees.json）、行数（loc.js）、scores_input.json。
 * 使い方: node ops/scripts/benchmark/scores.js → results/ に scores.json・scores_*.md・radar*.md を書く
 */
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { countAll } from './loc.js';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', '..', '..');
const RESULTS = path.join(ROOT, 'docs', 'article', 'bouquet-formal-methods-compare', 'results');
const RAW = path.join(RESULTS, 'raw');

export const LANGS = ['scala', 'kotlin', 'rust'];
const NAME = { scala: 'Scala', kotlin: 'Kotlin', rust: 'Rust' };

/** 「2 倍遅いごとに 1 点減」。最良が 5 点。下限 1 */
export const ratioScore = (value, best) => Math.max(1, 5 - Math.log2(value / best));
const round2 = (x) => Math.round(x * 100) / 100;
/** 採点式：各軸 0〜5 点、0.5 点刻みに丸める */
export const round05 = (x) => Math.round(x * 2) / 2;
const geoMean = (xs) => Math.exp(xs.reduce((a, x) => a + Math.log(x), 0) / xs.length);
const median = (xs) => {
  const s = [...xs].sort((a, b) => a - b);
  const m = s.length >> 1;
  return s.length % 2 ? s[m] : (s[m - 1] + s[m]) / 2;
};

// ---------- 生データの読み取り（すべてマイクロ秒） ----------

const UNIT = { ns: 1e-3, 'µs': 1, us: 1, ms: 1e3, s: 1e6 };

/** Criterion の出力から { "グループ/名前": 中央値の推定 µs }。名前だけの行のあとに time の行が来る形も読む */
export function parseCriterion(text) {
  const out = {};
  let pending = null;
  for (const line of text.split('\n')) {
    const time = line.match(/time:\s+\[\S+ \S+ ([\d.]+) (ns|µs|us|ms|s) \S+ \S+\]/);
    const name = line.match(/^([A-Za-z0-9_]+\/\S+)/);
    if (name) pending = name[1];
    if (time && pending) {
      out[pending] = Number(time[1]) * UNIT[time[2]];
      pending = null;
    }
  }
  return out;
}

/** JMH（Scala・Kotlin）の JSON から { "メソッド名/パラメータ値": 平均時間 µs } */
export function parseJmh(json) {
  const out = {};
  for (const b of JSON.parse(json)) out[`${b.benchmark.split('.').pop()}/${Object.values(b.params)[0]}`] = b.primaryMetric.score;
  return out;
}

export function loadTimes(read = (f) => fs.readFileSync(path.join(RAW, f), 'utf8')) {
  const jmh = (...fs_) => Object.assign({}, ...fs_.map((f) => parseJmh(read(f))));
  const criterion = (...fs_) => Object.assign({}, ...fs_.map((f) => parseCriterion(read(f))));
  return {
    scala: jmh('w1_scala_small.json', 'w1_scala_10000.json', 'w1_scala_noens_big.json', 'w2_scala_jmh.json', 'w4_scala_jmh.json', 'w5_scala_jmh.json'),
    kotlin: jmh('w1_kotlin_jmh.json', 'w2_kotlin_jmh.json', 'w4_kotlin_jmh.json', 'w5_kotlin_jmh.json'),
    rust: criterion('w1_rust_criterion.txt', 'w2_rust_criterion.txt', 'w4_rust_criterion.txt', 'w5_rust_criterion.txt'),
  };
}

/** 性能の採点に使う規模（3 言語すべてに値がある、最大の規模。W5 は 4 コアに合わせてスレッド 4） */
export const PERF_CASES = {
  W1: { label: 'W1 引当（ロット 10,000 件、µs）', scala: 'allocate/10000', scalaRef: 'allocateNoEnsuring/10000', kotlin: 'allocate/10000', rust: 'W1_allocate/n=10000', rustRef: 'W1_allocate_no_clone/n=10000' },
  W2: { label: 'W2 受注（注文 300,000 件、µs）', scala: 'orders/300000', kotlin: 'orders/300000', rust: 'W2_orders/n=300000' },
  W4: { label: 'W4 イベント再生（100 ロット・1 万イベント、µs）', scala: 'replay/100_10000', kotlin: 'replay/100_10000', rust: 'W4_replay/n=100_10000' },
  W5: { label: 'W5 並行の引当（4 スレッド、µs）', scala: 'locked/4', kotlin: 'locked/4', rust: 'W5_locked/t=4' },
};

function perfScores(times, ref) {
  const rows = Object.entries(PERF_CASES).map(([id, c]) => {
    const value = {
      scala: times.scala[ref && c.scalaRef ? c.scalaRef : c.scala],
      kotlin: times.kotlin[c.kotlin],
      rust: times.rust[ref && c.rustRef ? c.rustRef : c.rust],
    };
    for (const l of LANGS) if (!(value[l] > 0)) throw new Error(`${id} の ${l} の値がありません`);
    const best = Math.min(...Object.values(value));
    return { id, label: c.label, value, score: Object.fromEntries(LANGS.map((l) => [l, ratioScore(value[l], best)])) };
  });
  return { rows, score: Object.fromEntries(LANGS.map((l) => [l, geoMean(rows.map((r) => r.score[l]))])) };
}

// ---------- メモリ・起動、検証コスト ----------

/** cold_start.txt から、n=300000 の 3 回（RSS KB・秒）と、n=1000 の起動〜終了の秒 */
export function parseCold(text) {
  const out = {};
  for (const line of text.split('\n')) {
    const m = line.match(/^(rust|kotlin|scala)\s+n=300000:\s+(.*?)\s*;\s*n=1000:\s+([\d.]+)s\s+(\d+)KB/);
    if (!m) continue;
    const runs = [...m[2].matchAll(/([\d.]+)s (\d+)KB/g)].map((x) => ({ seconds: Number(x[1]), rssKB: Number(x[2]) }));
    out[m[1]] = { runs, rssKB: median(runs.map((r) => r.rssKB)), seconds: median(runs.map((r) => r.seconds)), startSeconds: Number(m[3]) };
  }
  for (const l of LANGS) if (!out[l] || out[l].runs.length !== 3) throw new Error(`cold_start.txt の ${l} の行が読めません`);
  return out;
}

function memoryScores(cold) {
  const bestRss = Math.min(...LANGS.map((l) => cold[l].rssKB));
  const bestStart = Math.min(...LANGS.map((l) => cold[l].startSeconds));
  return Object.fromEntries(
    LANGS.map((l) => {
      const rss = ratioScore(cold[l].rssKB, bestRss);
      const start = ratioScore(cold[l].startSeconds, bestStart);
      return [l, { rssKB: cold[l].rssKB, startSeconds: cold[l].startSeconds, rss, start, score: (rss + start) / 2 }];
    }),
  );
}

function verifyScores(ci) {
  const med = Object.fromEntries(LANGS.map((l) => [l, median(ci[l])]));
  const best = Math.min(...Object.values(med));
  return { median: med, score: Object.fromEntries(LANGS.map((l) => [l, ratioScore(med[l], best)])) };
}

// ---------- 記述量、並行安全性、ツールの成熟 ----------

export const sizeScore = (ratio) => Math.max(1, 5 - 4 * (ratio - 1));

export function concurrencyScore(c) {
  return (c.dataRacePrevented ? 2 : 0) + (c.implementationSearch ? 2 : 0) + (c.designModelChecked ? 1 : 0);
}

export const maturityScore = (m) => Math.max(1, 5 - m.pre1CoreTools.length - 0.5 * m.workarounds.length);

// ---------- 全体 ----------

export const AXES = [
  ['guarantee', '保証の強さ'],
  ['perf', '実行性能'],
  ['memory', 'メモリ・起動'],
  ['verify', '検証コスト'],
  ['size', '記述量'],
  ['concurrency', '並行安全性'],
  ['maturity', '成熟・導入'],
];

export function compute({ times, cold, ci, guarantees, loc, input }) {
  const perf = perfScores(times, false);
  const perfRef = perfScores(times, true);
  const memory = memoryScores(cold);
  const verify = verifyScores(ci);
  const bestLoc = Math.min(...LANGS.map((l) => loc[l].code));
  const size = Object.fromEntries(LANGS.map((l) => [l, { code: loc[l].code, ratio: loc[l].code / bestLoc, score: sizeScore(loc[l].code / bestLoc) }]));
  const axes = {};
  const axesRef = {};
  for (const l of LANGS) {
    axes[l] = {
      guarantee: guarantees.score[l],
      perf: perf.score[l],
      memory: memory[l].score,
      verify: verify.score[l],
      size: size[l].score,
      concurrency: concurrencyScore(input.concurrency[l]),
      maturity: maturityScore(input.maturity[l]),
    };
    axesRef[l] = { ...axes[l], perf: perfRef.score[l] };
  }
  const round = (o) => Object.fromEntries(Object.entries(o).map(([l, a]) => [l, Object.fromEntries(Object.entries(a).map(([k, v]) => [k, round2(v)]))]));
  const half = (o) => Object.fromEntries(Object.entries(o).map(([l, a]) => [l, Object.fromEntries(Object.entries(a).map(([k, v]) => [k, round05(v)]))]));
  return { perf, perfRef, memory, verify, size, loc, axes: round(axes), axesRef: round(axesRef), axesHalf: half(axes), axesRefHalf: half(axesRef) };
}

export function readInputs() {
  const readJson = (dir, f) => JSON.parse(fs.readFileSync(path.join(dir, f), 'utf8'));
  return {
    times: loadTimes(),
    cold: parseCold(fs.readFileSync(path.join(RAW, 'cold_start.txt'), 'utf8')),
    ci: readJson(RAW, 'ci_durations.json'),
    guarantees: readJson(RESULTS, 'guarantees.json'),
    loc: countAll(),
    input: readJson(RESULTS, 'scores_input.json'),
  };
}

// ---------- 出力 ----------

const fmt = (x) => (x >= 100 ? Math.round(x).toLocaleString('en-US') : x >= 10 ? x.toFixed(1) : x.toFixed(2));

/** Mermaid の radar-beta。3 つの曲線を見分けられるよう、色を指定する */
export function renderRadar(axes, title) {
  const lines = [
    '```mermaid',
    '%%{init: {"themeVariables": {"cScale0": "#c0392b", "cScale1": "#2471a3", "cScale2": "#27ae60"}, "radar": {"curveTension": 0}}}%%',
    'radar-beta',
    `  title ${title}`,
    '  axis ' + AXES.map(([k, n]) => `${k}["${n}"]`).join(', '),
  ];
  for (const l of LANGS) lines.push(`  curve ${l}["${NAME[l]}"]{${AXES.map(([k]) => axes[l][k].toFixed(1)).join(', ')}}`);
  lines.push('  max 5', '  min 0', '  ticks 5', '  graticule polygon', '```');
  return lines.join('\n') + '\n';
}

export function renderAxes(r) {
  const out = ['| 軸 | Scala | Kotlin | Rust |', '| :-- | ---: | ---: | ---: |'];
  for (const [k, n] of AXES) out.push(`| ${n} | ${LANGS.map((l) => `**${r.axesHalf[l][k].toFixed(1)}**（${r.axes[l][k].toFixed(2)}）`).join(' | ')} |`);
  out.push(`| 合計（35 点満点。参考） | ${LANGS.map((l) => AXES.reduce((a, [k]) => a + r.axesHalf[l][k], 0).toFixed(1)).join(' | ')} |`);
  out.push('', '太字が、採点式の 0.5 点刻みに丸めた点（レーダーチャートの値）。かっこの中が、丸める前の値です。', '', '参考値（Scala の `ensuring` を外し、Rust の clone を除いた実行性能）：', '', '| | Scala | Kotlin | Rust |', '| :-- | ---: | ---: | ---: |');
  out.push(`| 実行性能（採点値） | ${LANGS.map((l) => `${r.axesHalf[l].perf.toFixed(1)}（${r.axes[l].perf.toFixed(2)}）`).join(' | ')} |`);
  out.push(`| 実行性能（参考値） | ${LANGS.map((l) => `${r.axesRefHalf[l].perf.toFixed(1)}（${r.axesRef[l].perf.toFixed(2)}）`).join(' | ')} |`);
  return out.join('\n') + '\n';
}

export function renderPerf(r) {
  const out = ['| ワークロード | Scala | Kotlin | Rust | 点（Scala / Kotlin / Rust） |', '| :-- | ---: | ---: | ---: | :-- |'];
  for (const row of r.perf.rows) out.push(`| ${row.label} | ${LANGS.map((l) => fmt(row.value[l])).join(' | ')} | ${LANGS.map((l) => row.score[l].toFixed(2)).join(' / ')} |`);
  out.push(`| **実行性能（幾何平均）** | | | | **${LANGS.map((l) => r.perf.score[l].toFixed(2)).join(' / ')}** |`);
  return out.join('\n') + '\n';
}

export function renderMemory(r) {
  const out = ['| 言語 | ピーク RSS（MB、中央値） | 起動〜終了（n=1,000、秒） | 点（メモリ / 起動 / 平均） |', '| :-- | ---: | ---: | :-- |'];
  for (const l of LANGS) {
    const m = r.memory[l];
    out.push(`| ${NAME[l]} | ${(m.rssKB / 1024).toFixed(0)} | ${m.startSeconds} | ${m.rss.toFixed(2)} / ${m.start.toFixed(2)} / ${m.score.toFixed(2)} |`);
  }
  return out.join('\n') + '\n';
}

export function renderSize(r) {
  const out = ['| 言語 | 本体の行数（注釈を含む） | うち注釈の行 | 注釈を除く行 | 証明する性質の定義（別ファイル） | 証明まで含めた総量 | 比率 | 点 |', '| :-- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |'];
  for (const l of LANGS) {
    const x = r.loc[l];
    out.push(`| ${NAME[l]} | ${x.code} | ${x.annotation} | ${x.executable} | ${x.proofFiles} | ${x.code + x.proofFiles} | ${r.size[l].ratio.toFixed(2)} | ${r.size[l].score.toFixed(2)} |`);
  }
  return out.join('\n') + '\n';
}

export function renderVerify(r, ci) {
  const out = ['| 言語 | CI の秒数（成功 8 回の中央値） | 範囲 | 点 |', '| :-- | ---: | :-- | ---: |'];
  for (const l of LANGS) out.push(`| ${NAME[l]} | ${fmt(r.verify.median[l])} | ${Math.min(...ci[l])}〜${Math.max(...ci[l])} | ${r.verify.score[l].toFixed(2)} |`);
  return out.join('\n') + '\n';
}

/** 全規模の表（第 5 章）。値がないところは「—」 */
export function renderWorkloadTables(times) {
  const cell = (v) => (v === undefined ? '—' : fmt(v));
  const table = (header, rows) => [header[0], header[1], ...rows].join('\n') + '\n';
  const w1 = [10, 1000, 10000, 100000].map((n) => `| ${n.toLocaleString('en-US')} | ${[times.scala[`allocate/${n}`], times.scala[`allocateNoEnsuring/${n}`], times.kotlin[`allocate/${n}`], times.rust[`W1_allocate/n=${n}`], times.rust[`W1_allocate_no_clone/n=${n}`]].map(cell).join(' | ')} |`);
  const w2 = [1000, 30000, 300000].map((n) => `| ${n.toLocaleString('en-US')} | ${[times.scala[`orders/${n}`], times.kotlin[`orders/${n}`], times.rust[`W2_orders/n=${n}`]].map(cell).join(' | ')} |`);
  const w4 = ['100_10000', '1000_10000'].map((n) => `| ${n.split('_').map(Number).map((x) => x.toLocaleString('en-US')).join(' ロット・')} イベント | ${[times.scala[`replay/${n}`], times.kotlin[`replay/${n}`], times.rust[`W4_replay/n=${n}`]].map(cell).join(' | ')} |`);
  const w5 = [1, 4, 16].map((n) => `| ${n} | ${[times.scala[`locked/${n}`], times.kotlin[`locked/${n}`], times.rust[`W5_locked/t=${n}`]].map(cell).join(' | ')} |`);
  return {
    'perf_w1.md': table(['| ロット数 | Scala（公開コード） | Scala（`ensuring` なし・参考） | Kotlin | Rust（clone あり） | Rust（clone なし・参考） |', '| ---: | ---: | ---: | ---: | ---: | ---: |'], w1),
    'perf_w2.md': table(['| 注文の件数 | Scala | Kotlin | Rust |', '| ---: | ---: | ---: | ---: |'], w2),
    'perf_w4.md': table(['| 規模 | Scala | Kotlin | Rust |', '| :-- | ---: | ---: | ---: |'], w4),
    'perf_w5.md': table(['| スレッド数 | Scala | Kotlin | Rust |', '| ---: | ---: | ---: | ---: |'], w5),
  };
}

export function renderAll(inputs) {
  const r = compute(inputs);
  const files = {
    'scores.json': JSON.stringify({ axes: r.axes, axesRef: r.axesRef, axesHalf: r.axesHalf, axesRefHalf: r.axesRefHalf }, null, 2) + '\n',
    'scores_axes.md': renderAxes(r),
    'scores_perf.md': renderPerf(r),
    'scores_memory.md': renderMemory(r),
    'scores_size.md': renderSize(r),
    'scores_verify.md': renderVerify(r, inputs.ci),
    ...renderWorkloadTables(inputs.times),
    'radar.md': renderRadar(r.axesHalf, '三言語の評価（5 点満点）'),
    'radar_ref.md': renderRadar(r.axesRefHalf, '参考値の評価（ensuring なし・clone なし）'),
  };
  return { r, files };
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const { r, files } = renderAll(readInputs());
  for (const [name, text] of Object.entries(files)) fs.writeFileSync(path.join(RESULTS, name), text);
  console.log(JSON.stringify(r.axes));
}
