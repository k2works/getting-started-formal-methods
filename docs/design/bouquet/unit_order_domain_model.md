---
type: Design
title: "unit-order のドメインモデル（受注の Decider）"
description: "受注の用語と Scala の型の対応、状態遷移、decide・evolve の仕様、検証した性質と仮定。Bolt 3 で実装した範囲。"
tags: [design, domain-model, unit-order, bolt-3, decider]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T08:10:00Z }
sources:
  - resource: https://github.com/k2works/case-study-bouquet-ai-dlc/blob/main/docs/requirements/bouquet/requirements_definition.md
  - resource: ../../development/bouquet/bolt_3_plan.md
  - resource: ../../adr/bouquet/0003-decider-shape-in-stainless.md
---

# unit-order のドメインモデル

実装は `apps/bouquet/domain/src/main/scala/bouquet/order/`。

## 用語と型

| 要件定義の用語 | 型 | 制約 | 防ぐ層 |
| :--- | :--- | :--- | :--- |
| 受注 | `Order` | 商品・届け先・数量を 1 つずつ持つ（BR-01）。出荷日 = 届け日の前日（INV-02） | 型 + `require` |
| 注文数量（A-8） | `Order.quantity: Quantity` | 1 以上（INV-03） | `Quantity.from` + `require`（Bolt 2） |
| 商品 | `ProductId` | Bolt 2 の識別子 | 型 |
| 届け先 | `DestinationId` | 識別子だけ（氏名・住所は持たない） | 型 |
| 得意先 | `CustomerId` | 識別子だけ | 型 |
| 届け日・出荷日 | `DeliveryDate`・`ShipDate`（`Day`） | 日数（Bolt 1） | 型 |
| 状態 | `OrderState`：`Initial`・`Placed`・`Shipped` | `Initial` は状態モデルの `[*]` | 型（`sealed trait`） |

## 状態遷移

```plantuml
@startuml
[*] --> Initial
Initial --> Placed : PlaceOrder / OrderPlaced
Placed --> Shipped : Ship / OrderShipped
Shipped --> [*]
@enduml
```

届け日変更（`Placed → Placed`）はスコープ外（Bolt 6）。

## decide・evolve

| 状態 | コマンド | 結果 |
| :--- | :--- | :--- |
| `Initial` | `PlaceOrder` | `Right(List(OrderPlaced(order)))`。出荷日は `Shipping.shipDate` で求める |
| `Placed`・`Shipped` | `PlaceOrder` | `Left(AlreadyPlaced)`（A-11） |
| `Initial` | `Ship` | `Left(NotPlaced)` |
| `Placed` | `Ship`（同じ ID） | `Right(List(OrderShipped))` |
| `Placed` | `Ship`（別の ID） | `Left(OrderIdMismatch)` |
| `Shipped` | `Ship` | `Left(AlreadyShipped)`（同じ ID）、別の ID は `OrderIdMismatch` |

`evolve` の事前条件は `canApply`（`Initial` に `OrderPlaced`、`Placed` に自分の `OrderShipped` だけ）。`decide` の事後条件が「返したイベントは順に適用できる」を保つ。

## 検証した性質（`OrderProperties`）

| 補題 | 要求 ID | 内容 |
| :--- | :--- | :--- |
| `placeOrderKeepsInvariants` | INV-02・03・BR-01 | 受付が成功すると、商品・数量・届け先はコマンドのまま、出荷日は届け日の前日 |
| `onlyPlacedCanShip` | INV-09（前半） | `Ship` が通るのは受注済だけ |
| `noReshipRightAfterShip` | INV-09（後半の 1 手分） | 出荷した直後の状態に、もう一度 `Ship` は通らない |
| `shippedAtMostOnce` | INV-09（履歴全体） | 適用できるイベント列の `OrderShipped` は、状態ごとの上限（初期・受注済は 1、出荷済は 0）以下 |

## 届け日変更（Bolt 6）

- コマンド `ChangeDeliveryDate(orderId, newDate, stockEnough)`、イベント `DeliveryDateChanged(orderId, newDate, newShipDate)`、エラー `InsufficientStock(orderId, shipDate)`。`stockEnough` は、変更後の出荷日に花材が足りるかを在庫側（`projectedStock`）が判定した結果（ADR 0008）
- `decide`：`Placed` かつ `stockEnough` のときだけ `DeliveryDateChanged`（新しい出荷日 = 新しい届け日の前日）。`Shipped` では常に `AlreadyShipped`（INV-08）。不足は `InsufficientStock`（INV-11）
- `evolve`：`Placed` の受注の届け日と出荷日だけを変える。商品・数量・届け先・識別子は変えない（`changeDateKeepsOrderIdentity`）
- 検証：INV-08（`shippedOrderRejectsDateChange`）、INV-11（`changeDateOnlyWhenStockEnough`）を Stainless で証明。TLA+・SPIN との対応は [検証モデル](verification_models.md)
- 仮定：変更後の出荷日が現在日以上か（A-30）、変更回数の上限（A-35）は `decide` の外（`application` で扱う。Bolt 7）

## 未検証範囲

- 届け日の妥当性（過去日・先すぎる日）は検査しない（A-9）
- `Ship` は出荷日が来たかを検査しない（A-10）
- 商品・得意先・届け先の実在は検査しない（A-12）
- 並行する操作（同時の `Ship`）は Decider の外。Bolt 6 の TLA+・SPIN で扱う
- 日数モデルと暦（`LocalDate`）の一致は Bolt 1 の性質テストの範囲
