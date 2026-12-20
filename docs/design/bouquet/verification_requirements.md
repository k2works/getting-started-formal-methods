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

その他の ID は未着手です。
