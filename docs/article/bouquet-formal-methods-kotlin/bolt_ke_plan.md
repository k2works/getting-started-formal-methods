---
type: Plan
title: "Bolt K-E 計画（Kotlin 版・第 9〜10 章・付録 A・B）"
description: "application（Event Sourcing・楽観的排他・変更回数の上限）、検証報告書、付録。承認待ち"
tags: [article, bouquet-formal-methods-kotlin, plan]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T05:00:00Z }
sources:
  - resource: bolt_kd_report.md
  - resource: outline.md
  - resource: ../bouquet-formal-methods/chapter-09.md
  - resource: ../bouquet-formal-methods/chapter-10.md
---

# Bolt K-E 計画

状態: **承認待ち**（k2works。PR 28 のマージとは独立。コーディネーターの判断で、承認を待たずに書いた計画です）。実測していない見込みを含みます。

## 目的と完了条件

連載の最後です。Scala 版の第 9 章（application：Event Sourcing、楽観的排他、変更回数の上限 A-35）、第 10 章（検証報告書）、付録 A・B を Kotlin 版に移します。

| 完了条件 | 確かめ方 |
| :-- | :-- |
| 第 9 章：`application` モジュール（`EventStore`、`CommandHandler`、読み取りモデル）。変更回数の上限 3 回（A-35）を殻に置く。Lincheck で、楽観的排他が二重の追記を防ぐことを確かめる | Kotest 緑、Lincheck 緑、Red を保存 |
| 第 10 章：検証報告書。要求 ID（INV・L・C・S）ごとに、保証の水準（型・bmc4j・Kotest・Lincheck・TLC/SPIN の引用・言えない）を表にする | 報告書の要求 ID が、記事・コードの ID と一致（`article:check`） |
| 付録 A：環境構築の落とし穴（Maven ミラー、bmc4j の `LC_ALL`、Lincheck の JVM オプション）。付録 B：Bolt K の記録 | 手順どおりに動く |
| 全体の検査 | `article:check` 3 連載、CI 緑 |

## 先に分かっていること

| 事実 | 影響 |
| :-- | :-- |
| 第 7 章で、上限 A-35 を第 9 章に回した | 上限は `CommandHandler` に置き、Decider には置かない（Scala 版と同じ。ADR 0008 の流れ） |
| 第 8 章で、Lincheck が使える | 楽観的排他（期待バージョン付きの追記）を Lincheck で調べられる |
| bmc4j は並行・長いループに弱い（K-C の実測） | `application` は証明せず、Kotest と Lincheck |
| TLC・SPIN はこの環境にない | 報告書は、Scala 版の保存結果の引用と明記する |

## 判断してほしいこと（案つき）

1. **`application` モジュールの新設**（構造変更・確認必須）。案：新設する。Scala 版と並ぶ。
2. **上限 A-35 を 3 回**。Scala 版でユーザー決定済みなので、そのまま採る。
3. **報告書の置き場**。案：記事の第 10 章に書き、別の報告書ファイルは作らない（Scala 版は `docs/development/bouquet/verification_report.md`。Kotlin 版は `reportFile: null` のまま）。

## ステップ

| Step | 内容 |
| :-- | :-- |
| 0 | 実測：Scala 版 `application`（`EventStore`・`CommandHandler`）の構成を読み、Kotlin の写しを設計 |
| 1 | `application` モジュール：`EventStore`（期待バージョン付き追記）、インメモリ実装、`CommandHandler`（Decider の呼び出し、上限 3 回）。TDD（Red を保存） |
| 2 | Lincheck：同じ受注への同時の追記で、片方が競合として拒否される |
| 3 | 第 9 章 |
| 4 | 第 10 章（検証報告書）。要求 ID の一覧を、記事・コードから突き合わせる |
| 5 | 付録 A・B、記録・目次・CI（`:application:test`） |
| 6 | 終了報告、PR |

## リスク

- **K-E1**：Event Sourcing の写しが大きい（Scala 版の第 9 章は長い）。第 9 章は、EventStore・楽観的排他・上限に絞る。
- **K-E2**：報告書の要求 ID が、章ごとの記述とずれる。`article:check` に ID の突き合わせを足す（既存の仕組みで足りるかを Step 0 で確かめる）。
- **K-E3**：全体レビュー（5 視点）が別 Bolt で残る。K-E の後に行う。
