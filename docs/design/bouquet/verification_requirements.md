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
| INV-02（受注の受付経由） | `OrderDecider.decide`（`PlaceOrder`）、`OrderProperties.placeOrderKeepsInvariants` | `Order` の `require`、Stainless 0.11.5 の補題、ScalaCheck | 日数モデル（Bolt 1）。受付日の検査なし（A-9） | Valid（nativez3）。性質テスト緑 | — （`shipDate` 単体の Red は Bolt 1 で確認。受注経由で壊す確認は未実施） | 届け日の妥当性（A-9）。性質テストは届け日 1900〜2200 年ごろ | 3 |
| INV-03（受注の構造と数量） | `Order`（商品・届け先が 1 つずつ）、`PlaceOrder`、`placeOrderKeepsInvariants` | 型、`Quantity.from`、Stainless 0.11.5、ScalaCheck | 受注は `Quantity` を持つ（A-8）。商品・届け先の実在は検査しない（A-12） | Valid（nativez3）。性質テスト緑 | — | 数量 1〜1000 の範囲だけ性質テスト | 3 |
| INV-09（受注済だけが出荷でき、2 回出荷されない） | `OrderDecider.decide`・`evolve`、`OrderProperties`（`onlyPlacedCanShip`・`noReshipRightAfterShip`・`shippedAtMostOnce`） | Stainless 0.11.5（遷移と、適用できるイベント列の帰納）、ScalaCheck（拒否を含むコマンド列） | `Ship` に日付の検査なし（A-10）。再送は `AlreadyPlaced`（A-11） | Valid（nativez3、補題なし）。性質テスト緑 | `Shipped` で `Ship` が通る実装にすると `decide` の事後条件が INVALID（反例：出荷済の受注） | コマンド列の長さ 0〜10・受注 ID 1〜3。並行する操作は TLA+・SPIN（Bolt 6）に残す | 3 |

その他の ID は未着手です。
