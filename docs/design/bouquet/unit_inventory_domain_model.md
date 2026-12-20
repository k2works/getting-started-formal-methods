---
type: Design
title: "unit-inventory のドメインモデル（ロット在庫と引当）"
description: "在庫・ロット・引当の用語と Scala の型の対応、在庫の状態、decide・evolve の仕様、在庫推移の導出、仮定。Bolt 4 ステップ 2 の機能設計（承認待ち）。"
tags: [design, domain-model, unit-inventory, bolt-4, decider]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T09:20:00Z }
sources:
  - resource: https://github.com/k2works/case-study-bouquet-ai-dlc/blob/main/docs/requirements/bouquet/requirements_definition.md
  - resource: ../../development/bouquet/bolt_4_plan.md
  - resource: ../../adr/bouquet/0004-lot-inventory-in-stainless.md
---

# unit-inventory のドメインモデル

実装は `apps/bouquet/domain/src/main/scala/bouquet/inventory/`（ステップ 1 のスパイクで `Lot.scala` に `Lot`・`Pick`・`Allocation.allocate` がある。ステップ 3 以降で分け直す）。

## 用語と型

| 要件定義の用語 | 型 | 制約 | 防ぐ層 |
| :--- | :--- | :--- | :--- |
| 在庫（単品・入荷日・品質維持期限・数量） | `Lot` | `available >= 0`、`reserved >= 0`、`arrivedOn <= expiresOn`（INV-01） | `require`（型の不変条件） |
| 在庫の識別（A-14） | `LotId` | 識別子だけ | 型 |
| 単品 | `ItemId`（Bolt 2） | — | 型 |
| 入荷日・品質維持期限 | `Day`（Bolt 1） | 期限 = 入荷日 + 品質維持日数（A-13）。計算は `ReceiveLot` を作る側 | 型 |
| 利用可能 | `Lot.available` | 引当されていない数量 | `require` |
| 引当済 | `Lot.reserved` | 受注に引き当てた数量（消費の前。使用済は Bolt 6） | `require` |
| 引当した内訳 | `Pick(lot: LotId, quantity: Quantity)` | 数量は正 | 型（`Quantity`） |
| 出荷日に使える在庫 | `usableOn(lot, shipDate)` | `arrivedOn <= shipDate <= expiresOn`（A-13・A-17） | 関数（INV-06） |
| 廃棄対象 | 状態として持たない | 期限を過ぎたロットは `usableOn` が偽になるだけ（A-18） | — |
| 在庫推移 | `projectedStock` | 保存せず導出する（INV-12） | 純粋関数 |

## 在庫の状態

要件定義の状態は「利用可能 → 使用済」「利用可能 → 廃棄対象」。この Bolt では、利用可能の中を `available`（引当前）と `reserved`（引当済）に分け、使用済と廃棄の実績は持たない。

```plantuml
@startuml
[*] --> available : ReceiveLot / LotReceived
available --> reserved : Allocate / StockAllocated
reserved --> [*] : 出荷の消費（Bolt 6）
available --> [*] : 品質維持期限を過ぎる（usableOn が偽になる）
@enduml
```

## decide・evolve

| コマンド | 条件 | 結果 |
| :--- | :--- | :--- |
| `ReceiveLot(lot)` | 同じ `LotId` が無い | `Right(List(LotReceived(lot)))` |
| `ReceiveLot(lot)` | 同じ `LotId` がある | `Left(DuplicateLot)` |
| `Allocate(orderId, shipDate, quantity)` | 出荷日に使えるロットの `available` の合計が `quantity` 以上 | `Right(List(StockAllocated(orderId, shipDate, picks)))`。`picks` の合計は `quantity`（先頭のロットから順に取る） |
| `Allocate(...)` | 合計が足りない | `Left(InsufficientStock(orderId, shipDate, short))`。何も引かない（A-16） |

`evolve`：`LotReceived` はロットを追加する。`StockAllocated` は、`picks` に従って各ロットの `available` を `reserved` へ移す。事前条件 `canApply` は、`LotReceived` は同じ `LotId` が無いこと、`StockAllocated` は `picks` が指すロットが存在し `available` が足りること。`decide` の事後条件が「返したイベントは順に適用できる」を保つ（ADR 0003 の形）。

## 在庫推移（INV-12）

`projectedStock(stock, incoming, outgoing, day) = currentStock + plannedIn(day) − plannedOut(day) − plannedExpiry(day)`

| 部品 | 意味 | 入力 |
| :--- | :--- | :--- |
| `currentStock` | 現在の在庫（`available + reserved` の合計。期限内か否かは問わず、`day` 時点で期限内のものだけを数える案はステップ 8 で決める） | `Stock` |
| `plannedIn(day)` | `day` までに入荷予定日が来る数量 | `incoming`（日と数量。発注は Bolt 5） |
| `plannedOut(day)` | `day` までの出荷日の受注の数量（商品構成から求めた単品の数量） | `outgoing`（出荷日と数量） |
| `plannedExpiry(day)` | `day` までに期限を過ぎる在庫 | `Stock`（`expiresOn < day`） |

予定在庫は負になりうる（A-19）。

## 検証の予定

| 要求 ID | 内容 | 手段 |
| :--- | :--- | :--- |
| INV-01 | ロットの数量が負にならない | `Lot` の `require`、`evolve` の結果が `Lot` を作れること（Stainless） |
| INV-06 | 使えないロットの列が引当で変わらない | `allocate` の事後条件（スパイクで Valid） |
| INV-07 | 引当の前後で総量が変わらない | `allocate` の事後条件（スパイクで Valid） |
| INV-12 | 予定在庫の恒等式 | ScalaCheck、通れば Stainless の補題 |

## 未検証範囲（現時点）

- FEFO（期限の近いロットから使う）は証明しない。テストで確かめる（ADR 0004）
- 並行する引当（INV-10）、引当の取り消し、出荷による消費は Bolt 6
- 発注・入荷の登録は Bolt 5。入荷予定は値として受けるだけ
