---
type: Report
title: "Bolt 3 終了報告 - 受注の Decider"
description: "Bolt 3 の達成状況、仮説の答え、計画からの差分、ふりかえり、Bolt 4 以降への申し送り。承認ゲート承認済み。"
tags: [report, bolt-3, retrospective]
status: final
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T08:20:00Z }
sources:
  - resource: bolt_3_plan.md
  - resource: ../../adr/bouquet/0003-decider-shape-in-stainless.md
  - resource: ../../review/bouquet/bolt_3_gate_review.md
---

# Bolt 3 終了報告 - 受注の Decider

## 完了条件の達成状況

| 完了条件 | 結果 |
| :--- | :--- |
| 受付と出荷の `decide`・`evolve` が動く | 達成（例示テスト 12 件、性質テスト 4 件。全体で 36 件緑） |
| INV-02・03 の事後条件が Stainless で Valid | 達成（`placeOrderKeepsInvariants`、`Order` の `require`） |
| INV-09 の遷移の性質が Stainless で Valid | 達成（`onlyPlacedCanShip`・`noReshipRightAfterShip`） |
| 履歴全体の INV-09 | 達成（Stainless で `shippedAtMostOnce`、ScalaCheck で拒否を含むコマンド列） |
| CI が緑 | 達成（PR 5 の `bouquet-scala` が緑） |
| 承認ゲート（R-08） | 達成（2026-12-20、k2works が承認）（[レビュー記録](../../review/bouquet/bolt_3_gate_review.md)） |

## 仮説の答え

> Decider の形が Stainless の検証対象として扱える

- (1) `sealed trait` の ADT とパターンマッチは、網羅性を含めて検証できた
- (2) `evolve` の事前条件は、`decide` の事後条件に `applicable` を置けば証明できた。ただし汎用 `trait Decider` とは両立しない（事前条件を強める override になる）ので、具象の `object` にした（ADR 0003）
- (3) 履歴全体の「2 回出荷されない」は、「適用できるイベント列の `OrderShipped` は状態ごとの上限以下」という数え上げの補題として、補題なしで証明できた。証明できないのは並行する操作で、Bolt 6 の TLA+・SPIN に残す

## 計画からの差分

| 計画 | 実際 | 理由 |
| :--- | :--- | :--- |
| ステップ 3〜8 を Red → Green で 1 つずつ | 型と `decide`・証明を先にまとめて書いて Valid を確認し、後から壊して Invalid の反例を確認した（出荷済の `Ship`）。例示テストは実装の後 | 型の定義と補題を同時に書く方が速く、Stainless が最初から通った。TDD の順序からは外れたので、ゲートで評価してほしい |
| ステップ 9 は試行にとどめる想定 | 試行ではなく証明まで通った | 再帰の帰納だけで足りた |
| 受注経由での INV-02 の Red | 未実施 | `shipDate` 単体の Red は Bolt 1 で確認済み |
| `application` モジュール | 作らなかった | 変換はテストの `.toScala` で足りた |

## ふりかえり

- **よかった**: スパイクで trait の限界が早く分かり、設計を変えられた。事後条件に `applicable` を置く形で、`decide` と `evolve` の接続が証明に入った
- **困った**: この環境の準備（sbt・z3・取得先）に毎回時間がかかる。ScalaTest の `run` と名前が衝突した
- **次に変える**: 実装を書く前に事後条件・補題を書く順を守る（今回は同時に書いた）

## Bolt 4 への申し送り

- `OrderPlaced`（受注・出荷日・商品・数量）が在庫の引当の入力になる。`unit-inventory` は `Order` を直接参照せず、必要な値（商品・数量・出荷日）を受ける形にする案
- 引当と受注の連携（注文時に在庫が足りない場合、未確定事項 5）は、Bolt 4 の機能設計で扱う
- Decider の形（具象の object、`canApply`、事後条件の `applicable`）を在庫・発注にも使う
- `application` モジュールは Bolt 7 まで必要が出なければ作らない
