---
type: Design
title: "unit-inventory のドメインモデル（ロット在庫と引当）"
description: "在庫・ロット・引当の用語と Scala の型の対応、在庫の状態、decide・evolve の仕様、在庫推移の導出、検証した性質と仮定。Bolt 4 で実装した範囲。"
tags: [design, domain-model, unit-inventory, bolt-4, decider]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T09:20:00Z }
sources:
  - resource: https://github.com/k2works/case-study-bouquet-ai-dlc/blob/main/docs/requirements/bouquet/requirements_definition.md
  - resource: ../../development/bouquet/bolt_4_plan.md
  - resource: ../../adr/bouquet/0004-lot-inventory-in-stainless.md
---

# unit-inventory のドメインモデル

実装は `apps/bouquet/domain/src/main/scala/bouquet/inventory/`（`Lot.scala`：型、`Allocation.scala`：引当と総量の関数、`Inventory.scala`：コマンド・イベント・エラー、`InventoryDecider.scala`、`InventoryProperties.scala`：補題、`Projection.scala`：在庫推移）。

## 用語と型

| 要件定義の用語 | 型 | 制約 | 防ぐ層 |
| :--- | :--- | :--- | :--- |
| 在庫（単品・入荷日・品質維持期限・数量） | `Lot` | `available >= 0`、`reserved >= 0`、`arrivedOn <= expiresOn`（INV-01） | `require`（型の不変条件） |
| 在庫の識別（A-14） | `LotId` | 識別子だけ | 型 |
| 単品 | `ItemId`（Bolt 2） | — | 型 |
| 入荷日・品質維持期限 | `Day`（Bolt 1） | 期限 = 入荷日 + 品質維持日数（A-13）。計算は `ReceiveLot` を作る側 | 型 |
| 利用可能 | `Lot.available` | 引当されていない数量 | `require` |
| 引当済 | `Lot.reserved` | 受注に引き当てた数量（消費の前。出荷で消費、届け日変更で解放。Bolt 7） | `require` |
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
reserved --> available : Release / StockReleased（届け日変更。Bolt 7）
reserved --> [*] : Consume / StockConsumed（出荷。Bolt 7）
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

`evolve` は**全域関数**（ADR 0004）。`LotReceived` は、同じ `LotId` が無ければ期限の昇順の位置に挿入し、あれば何もしない。`StockAllocated` は、`picks` に従って、該当ロット（出荷日に使えるもの）の `available` を `reserved` へ移す（足りなければ利用可能の範囲だけ）。適用できないイベントは状態を変えない。そのため INV-01・06・07 は、`decide` が返したイベントに限らず、どんなイベントでも守られる。

## 在庫推移（INV-12）

`projectedStock(stock, incoming, outgoing, day) = currentStock + plannedIn(day) − plannedOut(day) − plannedExpiry(day)`

| 部品 | 意味 | 入力 |
| :--- | :--- | :--- |
| `totalOf(stock)` | 現在の在庫（`available + reserved` の合計。物理的にある数量） | `Stock` |
| `plannedIn(day)` | `day` 以前に入荷予定日が来る数量 | `incoming`（日と数量。発注は Bolt 5） |
| `plannedOut(day)` | `day` 以前に出荷日が来る数量。引当済の受注も含める（A-20） | `outgoing`（出荷日と数量） |
| `plannedExpiry(day)` | `day` までに期限を過ぎる在庫の `available`（期限の翌日から廃棄対象。引当済は出荷で使うので含めない。A-20） | `Stock`（`expiresOn < day`） |

1 日進めたときの漸化式（`projectionStep`）：翌日の予定在庫 = その日の予定在庫 + その日の入荷 − その日の出庫 − 期限の翌日が来た在庫。これを Stainless で証明した。

予定在庫は負になりうる（A-19）。

## 検証した性質

| 補題・テスト | 要求 ID | 内容 | 手段 |
| :--- | :--- | :--- | :--- |
| `Lot` の `require` | INV-01 | 利用可能・引当済は負にならず、入荷日は期限以下 | 型の不変条件 |
| `allocate` の事後条件 | INV-06・07 | 総量・件数が変わらず、引当数量の合計は要求どおりで、出荷日に使える利用可能数量はちょうど要求数量だけ減り、使えないロットの列は変わらない | Stainless |
| `allocationKeepsTotal`・`allocationLeavesUnusableLots` | INV-07・06 | `StockAllocated` をどんな `picks` で適用しても、総量と使えないロットは変わらない | Stainless |
| `replayAllocationsKeepsTotal` | INV-07 | 引当だけのイベント列を再生しても総量は変わらない | Stainless |
| `receiveAddsLotTotal`・`allocateDecision` | INV-07 | 入荷は総量をロットの分だけ増やす。`Allocate` が `Right` なら `picks` の合計は要求数量で、足りているとき・足りないときの判断が一致 | Stainless |
| `projectionStep`（と帰納の 3 補題） | INV-12 | 予定在庫の漸化式 | Stainless |
| `InventoryPropertySpec` | INV-01・06・07・13 | 拒否を含むコマンド列で、非負・LotId 一意・選ばれたロットが使える・FEFO・総量 = 受け入れた入荷の合計・再生の一致・`evolve` の結果が `allocate` と一致 | ScalaCheck |
| `ProjectionPropertySpec` | INV-12 | 予定在庫が、日ごとの畳み込みと一致 | ScalaCheck |

## 未検証範囲

- FEFO（期限の近いロットから使う）は Stainless で証明していない。ScalaCheck で確かめる（ADR 0004）
- `decide` の結果を `evolve` した状態が `allocate` の返すロットと一致することは、Stainless では未証明（LotId 重複なしの補題を試して打ち切り）。ScalaCheck で確かめる
- 並行する引当（INV-10）、引当の取り消し、出荷による消費は Bolt 6
- 発注・入荷の登録は Bolt 5。入荷予定は値として受けるだけ
- 複数単品をまたぐ引当（`Composition.requiredItems` の各行を引く）は作っていない。受注との連携は Bolt 6 で決める
- 仮定 A-20（出庫予定に引当済の受注を含め、廃棄予定は `available` だけ）は、実装時に置いた暫定。要件定義に根拠が無いので、確認を依頼する

## Bolt 7 の追加：解放と消費

- `Release(orderId, picks)` → `StockReleased`：届け日変更のとき、受注の現在の引当を `reserved` から `available` へ戻す。総量は変わらない（Stainless で証明）
- `Consume(orderId, picks)` → `StockConsumed`：出荷のとき、`reserved` を消費する（在庫から出ていく）。**総量が消費した数量だけ減る**（INV-07 の言い換え。Stainless で証明）。引当済の範囲で消費する全域関数
- どの pick が受注の現在の引当かは、在庫ストリームの履歴から `application` の `ActivePicks` が求める（最後の引当で、解放・消費されていないもの）
