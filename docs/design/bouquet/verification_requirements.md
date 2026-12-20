---
type: Design
title: "要求 ID 一覧と検証状況"
description: "業務不変条件（INV・L）ごとの検証対象・前提・結果・反例・未検証範囲。Bolt ごとに行を埋める。"
tags: [design, formal-methods, verification]
status: draft
generated: { by: claude-code/claude-opus-5-5, at: 2026-12-20T07:10:00Z }
sources:
  - resource: ../../development/bouquet/learning_development_plan.md
---

# 要求 ID 一覧と検証状況

要求の定義は [学習・開発計画](../../development/bouquet/learning_development_plan.md) の 6 章を正とします。この一覧は検証の結果だけを持ちます。

| ID | 検証対象 | 手段 | 前提 | 結果 | 反例 | 未検証範囲 | Bolt |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| INV-02 | `bouquet.order.Shipping.shipDate`（`apps/bouquet/domain`） | Stainless 0.11.5（事後条件 `res.day.value + 1 == delivery.day.value`） | 日付は 1970-01-01 からの日数（`BigInt`）。休業日による前倒しは無い | Valid（nativez3） | 仮実装で 1 件（`DeliveryDate(Day(0))`）。実装後は無し | 日数モデルと暦（`LocalDate`）の一致は証明ではなく性質ベーステスト（1900〜2200 年）でだけ確かめた | 1 |
| INV-03（数量が正である範囲） | `bouquet.product.Quantity`、`Composition.requiredItems`（`apps/bouquet/domain`） | 型（`require` と `from` の `Either`）、Stainless 0.11.5（事後条件：行数・単品の並び・数量の総和 = 構成の総和 × 花束数）、ScalaCheck | 数量は `BigInt`。構成は空でなく単品の重複が無い（仮定 A-4・A-5）。数値の上限は設けない（A-6） | Valid（nativez3）。例示テスト・性質テスト緑 | 仮実装（構成をそのまま返す）で 1 件（花束 2 個・数量 1 の 1 行） | 「1 受注 = 1 届け先 = 1 商品」は受注の構造なので Bolt 3。性質テストは数量 1〜1000・行数 1〜8・花束数 1〜100 の範囲だけ | 2 |

その他の ID は未着手です。
