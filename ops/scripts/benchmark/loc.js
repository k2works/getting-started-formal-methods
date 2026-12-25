/**
 * 三言語比較編 第 6 章：本体コードの行数（空行・コメントを除く）を、実ファイルから数える。
 * 数える範囲（採点式の「記述量」）：
 *   Scala … apps/bouquet/domain/src/main（`*Properties.scala` は、証明する性質の定義なので、別に数える）
 *   Kotlin … apps/bouquet-kotlin/domain/src/main（証明は別モジュール domain-proofs。別に数える）
 *   Rust … apps/bouquet-rust/domain/src（`#[cfg(test)]`・`#[cfg(kani)]` のブロックは除く。Verus の仕様・証明は同じファイルにあるので含む）
 * 注釈の行（require・ensuring・requires・ensures・spec・proof など）は、本体に含めたうえで、内訳として数える。
 */
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', '..', '..');

export const TARGETS = {
  scala: { dir: 'apps/bouquet/domain/src/main', ext: '.scala', proofFile: (f) => /Properties\.scala$/.test(f) },
  kotlin: { dir: 'apps/bouquet-kotlin/domain/src/main', ext: '.kt', proofFile: () => false, proofDir: 'apps/bouquet-kotlin/domain-proofs/src' },
  rust: { dir: 'apps/bouquet-rust/domain/src', ext: '.rs', proofFile: () => false },
};

/** 注釈（仕様・証明のための記述）とみなす行 */
export const ANNOTATION = {
  scala: /\b(ensuring|require|decreases|holds|assert|assume|check)\b/,
  kotlin: /\b(require|check)\(/,
  rust: /\b(requires|ensures|decreases|invariant|spec fn|proof fn|proof \{|assert|assume|reveal|open spec|closed spec|type_invariant)\b|#\[verifier/,
};

function walk(dir, ext) {
  return fs.readdirSync(dir, { withFileTypes: true }).flatMap((e) => {
    const p = path.join(dir, e.name);
    return e.isDirectory() ? walk(p, ext) : p.endsWith(ext) ? [p] : [];
  });
}

const isComment = (t) => t === '' || /^(\/\/|\/\*|\*|\*\/)/.test(t);

/** Rust の `#[cfg(test)]`・`#[cfg(kani)]` の直後のブロックを、波括弧の対応で取り除く */
export function stripRustTestBlocks(source) {
  const lines = source.split('\n');
  const out = [];
  for (let i = 0; i < lines.length; i++) {
    if (/^\s*#\[cfg\((test|kani)\)\]/.test(lines[i])) {
      let depth = 0;
      let started = false;
      for (i = i + 1; i < lines.length; i++) {
        for (const ch of lines[i]) {
          if (ch === '{') {
            depth++;
            started = true;
          } else if (ch === '}') depth--;
        }
        if (started && depth === 0) break;
      }
      continue;
    }
    out.push(lines[i]);
  }
  return out.join('\n');
}

/**
 * Rust（Verus）の、注釈の行：`proof fn`・`spec fn`・`proof {` のブロックの中と、`requires`・`ensures`・`decreases` の節
 * （本体の `{` だけの行まで）。ほかは、1 行の記述（`assert`・`#[verifier` など）を ANNOTATION で見つける。
 */
export function rustAnnotationLines(lines) {
  const marked = new Set();
  for (let i = 0; i < lines.length; i++) {
    const t = lines[i].trim();
    if (/\b(proof fn|spec fn)\b|^proof \{|^\s*proof \{/.test(lines[i]) && !/^(\/\/)/.test(t)) {
      let depth = 0;
      let started = false;
      for (let j = i; j < lines.length; j++) {
        marked.add(j);
        for (const ch of lines[j]) {
          if (ch === '{') {
            depth++;
            started = true;
          } else if (ch === '}') depth--;
        }
        if (started && depth === 0) {
          i = j;
          break;
        }
        if (!started && /;\s*$/.test(lines[j])) {
          i = j;
          break;
        }
      }
    } else if (/^(requires|ensures|decreases)\b/.test(t)) {
      for (let j = i; j < lines.length && lines[j].trim() !== '{'; j++) marked.add(j);
    }
  }
  return marked;
}

export function countSource(source, lang) {
  const text = lang === 'rust' ? stripRustTestBlocks(source) : source;
  const lines = text.split('\n');
  const marked = lang === 'rust' ? rustAnnotationLines(lines) : new Set();
  let code = 0;
  let annotation = 0;
  lines.forEach((raw, i) => {
    const t = raw.trim();
    if (isComment(t) || /^\/\/ article:(begin|end)/.test(t)) return;
    code++;
    if (marked.has(i) || ANNOTATION[lang].test(t)) annotation++;
  });
  return { code, annotation };
}

export function countAll(root = ROOT) {
  const result = {};
  for (const [lang, t] of Object.entries(TARGETS)) {
    let code = 0;
    let annotation = 0;
    let proofFiles = 0;
    for (const f of walk(path.join(root, t.dir), t.ext)) {
      const c = countSource(fs.readFileSync(f, 'utf8'), lang);
      if (t.proofFile(f)) proofFiles += c.code;
      else {
        code += c.code;
        annotation += c.annotation;
      }
    }
    if (t.proofDir) {
      for (const f of walk(path.join(root, t.proofDir), t.ext)) proofFiles += countSource(fs.readFileSync(f, 'utf8'), lang).code;
    }
    result[lang] = { code, annotation, executable: code - annotation, proofFiles };
  }
  return result;
}
