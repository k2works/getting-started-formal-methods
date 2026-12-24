---
type: Plan
title: "Bolt R-E 計画（Rust 版・第 9〜10 章・付録 A・B）"
description: "application（イベントストア・楽観的排他・変更回数の上限）、検証報告書、付録を Rust に移す計画。実装済み（PR 承認待ち）"
tags: [article, bouquet-formal-methods-rust, plan]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T05:10:00Z }
sources:
  - resource: bolt_rd_report.md
  - resource: ../bouquet-formal-methods/chapter-09.md
  - resource: ../bouquet-formal-methods/chapter-10.md
---

# Bolt R-E 計画

状態: **承認待ち**（k2works。PR 29 のマージとは独立。コーディネーターの判断で、承認を待たずに書いた計画です）。実測していない見込みは「見込み」と書きます。

## 目的と完了条件

連載の最後です。Scala 版の第 9 章（Event Sourcing と楽観的排他、変更回数の上限 A-35）、第 10 章（検証報告書）、付録 A・B を Rust 版に移します。

| 完了条件 | 確かめ方 |
| :-- | :-- |
| 第 9 章：`application` クレート（`EventStore`、`CommandHandler`）。期待バージョン付きの追記が、同時の追記の片方を拒む。変更回数の上限 3 回（A-35）を殻に置く | テスト緑、loom 緑（第 8 章の「判断全体を 1 回で守る」を、版の照合で実装する）、Red を保存 |
| 第 10 章：検証報告書。要求 ID（INV・L）ごとに、水準（Verus・Kani・proptest・TLC/SPIN の引用・loom・言えない）を表にする | 報告書の ID が、記事・コードの ID と一致（`article:check`） |
| 付録 A：環境構築の落とし穴。付録 B：Bolt R の記録 | 手順どおりに動く |
| 全体の検査 | `article:check` が 3 連載とも緑、CI 緑 |

## 先に分かっていること

| 事実 | 影響 |
| :-- | :-- |
| 変更回数の上限は 3 回（A-35）。k2works が 2026-12-23 に決定済み | 上限は `CommandHandler` に置き、`decide` には置かない（Scala 版と同じ） |
| 第 7 章で、上限と時計は「Rust 版では未実装」と書いた | 第 9 章で、上限を `CommandHandler` に置いて回収する。時計は「現在日」を引数に持つ形にする（A-30） |
| 第 8 章の loom は、実験用のコードで競合を再現した | 第 9 章の `EventStore` の追記を、loom の部品で書き直した版でも調べる（本番のコードを loom の部品に差し替える方法は、ステップ 0 で決める） |
| FEFO・INV-12 は未実装（回答待ち） | 報告書では「未実装」と明記する。足すなら、別の判断 |
| 付録 A の素材は、R0〜R-D の実測に揃っている | Verus のソースビルド（GitHub Releases が 403）、Z3 の PyPI 借用、`rust-toolchain.toml`、SPIN のソース `make`、Kani の 64 ビット剰余（500 秒で終わらない）、loom の SIGABRT、`LC_ALL` |

## 判断してほしいこと（案つき）

1. **`application` クレートの新設**（構造変更・確認必須）。案：新設する。Scala 版の `application` と並び、Kotlin 版の K-E 計画と同じ。
2. **イベントストアの検証の手段**。案：`EventStore`（期待バージョン付きの追記）は Verus で「版が一致しなければ追記しない」を証明し、同時の追記は loom で調べる。代案：loom と例示テストのみ（証明しない）。Verus で `Vec` と版の関係を書く手間があるので、ステップ 0 で見積もる。
3. **検証報告書の置き場**。案：第 10 章に書き、別ファイルは作らない（Rust 版の `reportFile` は `null` のまま。Kotlin 版の K-E 計画と同じ案）。代案：Scala 版と同じ `docs/development/` に置く。
4. **要求 ID の突き合わせ**。案：`article:check` に、Rust 版の報告書の ID と記事・コードの ID の突き合わせを足す（既存の仕組みで足りるかは、ステップ 0 で確かめる）。

## ステップ

| # | 内容 | 保存するもの |
| :-- | :-- | :-- |
| 0 | 実測：Scala 版 `application`（`EventStore`・`CommandHandler`）を読み、Rust の写しを設計。`EventStore` の追記を Verus で言えるか見積もる。loom に差し替える方法を決める | 実測。計画の更新 |
| 1 | `application`：`EventStore`（期待バージョン付き追記）、インメモリ実装、`CommandHandler`（`decide` の呼び出し、上限 3 回）。TDD（Red を保存） | テスト緑 |
| 2 | 版の照合の検査：Verus（または loom）、同時の追記で片方が競合として拒まれる | 保存出力 |
| 3 | 第 9 章 | `article:check` |
| 4 | 第 10 章（検証報告書）。要求 ID を、記事とコードから突き合わせる | `article:check` |
| 5 | 付録 A・B。記録・目次・CI を更新。新しいクローンで写経確認 | 検査緑 |
| 6 | R-E 終了報告、PR | 報告書 |

## リスク

- **R-E1**：Verus で `EventStore` を書くと、証明が大きくなる。第 4 章の `Vec<Lot>` のループより複雑な場合は、案 2 の代案に切り替える
- **R-E2**：報告書の ID が、章ごとの記述とずれる。ステップ 0 で、突き合わせの仕組みを確かめる
- **R-E3**：全体レビュー（5 視点）が、別の Bolt で残る。R-E の後に行う
- **R-E4**：`CommandHandler` が、`stock_enough` の計算（第 7 章で、`decide` の外にあると書いた部分）を持つことになり、章が長くなる。第 9 章は、`EventStore`・楽観的排他・上限に絞る

## 承認してほしいこと

1. 章の筋（第 9 章は `EventStore` と上限、第 10 章は検証報告書、付録 A・B）
2. 判断 1〜4 の案
