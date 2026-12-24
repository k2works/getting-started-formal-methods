---
type: Report
title: "Bolt K-D 終了報告（Kotlin 版・第 6〜8 章）"
description: "TLA+ の反例の写し、活性は言えないこと、Lincheck による競合の再現。承認ゲート待ち"
tags: [article, bouquet-formal-methods-kotlin, report]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T05:00:00Z }
sources:
  - resource: bolt_kd_plan.md
---

# Bolt K-D 終了報告

状態: **承認ゲート待ち**（マージは k2works 本人の「承認してマージ」のみ）。

## 結果

| 項目 | 結果 |
| :-- | :-- |
| 第 6〜8 章 | 執筆済み（`article:check` 3 連載とも OK、node テスト 52 件） |
| Kotest | 99 件成功（K-C の 96 + 反例の道筋 3 件） |
| bmc4j | 17 件すべて verified（変更なし） |
| Lincheck（新モジュール `concurrency`） | 6 件成功。S-01（二重引当）・S-03（行き詰まり）を、具体的な交錯つきで検出 |

## 判断してほしいこと

1. **TLC・SPIN をこの環境で再実行していません**（未インストール）。第 6〜8 章は、Scala 版の保存結果を引用し、そう明記しています。再実行が必要なら CI か手元で。
2. **活性（L-01・02）は、言えないと書きました**（第 7 章）。変更回数の上限 A-35 は、application を作る第 9 章に回しています。
3. **S-02 は写していません**（S-01 と同型）。第 8 章に理由を 1 行書きました。

## 実測で分かったこと（記事に入れた）

- Lincheck は、既定のシナリオ（前後に逐次の操作を足す）では、二重引当を見つけません。`actorsBefore(0)`・`actorsAfter(0)` が要りました。
- Lincheck の「通る」は、本体が `TODO()` でも通ります。逐次のテストと対にしました（Red の記録は `results/concurrency_red.txt`）。
- 通常のスレッド 2 本の繰り返しでは、2000 回に 24 回の二重引当（`results/kd_probe.txt`）。

## 変更

`apps/bouquet-kotlin/concurrency/`（新、Lincheck 2.39）、`TlaTraceSpec`、第 6〜8 章、`series.js`（concurrency の件数を記録）、CI（`:concurrency:test` を追加）、`index.md`・`mkdocs.yml`。
