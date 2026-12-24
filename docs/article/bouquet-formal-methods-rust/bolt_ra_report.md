---
type: Report
title: "Bolt R-A 終了報告（骨組み・序・第 1 章）"
description: "Rust 版連載のウォーキングスケルトン。承認ゲート待ち"
tags: [article, bouquet-formal-methods-rust, report]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T01:40:00Z }
---

# Bolt R-A 終了報告

[計画](bolt_ra_plan.md)（2026-12-24 承認）のステップ 0〜9 を実施した。承認ゲート（内容・写経）は k2works の確認待ち。

## 完了条件の確認

| 条件 | 結果 |
| :-- | :-- |
| テンプレートから記事が生成され、コードは実装の原文から差し込まれる | `gulp article:build --series=rust` で `chapter-00.md`・`chapter-01.md` を生成。手編集なし |
| 検査が緑で、壊すと赤 | `article:check --series=rust` 緑。node のテスト 49 件緑（Rust 用に 5 件追加。先に Red を確認してから実装） |
| 答え合わせが実行できる | 新しく複製した作業コピー（`/tmp` 内）で `cargo test`・`cargo kani`・固定版 Verus を実行し、`article:verify-log` が記録と一致 |
| サイトのビルドが警告なし | **未確認**。ローカルの mkdocs ビルドは、PlantUML の変換で終わらなかった。PR のチェック（既存の mkdocs ワークフロー）で確かめる |
| CI で記事検査が回る | `.github/workflows/bouquet-rust.yml` を追加。PR 21 で `rust`（Verus のビルド・Kani・テスト・記録との突き合わせ・記事検査）が緑。Scala 版の 2 ジョブも緑 |
| 写経できる | 筆者が別の作業コピーでたどった。k2works の確認は未 |

## 仮説と結果

| 仮説（計画） | 結果 |
| :-- | :-- |
| `cargo-verus`（crates.io）で Verus を入れられる | **外れ**。0.0.0 はプレースホルダー（インストールの案内を表示するだけ）。計画の案 B は使えない |
| ソース zip のビルドで版を固定できる | **修正**。zip には commit が残らない。**`git clone --depth 1 --branch <タグ>`** が使え、タグ `release/rolling/0.2026.12.23.ee52eac` で固定できる（`verus --version` が `0.2026.12.23.ee52eac` を表示）。`git init` も不要。ビルドは 7.5〜9.9 分 |
| `i64::MIN` が最初の壁になる | **当たり**。さらに、proptest は 50 回すべて見逃した（既定の 256 件）。Kani と Verus は見つけた。第 1 章の見せ場にした |

## 計画との差分

- 計画の「案 A（ソース zip）」ではなく、**タグ指定の git clone** にした（付録 A の素材）
- ステップ 3 は、Kotlin 版のスレッドが先に作った `--series` の仕組み（`series.js`）に Rust の設定を足す形にした。Kotlin 版のコミット 1 本（3191d48）が、この PR に入っている。Kotlin 側の PR が先にマージされれば、重複はなくなる
- cargo-mutants の `#[cfg(kani)]` 問題は、第 5 章まで先送り（第 1 章では cargo-mutants を使わない）
- Scala 版の `article:check`（`--series` なし）は緑のまま

## 学び（次の Bolt へ）

- 実行結果の保存（`results/*.txt`）は、時間の表示が実行ごとに変わる。記事には「時間は変わる」と書き、検査の対象にしない
- 例示テストの日付の数値（20812）を最初に間違えた（コメントの値と、テストの値がずれていた）。テストは通ってしまう。**暦との対応は、第 2 章以降で、検査か性質テストで確かめる**
- Verus は `fn main` が必要で、「2 verified」に `main` が含まれる。`--crate-type=lib` なら要らない。次の章で整理する
- mkdocs のローカルビルドが重い。CI 頼りにせず、ローカルで確かめる手段（Docker か、PlantUML の無効化）を決めたい

## 承認してほしいこと

1. 序・第 1 章の内容（[序](chapter-00.md)・[第 1 章](chapter-01.md)）
2. PR 21（R0 と R-A がこの PR に入っている）の CI が緑になったあと、マージしてよいか
3. 次は R-B（第 2〜3 章）の計画づくりに進んでよいか
