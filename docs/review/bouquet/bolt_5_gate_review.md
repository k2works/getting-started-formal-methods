---
type: Review
title: "Bolt 5 承認ゲート - 発注・入荷と INV-04・05 の証明レビュー"
description: "placeOrder の事後条件が何を保証するか、型の require との分担、evolve が不変条件を保つ理由、分割入荷が未検証であることを、レビュー担当が自分の言葉で説明できるかの確認記録。"
tags: [review, bolt-5, stainless, approval-gate]
status: approved
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T10:55:00Z }
sources:
  - resource: ../../development/bouquet/bolt_5_plan.md
  - resource: ../../design/bouquet/unit_purchase_domain_model.md
  - resource: ../../adr/bouquet/0005-purchase-order-in-stainless.md
---

# Bolt 5 承認ゲート - 発注・入荷と INV-04・05 の証明レビュー

リスク R-08 への対応です。下書きを読み、自分の言葉で言い直せたら確認欄にチェックを付けます。チェックを付けるのは人です。

## 対象

`apps/bouquet/domain/src/main/scala/bouquet/purchase/`。中心は次の 3 つです。

```scala
final case class PurchaseOrder(..., unit: PurchaseUnit, leadTime: LeadTimeDays, orderedOn: Day, expectedOn: Day, status: PurchaseStatus):
  require(quantity.value % unit.value == 0 && expectedOn.value >= orderedOn.value + leadTime.value)  // INV-04・05

def placeOrder(c: PlaceOrder): Either[PurchaseError, PurchaseOrder] = ...ensuring(res =>
  res.isRight == (isMultiple(...) && meetsLeadTime(...)) && ...)   // 受理 ⇔ INV-04・05

def evolve(state: List[PurchaseOrder], event: PurchaseEvent): List[PurchaseOrder]   // 全域関数
```

## 説明の下書き

- **`placeOrder` の事後条件が保証すること**: 受理されるのは、数量が購入単位の倍数で、入荷予定日が発注日 + リードタイム以降のときだけ（INV-04・05）。その 2 つを満たす入力は必ず受理される（過剰に拒否しない）。受理された発注は `Ordered` で始まる
- **型の `require` との分担**: INV-04・05 は発注の不変条件なので `PurchaseOrder` の `require` に入れた。発注時点の購入単位とリードタイムを発注が持つので、`Item` が後で変わっても整合する。事後条件は「受理 ⇔ 条件」を示し、`require` は「発注が作られたら条件が成り立つ」を保つ。二重に書いたのではなく、前者は判断の正しさ、後者は状態の正しさ
- **`evolve` が不変条件を保つ理由**: 入荷は `copy(status = …)` だけで、数量・購入単位・日付を変えない。`copy` も `require` の検証条件になり、Stainless が Valid にした。`markReceived` は件数と数量の合計を変えないことも証明した
- **在庫との接続**: `incomingOf` は発注済だけを入荷予定にし、数量の合計が発注済の合計に等しいことを証明した（入荷済を二重に数えない）。`lotOf` の品質維持期限は入荷日 + 品質維持日数（A-13）。中身の正しさは Stainless でなく例示テストで確かめた
- **Stainless が保証しないこと**: 入荷日が入荷予定日と違うときの扱い（A-23）、分割入荷・数量違い（未確定事項 9、Bolt 6 の TLA+）、発注済がいずれ入荷済になること（L-02、公平性が要るので TLA+）。コマンド列の性質は ScalaCheck（購入単位 1〜12、リードタイム 0〜10、発注 ID 1〜4、コマンド 0〜12 件）の範囲だけ
- **Red の確認**: 検査をしない仮実装で class invariant が INVALID（反例：購入単位 8366・数量 1）。`>=` を `>` にする変異で、境界の例示テストと性質テスト 4 件が落ちた
- **逸脱**: 例示テストを実装より先に書く順を守れなかった（Bolt 3・4 に続き 3 回目）。Red は事後条件で確かめた

## 確認項目

- [x] `placeOrder` の事後条件（受理 ⇔ INV-04・05、過剰に拒否しない）を説明できる
- [x] `PurchaseOrder` の `require` と事後条件の分担を説明できる。ADR 0005 を了承できる
- [x] `evolve` が不変条件を保つ理由（`copy` と `require`、`markReceived` の補題）を説明できる
- [x] 分割入荷・入荷日のずれ（A-23）・L-02 が未検証で、Bolt 6 に残ることを理解した
- [x] 機能設計（`unit_purchase_domain_model.md`）と仮定 A-21〜A-26 を、要件定義と照らして確かめた（計画の承認時に暫定どおりで了承済み）
- [x] 実装を先に書いた逸脱（Red はテストでなく事後条件で確認）を評価した

## 結果

承認（2026-12-20、k2works。「マージ」「確定」）。確認欄の全項目と ADR 0005、実装を先に書いた逸脱の扱いを k2works が了承した。逸脱への対処（Red は事後条件でもよいとするルール改定）は Bolt 6 の計画で決める。
