---
type: Design
title: "unit-purchase のドメインモデル"
description: "発注・入荷の用語と型の対応、状態遷移、decide・evolve、unit-inventory への受け渡し、検証の対応（Bolt 5）。"
tags: [design, domain-model, purchase, bolt-5]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T10:50:00Z }
sources:
  - resource: ../../development/bouquet/bolt_5_plan.md
  - resource: ../../adr/bouquet/0005-purchase-order-in-stainless.md
  - resource: https://github.com/k2works/case-study-bouquet-ai-dlc/blob/main/docs/requirements/bouquet/requirements_definition.md
---

# unit-purchase のドメインモデル

## 用語と型の対応

| 要件定義の用語 | 型 | 制約 | 守る手段 |
| :--- | :--- | :--- | :--- |
| 発注 | `PurchaseOrder` | 単品・仕入先・数量・発注日・入荷予定日・状態（情報モデル「発注」） | 型 |
| 購入単位 | `PurchaseUnit`（Bolt 2） | 1 以上 | 型 |
| リードタイム | `LeadTimeDays`（Bolt 2） | 0 以上 | 型 |
| 発注数量 | `Quantity`（Bolt 2） | 正（INV-03） | 型 |
| 発注数量の倍数（INV-04） | `PurchaseDecider.isMultiple` | `quantity % unit == 0` | `PurchaseOrder` の `require`、`placeOrder` の事後条件 |
| 入荷予定日（INV-05） | `expectedOn: Day` | `>= orderedOn + leadTime` | 同上（`meetsLeadTime`） |
| 発注の状態 | `PurchaseStatus` | `Ordered`・`Received(arrivedOn)` の 2 状態（A-25） | 型 |
| 入荷 | `ArrivalRegistered` | 数量は発注の数量どおり 1 回（A-23。分割入荷は Bolt 6） | `decide` |

## 発注の状態

```plantuml
@startuml
[*] --> Ordered : PlaceOrder / OrderPlaced
Ordered --> Received : RegisterArrival / ArrivalRegistered
Received --> [*]
@enduml
```

## decide・evolve

| コマンド | 条件 | 結果 |
| :--- | :--- | :--- |
| `PlaceOrder` | 同じ id が無く、数量が購入単位の倍数で、入荷予定日が発注日 + リードタイム以降 | `Right(List(OrderPlaced))` |
| `PlaceOrder` | 同じ id がある | `Left(DuplicateOrder)` |
| `PlaceOrder` | 倍数でない | `Left(QuantityNotMultipleOfUnit)`（倍数の検査が先） |
| `PlaceOrder` | 入荷予定日が早い | `Left(ExpectedBeforeLeadTime(最短の日))` |
| `RegisterArrival` | 発注済で、入荷日が発注日以降（A-23） | `Right(List(ArrivalRegistered(id, 入荷日, 発注の数量)))` |
| `RegisterArrival` | 存在しない／入荷済／入荷日が発注日より前 | `Left(UnknownOrder／AlreadyReceived／ArrivalBeforeOrder)` |

`evolve` は全域関数（ADR 0005）。`OrderPlaced` で発注を加え、`ArrivalRegistered` で同じ id の発注済だけを入荷済にする。

## unit-inventory への受け渡し（`Bridge`）

| 関数 | 内容 |
| :--- | :--- |
| `incomingOf(orders)` | 発注済の発注だけを `Incoming(expectedOn, quantity)` にする（入荷済は在庫のロットになるので含めない）。数量の合計は発注済の合計に等しい（Stainless） |
| `lotOf(order, arrivedOn, lotId, shelfLife)` | 入荷でできるロット。`expiresOn = arrivedOn + shelfLife`（A-13）、`available = quantity`、`reserved = 0`。`LotId` は呼び出し側が採番（A-26） |

## 仮定

A-21〜A-26 は [Bolt 5 計画](../../development/bouquet/bolt_5_plan.md) の 5 章を参照。実装で置いた追加の仮定はありません（A-23 の「入荷日が発注日より前は拒否」は計画の暫定どおり実装）。
