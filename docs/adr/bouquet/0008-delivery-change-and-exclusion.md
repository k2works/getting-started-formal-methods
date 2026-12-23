---
type: ADR
title: "ADR 0008 - 届け日変更の Decider と、二重引当を防ぐ排他の要件"
description: "届け日変更は在庫の判定結果を渡す形にし、出荷済は型の遷移で拒否する。二重引当は判断の原子性（楽観的排他）で防ぐ。"
tags: [adr, decider, spin, bolt-6]
status: approved
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-21T01:20:00Z }
sources:
  - resource: ../../development/bouquet/bolt_6_plan.md
  - resource: 0003-decider-shape-in-stainless.md
  - resource: 0006-tla-and-spin-setup.md
  - resource: ../../design/bouquet/verification_models.md
---

# ADR 0008 - 届け日変更の Decider と、二重引当を防ぐ排他の要件

日付: 2026-12-21

## ステータス

2026-12-21 承認（Bolt 6 の承認ゲート）

## コンテキスト

TLA+ では届け日変更と引当を 1 ステップ（原子的）にしていた。SPIN で非原子的に書くと、新規受注と届け日変更が同じ在庫の古い読み取りを使って書き込み、二重に引き当てた（INV-10）。出荷との間に割り込まれると、出荷済の受注の届け日が変わった（INV-08）。ロックを使う案では、ロットを取る順序が逆だとデッドロックした（INV-15）。

## 決定

- **Decider**：`ChangeDeliveryDate(orderId, newDate, stockEnough)` を `OrderDecider` に足す。変更後の出荷日に足りるかは在庫側（`projectedStock`）で判定し、結果の真偽だけを渡す。`decide` は `Placed` かつ `stockEnough` のときだけ `DeliveryDateChanged` を返す。`Shipped` では常に `AlreadyShipped`（INV-08）。`evolve` は ADR 0003 の形（`canApply` が前提）のまま
- **足りるかの判定と変更の確定は別々の呼び出しになる**ので、判定から確定までの間に別の判断が入ると二重引当が起きる（SPIN の反例）。防ぎ方は **1 回の判断（在庫の読み取りと書き込み）を原子的にする**ことで、Bolt 7 のイベントストアで、集約（在庫・受注）のバージョンを使った楽観的排他にする。SPIN の `MODE=1`（atomic）が通ることが根拠
- ロックを使う場合（`MODE=2`）は、受注 → ロットの順、ロット同士は番号の昇順で取る。逆順（`MODE=3`）はデッドロックする
- **消費**：`unit-shipment` の `consumption` は、受注の数量 × 商品構成の数量を返すだけで、在庫の状態は触らない。出荷による在庫への反映（`reserved` から消費済へ）の形は Bolt 7 で、イベントストアと一緒に決める。INV-07（引当の前後で総量が変わらない）は、出庫後は「出庫分だけ減る」に変わる点に注意する

## 結果

- 良い点：Decider は純粋なまま。モデル（TLA+・SPIN）と型・事後条件が要求 ID（INV-08・10・11）でつながる
- 悪い点：`stockEnough` を呼び出し側が正しく渡す前提になる（`decide` は検証できない）。Bolt 7 の `application` で、在庫の判定と変更を同じバージョンのもとで行うテストを足す

## 注記（2026-12-23）

決定は変えない。実装との差を追記する（連載の全体レビューの指摘。k2works の承認待ち）。

- 在庫の判定（`stockEnough` に渡す値）は、決定にある `projectedStock` ではなく、殻の `CommandHandler` が、旧い引当を解放した在庫に対して `InventoryDecider` が引当を受け付けるかどうかで決めている
- 届け日の変更回数の上限（A-35）と、過去の日への変更の拒否（A-30）は、`OrderDecider` ではなく、`CommandHandler` が検査している（Stainless の証明の外。例示テストが守る）
