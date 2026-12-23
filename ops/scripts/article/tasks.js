import fs from 'node:fs';
import path from 'node:path';
import {
  renderTemplate,
  hashSources,
  checkRecord,
  parseSbtLog,
  verifyLog,
  checkReport,
  checkLinks,
  checkSavedTests,
} from './lib.js';

// ============================================
// 設定
// ============================================

/** 連載の置き場所 */
const ARTICLE_DIR = process.env.ARTICLE_DIR || path.join('docs', 'article', 'bouquet-formal-methods');

/** テンプレート（`*.md.tmpl`）の置き場所。生成物は ARTICLE_DIR の直下に `*.md` で出す */
const TEMPLATE_DIR = path.join(ARTICLE_DIR, '_templates');

/** CI の実行結果の記録。記事の数値はここからだけ取る */
const RECORD_FILE = path.join(ARTICLE_DIR, 'results', 'bouquet.json');

/** 記事の元になる実装・テストのディレクトリ。変わると記録は古くなる */
/** 記事が差し込む実装の置き場と、その拡張子（変わったら記録が古くなる） */
const SOURCE_DIRS = [
  { dir: path.join('apps', 'bouquet', 'domain', 'src'), exts: ['.scala'] },
  { dir: path.join('apps', 'bouquet', 'domain-test', 'src'), exts: ['.scala'] },
  { dir: path.join('apps', 'bouquet', 'application', 'src'), exts: ['.scala'] },
  { dir: path.join('apps', 'bouquet', 'verification'), exts: ['.tla', '.cfg', '.pml'] },
];

/** 検証報告書（第 10 章が説明する。要求 ID がそろい、「保証されないこと」が書かれていることを検査する） */
const REPORT_FILE = path.join('docs', 'development', 'bouquet', 'verification_report.md');

/** 記録（リンクの先が実在することを検査する）を持つ生成物 */
const LINK_CHECKED = [...Array.from({ length: 11 }, (_, i) => `chapter-${String(i).padStart(2, '0')}.md`), 'appendix-a.md', 'appendix-b.md', 'index.md'];

/** 保存したテストの出力（件数と、テスト名の行の数が一致するかを検査する） */
const SAVED_TEST_OUTPUTS = path.join(ARTICLE_DIR, 'results');

const readFile = (p) => fs.readFileSync(p, 'utf8');

function listFiles(dir, ext) {
  return fs
    .readdirSync(dir, { withFileTypes: true })
    .flatMap((e) => {
      // TLC が実行の途中で作る一時ファイル（反例の trace と状態の保存先）は、実装ではないので数えない
      if (/_TTrace_|^states$/.test(e.name)) return [];
      const full = path.join(dir, e.name);
      return e.isDirectory() ? listFiles(full, ext) : full.endsWith(ext) ? [full] : [];
    })
    .sort();
}

const sourceHash = () =>
  hashSources(
    SOURCE_DIRS.flatMap(({ dir, exts }) => exts.flatMap((ext) => listFiles(dir, ext))),
    readFile,
  );

const loadRecord = () => JSON.parse(readFile(RECORD_FILE));

/** テンプレートごとの、生成先のパスと内容 */
function renderAll() {
  const record = loadRecord();
  return listFiles(TEMPLATE_DIR, '.md.tmpl').map((tmpl) => ({
    out: path.join(ARTICLE_DIR, path.basename(tmpl, '.tmpl')),
    content: renderTemplate(readFile(tmpl), { readFile, record }),
  }));
}

export default function (gulp) {
  gulp.task('article:build', (done) => {
    for (const { out, content } of renderAll()) {
      fs.writeFileSync(out, content);
      console.log(`生成: ${out}`);
    }
    done();
  });

  gulp.task('article:check', (done) => {
    const problems = [];
    const record = loadRecord();
    problems.push(...checkRecord(record, sourceHash()));
    if (record.stainless.invalid !== 0 || record.stainless.unknown !== 0) {
      problems.push(`Stainless に invalid または unknown があります: ${JSON.stringify(record.stainless)}`);
    }
    if (record.tests.failed !== 0) problems.push(`失敗したテストが ${record.tests.failed} 件あります`);
    if (record.application && record.application.failed !== 0) {
      problems.push(`application の失敗したテストが ${record.application.failed} 件あります`);
    }
    problems.push(...checkReport(readFile(REPORT_FILE)).map((p) => `検証報告書: ${p}`));
    for (const name of LINK_CHECKED) {
      const file = path.join(ARTICLE_DIR, name);
      if (fs.existsSync(file)) {
        problems.push(...checkLinks(readFile(file), ARTICLE_DIR.split(path.sep).join('/'), (p) => fs.existsSync(p)).map((p) => `${name}: ${p}`));
      }
    }
    for (const f of fs.readdirSync(SAVED_TEST_OUTPUTS).filter((n) => /^ch\d+_tests\.txt$/.test(n))) {
      problems.push(...checkSavedTests(readFile(path.join(SAVED_TEST_OUTPUTS, f))).map((p) => `results/${f}: ${p}`));
    }
    for (const { out, content } of renderAll()) {
      if (!fs.existsSync(out) || readFile(out) !== content) {
        problems.push(`${out} が、テンプレートと実装から生成した内容と違います（手で編集したか、実装が変わりました）。\`gulp article:build\` で再生成してください`);
      }
    }
    if (problems.length > 0) {
      problems.forEach((p) => console.error(`NG: ${p}`));
      done(new Error(`記事の検査に失敗しました（${problems.length} 件）`));
      return;
    }
    console.log('OK: 記事の検査に成功しました');
    done();
  });

  // CI の sbt のログが、記録ファイルの件数と一致するかを検査する
  gulp.task('article:verify-log', (done) => {
    const arg = process.argv.find((a) => a.startsWith('--sbt-log='));
    if (!arg) {
      done(new Error('--sbt-log=<sbt のログ> を指定してください'));
      return;
    }
    const problems = verifyLog(loadRecord(), readFile(arg.slice('--sbt-log='.length)));
    if (problems.length > 0) {
      problems.forEach((p) => console.error(`NG: ${p}`));
      done(new Error('記録ファイルが実測とずれています。`gulp article:record` で更新して、記事を再生成してください'));
      return;
    }
    console.log('OK: ログの件数は記録ファイルと一致しています');
    done();
  });

  // 例: sbt ... domain/compile domainTest/test > /tmp/run.log && gulp article:record --sbt-log=/tmp/run.log
  gulp.task('article:record', (done) => {
    const arg = process.argv.find((a) => a.startsWith('--sbt-log='));
    if (!arg) {
      done(new Error('--sbt-log=<sbt のログ> を指定してください'));
      return;
    }
    const parsed = parseSbtLog(readFile(arg.slice('--sbt-log='.length)));
    const record = {
      recordedAt: new Date().toISOString(),
      sourceHash: sourceHash(),
      ...parsed,
    };
    fs.mkdirSync(path.dirname(RECORD_FILE), { recursive: true });
    fs.writeFileSync(RECORD_FILE, `${JSON.stringify(record, null, 2)}\n`);
    console.log(`記録: ${RECORD_FILE}`);
    done();
  });
}
