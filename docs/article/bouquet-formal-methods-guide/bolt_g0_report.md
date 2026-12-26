# Bolt G0 終了報告：共通編と検査の拡張

計画：[guide_plan.md](https://claude.ai/code)（プロジェクトの共有フォルダ。2026-12-26 に本人が「OK」で承認）

## 実施したこと

- `article:check`・`article:record`・`article:verify-log` を `--series=guide` に対応させた。ガイドの件数は、ログではなく、Scala・Kotlin・Rust・Souther の記録ファイル 4 件から集める（`buildGuideRecord`）。元の記録が変わると、ガイドの記録が古くなり検査が落ちる
- 入口 index.md（言語の選び方の表、比較編の採点の引用、連載で記録された件数、共通の導入の進め方）を、テンプレートから生成した
- 記事目次・mkdocs・CI（bouquet-article.yml）に追加した

## 検査

- `node --test ops/scripts/article/*.test.js`：70 件成功（ガイド用に 5 件追加）
- `gulp article:check`：6 連載（bouquet・kotlin・rust・souther・compare・guide）すべて OK

## 保証されないこと・持ち越し

- 言語別の 4 本（scala・kotlin・rust・souther）は未着手。index.md の表は「準備中」
- index.md の「向く場面」「前提とする知識」の列は、連載の本文から要約した定性的な記述で、機械検査の対象ではない（G-C の全体レビューで読み直す）
- 4 連載のうち、いまの環境で実行して確かめたのは記事検査と node のテストだけ。Stainless・bmc4j・Verus・Souther の実行は G-A 以降で、できる範囲を確かめる
