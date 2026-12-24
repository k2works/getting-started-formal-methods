---
type: Plan
title: "Bolt R-A 計画 — 骨組み・序・第 1 章（Rust 版ウォーキングスケルトン）"
description: "Rust 版連載の仕組みを第 1 章で通しきる計画案。承認待ち。Verus の入手方法の提案を含む"
tags: [article, bouquet-formal-methods-rust, plan]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T01:20:00Z }
---

# Bolt R-A 計画（案・承認待ち）

状態: 草案。R0（[報告](bolt_r0_report.md)）の結果を受けて書いた。**k2works の承認前は実装に入らない**。Scala 版の [Bolt A 計画](../bouquet-formal-methods/bolt_a_plan.md)と同じ型。

## 目的と完了条件

| 完了条件 | 確かめ方 |
| :-- | :-- |
| テンプレートから記事が生成され、コードは Rust 実装の原文から差し込まれる | `article:build` で `chapter-01.md` ができ、手編集がない |
| 転記コード・出力・件数が実装と一致する | `article:check` が緑。転記を 1 文字壊すと赤（Red を確認） |
| 第 1 章の「予想の答え合わせ」が実行できる | `cargo test` / `cargo kani` / `verus` の出力が記事の出力と一致 |
| サイトのビルドが警告なし | `mkdocs:build` を実際に実行 |
| CI で記事検査が回る | PR のチェックが緑。壊すと赤 |
| 第 1 章を写経できる | 承認ゲートで k2works が手順をたどる |

## 範囲（Unit）

| Unit | 成果物 | 置き場所 |
| :-- | :-- | :-- |
| 実装 | `apps/bouquet-rust` の `Day`・`DeliveryDate`・`ShipDate`・`ship_date`（R0 の例を整える。`checked_sub` ではなく、前提条件を型か Verus の `requires` のどちらで持つかを第 1 章の見せ場にする） | `apps/bouquet-rust/domain` |
| 差し込みビルド・検査の Rust 対応 | `ARTICLE_DIR`・`SOURCE_DIRS`（`.rs`）・記録ファイルを設定で切り替える。`// article:begin 名前` は Rust でも同じ書式で使える | `ops/scripts/article/`（既存を編集。新規スクリプトは作らない） |
| 雛形・序・第 1 章 | `index.md`、`chapter-00.md`、`chapter-01.md`（テンプレートから生成） | `docs/article/bouquet-formal-methods-rust/` |
| つなぎ | `mkdocs.yml` のナビ、`docs/article/index.md` のリンク、CI | 既存ファイルの編集 |

## Verus の入手方法の提案（承認してほしい）

R0 で、配布バイナリ（GitHub Releases）はこの環境のプロキシで 403 だった。ソース zip のビルドは通った（約 7.5 分、`git init` が必要、Z3 は PyPI から）。選択肢:

| 案 | 内容 | 長所 | 短所 |
| :-- | :-- | :-- | :-- |
| **A（推奨）** | 手順書 `scripts` 相当を付録 A に書き、`ops/scripts/` に**既存タスクの追加として**「Verus のビルド（commit 固定のソース zip + `git init` + PyPI の Z3 4.16.0）」を入れる。読者は GitHub Releases が使えるなら配布バイナリでよいと注記 | 再現手順が 1 本。CI でもキャッシュできる | ビルドが 7〜8 分。commit の固定方法は R-A のステップ 1 で確定（zip の URL に commit を使えるかは**未確認**） |
| B | crates.io の `cargo-verus`・`vstd`（版が日付つきで公開されている）を使う | 版の固定が楽 | `cargo-verus` で本体が入るかは**未確認**。ステップ 1 で試す |
| C | 本文は配布バイナリ前提にし、この環境の事情は付録 A だけに書く | 本文が軽い | CI で動かせず、記事と実行結果の突き合わせができない |

提案: まず B をステップ 1 で試し（数分）、動かなければ A。C は採らない（CI の突き合わせを失うため）。

## 設計の判断（承認してほしい）

1. **第 1 章の見せ場**: Scala 版は `BigInt` だったので INV-02 は素直に通った。Rust 版は `i64::MIN` が最初の壁。「予想する」で `i64::MIN` を問い、Verus（`requires`）・Kani（全域）・proptest（性質）の 3 つで、同じ穴が見える様子を見せる
2. **ツールの紹介は 3 つだけ**: 第 1 章に出すのは Verus・Kani・proptest。cargo-mutants は第 5 章、loom は第 8 章まで出さない（詰め込まない）
3. **実行結果は記録ファイルから**: Verus・Kani は検査のたびには走らせず、CI の出力を `results/bouquet-rust.json` に記録し、`article:check` が実装のハッシュと突き合わせる（Scala 版と同じ）
4. **cargo-mutants の `#[cfg(kani)]` 問題**: `#[mutants::skip]` を証明関数に付ける。R-A では第 1 章の範囲外だが、設定は先に入れる

## ステップ計画

| # | ステップ | 結果 | 承認ゲート |
| :-- | :-- | :-- | :-- |
| 0 | R0 の値を再実測し、記録ファイルの形を決める | 実測値の一覧 | |
| 1 | Verus の入手方法の確定（B を試し、だめなら A） | 手順と所要時間 | 入手方法 |
| 2 | 実装を整える（Red → Green。まず `i64::MIN` のテストが落ちる版から） | `cargo test`・`cargo kani`・`verus` 緑 | |
| 3 | 差し込みビルド・検査を Rust 対応（TDD。壊すと赤を確認） | `article:build`・`article:check` | |
| 4 | 雛形と序を書く | `index.md`・`chapter-00.md` | 内容 |
| 5 | 第 1 章を書く（予想の答えは書かない） | `chapter-01.md` | 内容 |
| 6 | 変異確認（`- 1` を `+ 1`・`- 2` に変える 2 件、`checked_sub` を外す 1 件） | 「壊してみる」小節 | |
| 7 | ナビ・目次・CI を足し、`mkdocs:build` を実行 | 警告なし | |
| 8 | ユーザー代表のレビュー（リポジトリを複製して写経） | 指摘一覧 | 承認ゲート |
| 9 | 終了報告 | `bolt_ra_report.md` | |

コミットは「実装」「スクリプト」「記事」「CI」に分ける。構造変更と動作変更を同じコミットに入れない。

## 仮定（暫定。承認時に直してください）

| ID | 仮定 | 理由 |
| :-- | :-- | :-- |
| P-1 | 第 1 章の題材は INV-02 だけ。値オブジェクトは第 2 章 | 1 章に新しい概念を詰め込まない |
| P-2 | 序 200〜300 行、第 1 章 600 行以内 | スキルの目安 |
| P-3 | 日本語（ですます調）、コード中の識別子は実装のまま | CLAUDE.md |
| P-4 | 読者の前提は Rust の基本（所有権・enum・`Result`）と cargo | 計画の方針 |
| P-5 | 図は PlantUML。第 1 章は日数モデルと検証の流れの 2 図 | 既存の運用 |
| P-6 | Node のテストは `node:test`。外部ライブラリは足さない | 既存の運用 |
| P-7 | Rust のコードは grokkingfp-excersice の `app/rust` の流儀に合わせる（計画で承認済み） | 規約 |

## リスク

| ID | リスク | 対応 |
| :-- | :-- | :-- |
| R-A1 | Verus の版が動く目標（main）で、記事の再現性が落ちる | ステップ 1 で版を固定し、記録に版を書く |
| R-A2 | CI で Verus のビルド（7〜8 分）と Kani が長い | キャッシュ。重い検証は、記録との突き合わせ方式 |
| R-A3 | スクリプトの Rust 対応が Scala 版の検査を壊す | 既存の 34 件のテストを先に回し、Scala 版の `article:check` も緑のままにする |
| R-A4 | `Day` を `i64` にすると、Scala 版（`BigInt`）と「同じ要求」でなくなる | 第 1 章で「前提条件が増えた」ことを明示し、報告書の要求 ID の行に書く |

## 承認してほしいこと

1. Verus の入手方法: 「B を試し、だめなら A」でよいか
2. 第 1 章の見せ場（`i64::MIN`）と、3 ツールだけの紹介でよいか
3. スクリプトは既存のものを設定化して使い、新規スクリプトは作らない方針でよいか
