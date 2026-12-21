---
type: ADR
title: "ADR 0005 - 発注は発注時点の購入単位とリードタイムを持ち、不変条件を型の require で守る"
description: "INV-04・05 を Stainless で証明するための形。PurchaseOrder に unit と leadTime を持たせて require に入れ、evolve は全域関数にする。"
tags: [adr, scala, stainless, purchase, bolt-5]
status: accepted
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T10:50:00Z }
sources:
  - resource: ../../development/bouquet/bolt_5_plan.md
  - resource: 0003-decider-shape-in-stainless.md
  - resource: 0004-lot-inventory-in-stainless.md
---

# ADR 0005 - 発注は発注時点の購入単位とリードタイムを持ち、不変条件を型の require で守る

日付: 2026-12-20

## ステータス

2026-12-20 提案、同日 k2works が承認（Bolt 5 のマージと「確定」）

## コンテキスト

INV-04（数量は購入単位の正の倍数）と INV-05（入荷予定日は発注日 + リードタイム以降）は、どちらも `Item`（単品マスタ）の値に依存します。検証の形と書き方を、最小の実装で試しました。

## 試したこと

| 選択 | 案 | 結果 |
| :--- | :--- | :--- |
| 不変条件の置き場所 | (a) `Item` を受ける述語と `decide` の事後条件だけ | 発注を作る箇所すべてに事後条件が要り、`evolve` で保存されることを別に示す必要がある |
| 同上 | (b) `PurchaseOrder` に `unit`・`leadTime` を持たせ、`require` に入れる | 発注を作る箇所（`placeOrder`）だけが検証条件になる。`copy`（状態の更新）も自動で検証され、保存の証明が要らない |
| 倍数の表し方 | (a) `quantity % unit == 0` | 補題なしで Valid（nativez3）。ソルバーは軽い（検証全体 340 件で 1 秒前後） |
| 同上 | (b) `quantity = unit * k` | 試していない。(a) が軽かったので必要が出なかった |
| Decider の形 | `evolve` を全域関数（ADR 0004）／`canApply`（ADR 0003） | 状態が 2 状態で、不変条件は型が守るので、全域関数で足りた。`canApply` は不要 |

## 決定

1. `PurchaseOrder` は発注時点の `unit`・`leadTime` を持ち、`require(quantity % unit == 0 && expectedOn >= orderedOn + leadTime)` で INV-04・05 を型の不変条件にする。`Item` のマスタが後で変わっても、過去の発注はその時点の値で整合する
2. 受理の検査は `placeOrder` に集め、事後条件で「受理 ⇔ INV-04・05」（過剰に拒否しない）と、拒否の理由の順序（倍数 → リードタイム）を示す
3. `evolve` は全域関数にする。`ArrivalRegistered` は同じ id の発注済だけを入荷済にし、発注の件数と数量の合計を変えない（補題 `markReceived`）
4. `unit-inventory` への受け渡し（`incomingOf`・`lotOf`）は値の変換だけを行う `Bridge` に置き、在庫の状態は触らない。`incomingOf` の数量合計が発注済の数量合計に等しいことは Stainless で証明した

## 影響

- 良い点：INV-04・05 は、発注を作る 1 箇所の検証条件だけで保たれる。倍数の剰余は補題なしで通った（仮説 (1) は成り立った）
- 悪い点：`PurchaseOrder` の項目が増える。発注時点の `unit`・`leadTime` を持つので、`Item` と同じ値を二重に持つ
- 未検証：入荷日が入荷予定日と違う場合の扱い（A-23。未確定事項 9 は Bolt 6）
