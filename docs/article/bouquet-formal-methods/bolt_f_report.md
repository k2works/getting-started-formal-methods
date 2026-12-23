---
type: Report
title: "Bolt F 終了報告（全体レビューで未対応だった、テスト・スクリプトの追加）"
description: "高 5・6・7 のうち、スクリプトとテストで直した範囲と、残したもの。承認ゲート待ち"
tags: [article, bouquet-formal-methods, report]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-23T05:00:00Z }
sources:
  - resource: bolt_f_plan.md
  - resource: ../../review/bouquet/article_review_2026-12-23.md
---

# Bolt F 終了報告

計画（[bolt_f_plan.md](bolt_f_plan.md)）は、k2works が 2026-12-23 に「承認」しました。このあと承認ゲート（人の確認）が必要です。

## 結果

| ステップ | 結果 | 確かめたこと |
| :-- | :-- | :-- |
| F-1 性質名の照合 | 完了 | `run-spin.sh`（8 構成）・`run-tla.sh`（19 構成）が、反例が出る構成で、破れた性質の名前（SPIN は最初の違反の行）まで照合する。期待を取り違えると NG になる（SPIN は「排他なし」を `invalid end state` に、TLC は `Resend_Loose` を `ReservedEnough` に変えて確認）。TLA+ の全 19 構成が OK、終了コード 0（約 12 分） |
| F-2 並行テスト | 完了 | `application` 35 → 39 件。受注 × 届け日変更、届け日変更 × 出荷、出荷 × 出荷、再試行 4 回の既定値。`maxRetries` の既定値を 0 にすると、追加の 4 件と既存の INV-10 の 1 件が落ちる |
| F-3 `article:check` | 完了 | 保存したテスト出力の件数と行の数、報告書の各行の列の数、全章・付録・索引のリンクを検査する。node のテスト 29 → 34 件。第 3 章の出力を `29` に変えると NG、報告書の行の列を減らすと NG になる |
| F-4 文章の同期 | 完了 | 第 3・6・8・9・10 章、序、報告書、レビュー報告書の対応状況を更新した |

## 残したこと

- 並行テストは、競合の起こり方を 1 通りずつに固めた例示です。起こり方のすべては調べていません（報告書・第 9 章にも書きました）
- 保存したテスト以外の出力（TLC・SPIN など）が最新かどうかは、機械では見ていません
- 変更回数の上限（A-35）を Decider に移すこと、第 4 章の Decider の形（M2）、第 5 章の変異数の再測定は、人の判断か別の Bolt を待っています

## 確認の状況

- ローカル：`bouquet:ci` 相当（scalafmt・Stainless 428/428・`domainTest` 96・`application` 39）、`article:check`、`node --test`（34 件）、TLA+ 全 19 構成、SPIN 全 8 構成
- CI：このコミットの `check-article`・`verify-and-test`・`spin` は成功。`tla` の結果は PR で確認します

## 承認してほしいこと

1. F-1〜F-4 の内容でよいか
2. 上の「残したこと」を、この連載の範囲として受け入れるか
