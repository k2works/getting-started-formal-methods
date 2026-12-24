---
type: Report
title: "Bolt K-E 終了報告（Kotlin 版・第 9〜10 章・付録 A・B）"
description: "application、Lincheck による楽観的排他、検証報告書、付録。承認ゲート待ち"
tags: [article, bouquet-formal-methods-kotlin, report]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T06:00:00Z }
sources:
  - resource: bolt_ke_plan.md
---

# Bolt K-E 終了報告

状態: **承認ゲート待ち**（マージは k2works 本人の「承認してマージ」のみ）。

## 結果

| 項目 | 結果 |
| :-- | :-- |
| 第 9〜10 章、付録 A・B | 執筆済み |
| `application` モジュール | Kotest 14 件 + Lincheck 2 件（再試行と上限は、壊して Red を確認）。変更回数の上限 A-35（3 回）は殻に置いた |
| Lincheck | 期待バージョンなしは二重引当を検出、ありは通る |
| 検査の追加 | 第 10 章の報告書に、要求 ID（INV-01〜15・L-01・L-02）がそろっているかを `article:check` が検査 |

## 判断してほしいこと

1. **第 10 章の報告書は、章の中に置きました**（別ファイルなし）。推奨どおりです。
2. **`application` は、Scala 版より小さく写しました**。`ship`、読み取りモデル（`ReadModel`）、`ShipDateInPast`（現在日の検査）は写していません。第 9 章は、ストア・楽観的排他・上限に絞っています。足すかは判断してください。
3. TLC・SPIN は、再実行せず引用です（環境にありません）。

## 次

全体レビュー（5 視点）と公開。ここまでで、序・第 1〜10 章・付録 A・B がそろいました。
