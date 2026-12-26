import fs from 'node:fs';
import path from 'node:path';
import { renderTemplate, hashSources, checkRecord, checkReport, checkLinks, checkIdCoverage } from './lib.js';
import { resolveSeries } from './series.js';

// ============================================
// 設定（連載ごとの設定は series.js。`--series=<名前>` か ARTICLE_SERIES で選ぶ。指定がなければ Scala 版）
// ============================================

const readFile = (p) => fs.readFileSync(p, 'utf8');

function listFiles(dir, ext) {
  return fs
    .readdirSync(dir, { withFileTypes: true })
    .flatMap((e) => {
      // TLC が実行の途中で作る一時ファイル（反例の trace と状態の保存先）と、ビルドの生成物は、実装ではないので数えない
      if (/_TTrace_|^states$|^build$|^\.gradle$|^target$/.test(e.name)) return [];
      const full = path.join(dir, e.name);
      return e.isDirectory() ? listFiles(full, ext) : full.endsWith(ext) ? [full] : [];
    })
    .sort();
}

/** 選んだ連載の設定と、それを使う関数群。タスクの実行時に作る（引数を読むため） */
function context() {
  const series = resolveSeries(process.argv, process.env);
  const articleDir = process.env.ARTICLE_DIR || series.articleDir;
  const templateDir = path.join(articleDir, '_templates');
  const savedTests = path.join(articleDir, 'results');
  const sourceHash = () =>
    hashSources(
      [
        ...series.sourceDirs.flatMap(({ dir, exts }) => exts.flatMap((ext) => listFiles(dir, ext))),
        ...(series.sourceFiles ?? []),
      ],
      readFile,
    );
  const loadRecord = () => JSON.parse(readFile(series.recordFile));
  /** テンプレートごとの、生成先のパスと内容 */
  const renderAll = () => {
    const record = loadRecord();
    return listFiles(templateDir, '.md.tmpl').map((tmpl) => ({
      out: path.join(articleDir, path.basename(tmpl, '.tmpl')),
      content: renderTemplate(readFile(tmpl), { readFile, record }),
    }));
  };
  /** `--sbt-log=` や `--gradle-log=` で渡されたログ。なければ null */
  const logArg = () => {
    const arg = series.logOption && process.argv.find((a) => a.startsWith(series.logOption));
    return arg ? arg.slice(series.logOption.length) : null;
  };
  return { series, articleDir, savedTests, sourceHash, loadRecord, renderAll, logArg };
}

export default function (gulp) {
  gulp.task('article:build', (done) => {
    for (const { out, content } of context().renderAll()) {
      fs.writeFileSync(out, content);
      console.log(`生成: ${out}`);
    }
    done();
  });

  gulp.task('article:check', (done) => {
    const { series, articleDir, savedTests, sourceHash, loadRecord, renderAll } = context();
    const problems = [];
    const record = loadRecord();
    problems.push(...checkRecord(record, sourceHash()));
    problems.push(...series.checkRecord(record));
    if (series.reportFile) {
      problems.push(...checkReport(readFile(series.reportFile)).map((p) => `検証報告書: ${p}`));
    }
    for (const name of series.linkChecked) {
      const file = path.join(articleDir, name);
      if (fs.existsSync(file)) {
        problems.push(...checkLinks(readFile(file), articleDir.split(path.sep).join('/'), (p) => fs.existsSync(p)).map((p) => `${name}: ${p}`));
      }
    }
    if (fs.existsSync(savedTests)) {
      for (const f of fs.readdirSync(savedTests).filter((n) => /^ch\d+_tests\.txt$/.test(n))) {
        problems.push(...series.checkSavedTests(readFile(path.join(savedTests, f))).map((p) => `results/${f}: ${p}`));
      }
    }
    if (series.requiredIds) {
      const { reportChapter, ids } = series.requiredIds;
      const reportPath = path.join(articleDir, reportChapter);
      if (fs.existsSync(reportPath)) {
        const others = series.linkChecked.filter((n) => /^chapter-\d+\.md$/.test(n) && n !== reportChapter)
          .map((n) => path.join(articleDir, n)).filter((f) => fs.existsSync(f)).map((f) => readFile(f));
        problems.push(...checkIdCoverage(readFile(reportPath), others, ids).map((p) => `${reportChapter}: ${p}`));
      }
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

  // CI のビルドログが、記録ファイルの件数と一致するかを検査する
  gulp.task('article:verify-log', (done) => {
    const { series, loadRecord, logArg } = context();
    const log = logArg();
    if (!log && !series.buildRecord) {
      done(new Error(`${series.logOption}<ビルドのログ> を指定してください`));
      return;
    }
    const problems = series.verifyLog(loadRecord(), log ? readFile(log) : null);
    if (problems.length > 0) {
      problems.forEach((p) => console.error(`NG: ${p}`));
      done(new Error('記録ファイルが実測とずれています。`gulp article:record` で更新して、記事を再生成してください'));
      return;
    }
    console.log('OK: ログの件数は記録ファイルと一致しています');
    done();
  });

  // 例: sbt ... domain/compile domainTest/test > /tmp/run.log && gulp article:record --sbt-log=/tmp/run.log
  //     gradle ... > /tmp/run.log && gulp article:record --series=kotlin --gradle-log=/tmp/run.log
  gulp.task('article:record', (done) => {
    const { series, sourceHash, logArg } = context();
    const log = logArg();
    if (!log && !series.buildRecord) {
      done(new Error(`${series.logOption}<ビルドのログ> を指定してください`));
      return;
    }
    const record = {
      recordedAt: new Date().toISOString(),
      sourceHash: sourceHash(),
      ...(series.buildRecord ? series.buildRecord() : series.parseLog(readFile(log))),
    };
    fs.mkdirSync(path.dirname(series.recordFile), { recursive: true });
    fs.writeFileSync(series.recordFile, `${JSON.stringify(record, null, 2)}\n`);
    console.log(`記録: ${series.recordFile}`);
    done();
  });
}
