---
type: ADR
title: "ADR 0003 - Decider は汎用 trait にせず、具象の object と補題で書く"
description: "evolve の事前条件（適用できるイベント）と汎用 trait Decider は、Stainless の事前条件の継承規則で両立しない。受注の Decider は具象の object OrderDecider にし、性質は補題で証明する。"
tags: [adr, scala, stainless, decider, bolt-3]
status: accepted
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T08:10:00Z }
sources:
  - resource: ../../development/bouquet/bolt_3_plan.md
  - resource: 0002-value-objects-and-either-in-stainless.md
---

# ADR 0003 - Decider は汎用 trait にせず、具象の object と補題で書く

日付: 2026-12-20

## ステータス

2026-12-20 提案、同日 k2works が承認（Bolt 3 の承認ゲート）

## コンテキスト

学習・開発計画 7.1 の Decider は、`trait Decider[S, C, E, Err]`（`decide`・`evolve`）として書かれています。`evolve` には「適用できるイベントの条件」を事前条件として置きたいので、Stainless で次を試しました。

| 試したこと | 結果 |
| :--- | :--- |
| `trait Decider` を継承した `object`（`extends`） | 抽出エラー「Fancy objects are not supported, use a case object instead!」。`case object` にすれば通る |
| `case object` が `evolve` に `require(canApply(...))` を足して override | **INVALID**。trait 側の `evolve` に事前条件が無いので、override が事前条件を強めることになり、Stainless は拒否する |
| 具象の `object OrderDecider`（`decide`・`evolve`・`canApply`・`applicable`・`replay`） | 抽出・検証できる。113 件すべて Valid |
| `sealed trait` の ADT（状態・コマンド・イベント・エラー）のパターンマッチ | 網羅性を含めて検証できる |
| `decide` の事後条件に `applicable(state, es)`（返したイベントは順に適用できる） | Valid（補題なし） |
| 履歴全体：適用できるイベント列の `OrderShipped` は状態ごとの上限（初期・受注済は 1、出荷済は 0）以下 | 再帰の帰納で Valid（補題なし） |

## 決定

1. 受注の Decider は、汎用 trait を使わず、具象の `object OrderDecider` に `decide`・`evolve` を置く
2. `evolve` の事前条件は `canApply(state, event)` とし、`decide` の事後条件に「返したイベントは `applicable`」を置いて、`decide` の結果が `evolve` に渡せることを証明する
3. 業務の性質（INV-02・03・09）は `OrderProperties` の補題（`.holds`）として書く
4. `application` モジュールは Bolt 3 では作らない。`scala.util.Either`・標準 `List` との境界変換は、テストの中（`.toScala`）で足りた

## 結果

- 計画 7.1 の `trait Decider` は概念上の説明として残し、実装の形とは違うと注記する
- 他の Unit（在庫・発注）も、同じ形（具象の object、`canApply`、事後条件の `applicable`）で書ける見込み。汎用 trait が必要になったら、`evolve` を全域関数にして不正な組合せを別の型で表す案を検討する
