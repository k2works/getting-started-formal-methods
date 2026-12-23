---
type: Report
title: "Bolt G 終了報告（全体レビューの残り 3 点）"
description: "第 5 章の変異数の再測定、第 4 章の記述の修正と解放の性質テスト、A-35 の置き場所（案 A）の結果。承認ゲート待ち"
tags: [article, bouquet-formal-methods, report]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-23T08:00:00Z }
sources:
  - resource: bolt_g_plan.md
  - resource: ../../review/bouquet/article_review_2026-12-23.md
---

# Bolt G 終了報告

計画（[bolt_g_plan.md](bolt_g_plan.md)）は、k2works が 2026-12-23 に「承認」しました（G-3 は案 A）。このあと承認ゲートが必要です。

| ステップ | 結果 | 確かめたこと |
| :-- | :-- | :-- |
| G-1 変異数の再測定 | 完了 | 7 回で 10 件が 3 回、11 件が 4 回。レビューと同じ内訳 |
| G-2 第 4 章の記述と性質テスト | 完了 | 第 4 章の「第 3 章と同じ形」を、全域関数（ADR 0004）に合わせて直した。「解放すると引当前に戻る」性質テストを 1 件足した（`domainTest` 96 → 97 件）。`evolve` の解放を何もしない処理に変えると、既存の例示と新しい性質の 2 件が落ちる |
| G-3 A-35 の置き場所 | 案 A（変更なし） | 上限は `CommandHandler` に置いたまま。章・報告書の「証明の外」の注記が実態と合うことは、第 9 章・報告書の INV-14 の行で確認済み |

ローカルで、scalafmt・Stainless 428/428・`domainTest` 97・`application` 39・`article:check`・`node --test` 34 件が通りました。CI は PR で確認します。

## 残したこと

- A-35 の値（暫定 1 回）は、人の回答待ちのままです。値が決まったら、Decider に移す案 B を、新しい ADR で計画し直せます
- Allocate の整合（`decide` のあと `evolve` すると `allocate` の結果と一致）は、もとの性質テストが確かめています。証明はしていません

## 承認してほしいこと

1. G-1〜G-3 の内容でよいか
