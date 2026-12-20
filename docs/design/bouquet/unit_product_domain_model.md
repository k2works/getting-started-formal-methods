---
type: Design
title: "unit-product のドメインモデル（用語と型の対応）"
description: "単品・商品構成の用語と Scala の型の対応、不正な値を防ぐ層（型・from・証明）の分担。Bolt 2 で実装した範囲。"
tags: [design, domain-model, unit-product, bolt-2]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T07:55:00Z }
sources:
  - resource: https://github.com/k2works/case-study-bouquet-ai-dlc/blob/main/docs/requirements/bouquet/requirements_definition.md
  - resource: ../../development/bouquet/bolt_2_plan.md
  - resource: ../../adr/bouquet/0002-value-objects-and-either-in-stainless.md
---

# unit-product のドメインモデル

実装は `apps/bouquet/domain/src/main/scala/bouquet/product/`。

## 用語と型

| 要件定義の用語 | 型 | 制約 | 防ぐ層 |
| :--- | :--- | :--- | :--- |
| 数量 | `Quantity(value: BigInt)` | 1 以上（INV-03） | `from`（外部入力）+ `require`（型の不変条件） |
| 品質維持日数 | `ShelfLifeDays` | 1 以上 | 同上 |
| 購入単位 | `PurchaseUnit` | 1 以上 | 同上 |
| リードタイム | `LeadTimeDays` | 0 以上（当日入荷を許す） | 同上 |
| 仕入先（BR-05） | `Item.supplier: SupplierId` | ちょうど 1 つ | 型（フィールドが 1 つ） |
| 単品 | `Item` | 属性がすべて正しい値オブジェクト | 型。数値からは `Item.from` |
| 商品構成（BR-04） | `Composition(product, lines)` | 空でない、同じ単品は 1 回（A-4・A-5） | `Composition.from` + `require` |
| 構成の 1 行 | `CompositionLine(item, quantity)` | 数量は正（型） | 型 |

## 不正な値を防ぐ層の分担（仮説 1 の答えの材料）

| 層 | 防げるもの | 防げないもの |
| :--- | :--- | :--- |
| 型（フィールドの型・1 つだけのフィールド） | 仕入先が 0 個・複数個（BR-05）、単品と数量の取り違え | 値の範囲 |
| `from`（`Either`） | 実行時の外部入力の範囲（正・非負）、空・重複の構成 | `from` を通さない生成（コンパイルは通る） |
| `require`（型の不変条件） | `from` を通さない生成を、Stainless の検証エラーにする | 実行時の外部入力（実行時は例外になるので、必ず `from` を通す） |
| 証明（`ensuring`） | 計算の結果が満たす性質（行数・単品の並び・数量の総和） | 暦や業務の妥当性 |

## 未検証範囲

- 品質維持日数・購入単位・リードタイム・数量に上限は設けていない（A-6）
- 単品名・商品名は持たない（A-7）
- 仕入先の存在確認は `unit-product` の外（仕入先マスタは範囲外）
