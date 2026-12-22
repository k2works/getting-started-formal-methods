'use strict';

import path from 'path';
import fs from 'fs';
import { execSync } from 'child_process';

// ============================================
// 設定
// ============================================

/** Stainless のバージョン（ADR 0001 で固定。変えるときは build.sbt の Scala も揃える） */
const STAINLESS_VERSION = process.env.STAINLESS_VERSION || 'v0.11.5';

/** sbt-stainless の配布物（GitHub のリリース） */
const STAINLESS_ZIP_URL = `https://github.com/epfl-lara/stainless/releases/download/${STAINLESS_VERSION}/sbt-stainless.zip`;

/** sbt プロジェクトのルート */
const SBT_PROJECT_DIR = process.env.BOUQUET_DIR || path.join('apps', 'bouquet');

/** 取得済みかどうかの目印 */
const MARKER = path.join(SBT_PROJECT_DIR, 'project', 'lib', 'sbt-stainless.jar');

/**
 * sbt-stainless.zip を取得し、sbt プロジェクトのルートに展開する。
 * 展開すると project/lib/sbt-stainless.jar と stainless/（ローカル Maven リポジトリ）ができる。
 * @param {boolean} force 取得済みでも取り直す
 */
function setupStainless(force) {
  if (!force && fs.existsSync(MARKER)) {
    console.log(`sbt-stainless は取得済みです: ${MARKER}`);
    return;
  }
  const zip = path.join(SBT_PROJECT_DIR, 'sbt-stainless.zip');
  console.log(`取得: ${STAINLESS_ZIP_URL}`);
  execSync(`curl -fsSL -o "${zip}" "${STAINLESS_ZIP_URL}"`, { stdio: 'inherit' });
  execSync(`unzip -q -o "${zip}" -d "${SBT_PROJECT_DIR}"`, { stdio: 'inherit' });
  fs.rmSync(zip);
  console.log(`展開しました: ${MARKER}`);
}

/**
 * sbt を sbt プロジェクトのルートで実行する
 * @param {string} commands sbt のコマンド
 */
function sbt(commands) {
  execSync(`sbt -batch ${commands}`, { cwd: SBT_PROJECT_DIR, stdio: 'inherit' });
}

/**
 * Stainless・sbt 関連の Gulp タスクを登録する
 * @param {import('gulp').Gulp} gulp
 */
export default function stainlessTasks(gulp) {
  gulp.task('stainless:setup', (done) => {
    setupStainless(process.env.FORCE === '1');
    done();
  });

  // compile で Stainless の検証も走る（検証が通らなければ失敗する）
  gulp.task('bouquet:verify', gulp.series('stainless:setup', (done) => {
    sbt('compile');
    done();
  }));

  gulp.task('bouquet:test', gulp.series('stainless:setup', (done) => {
    sbt('test');
    done();
  }));

  gulp.task('bouquet:fmt-check', gulp.series('stainless:setup', (done) => {
    sbt('scalafmtCheckAll scalafmtSbtCheck');
    done();
  }));

  gulp.task('bouquet:ci', gulp.series('stainless:setup', (done) => {
    // compile・test と同じ範囲を、projects を明示して順に実行する。
    // 順序が決まるので、ログの最初の Stainless の要約とテストの要約が domain・domainTest のものになる（記事の検査が読む）
    sbt('scalafmtCheckAll scalafmtSbtCheck domain/compile domainTest/test application/test');
    done();
  }));
}
