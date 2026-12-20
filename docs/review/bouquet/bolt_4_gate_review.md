---
type: Review
title: "Bolt 4 承認ゲート - ロット在庫の引当・在庫推移と INV-01・06・07・12 の証明レビュー"
description: "allocate の事後条件が何を保証するか、全域の evolve と型の不変条件の分担、INV-12 のうち Stainless が保証する範囲と ScalaCheck に残した範囲を、レビュー担当が自分の言葉で説明できるかの確認記録。"
tags: [review, bolt-4, stainless, approval-gate]
status: approved
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T10:00:00Z }
sources:
  - resource: ../../development/bouquet/bolt_4_plan.md
  - resource: ../../design/bouquet/unit_inventory_domain_model.md
  - resource: ../../adr/bouquet/0004-lot-inventory-in-stainless.md
---

# Bolt 4 承認ゲート - ロット在庫の引当・在庫推移と INV-01・06・07・12 の証明レビュー

リスク R-08 への対応です。下書きを読み、自分の言葉で言い直せたら確認欄にチェックを付けます。チェックを付けるのは人です。

## 対象

`apps/bouquet/domain/src/main/scala/bouquet/inventory/`。中心は次の 3 つです。

```scala
def allocate(lots: List[Lot], shipDate: Day, need: BigInt): (List[Lot], List[Pick]) = {
  require(need >= 0 && need <= usableAvailable(lots, shipDate))
  ...
}.ensuring(res =>
  totalOf(res._1) == totalOf(lots) &&                                   // INV-07 総量は変わらない
  sumPicks(res._2) == need &&                                           // 引当は要求数量ちょうど
  usableAvailable(res._1, shipDate) == usableAvailable(lots, shipDate) - need &&
  unusable(res._1, shipDate) == unusable(lots, shipDate)                // INV-06 使えないロットは変わらない
)

def evolve(stock: Stock, event: InventoryEvent): Stock   // 全域関数。適用できないイベントは状態を変えない

def projectionStep(...): Unit   // 予定在庫の漸化式（INV-12）
```

## 説明の下書き

- **`allocate` の事後条件が保証すること**: 総量（利用可能 + 引当済）が引当の前後で変わらない（INV-07）、返した `picks` の合計が要求数量と等しい、出荷日に使える利用可能数量がちょうど要求数量だけ減る、期限切れ・入荷前のロットは 1 つも変わらない（INV-06）。数量が負にならないこと（INV-01）は、事後条件ではなく `Lot` の `require` が守り、Stainless が `Lot` を作る箇所すべてで検証条件として確かめる
- **全域の `evolve` と ADR 0003 との違い**: Bolt 3 は「適用できるイベントだけ」を事前条件にした。在庫では、その事前条件を `decide` の結果について証明するのが重く終わらなかったので、`evolve` を全域にした。適用できないイベントは状態を変えず、INV-01・06・07 はどんなイベントを渡しても成り立つ。代わりに、`decide` の結果が想定どおりに反映されること（`evolve` の結果が `allocate` の返したロットと一致すること）は、Stainless ではなく ScalaCheck で確かめている
- **INV-12 で Stainless が保証すること**: 予定在庫の定義と、1 日進めたときの漸化式（その日の入荷・出庫・廃棄の分だけ増減する）。保証しないこと：0 日目の値と日ごとの畳み込みの一致（ScalaCheck）、入荷予定・出庫予定の中身が正しいこと（Bolt 5・6）
- **FEFO は証明していない**: 期限の近いロットから使うことは、期限の昇順を前提にする証明が終わらなかったため、ScalaCheck の性質（引当で選ばれたロットの期限が昇順）でだけ確かめた。並びが崩れても INV-01・06・07 は成り立つが、廃棄ロスの削減（ビジネス目標）は崩れる
- **Red の確認**: 引当済を増やさない実装にすると `allocate` の事後条件が INVALID で、反例は「利用可能 15092・引当済 31111・要求 14212 のロット 1 つ」。FEFO の並びを逆にする変異では、例示テストと性質テスト 5 件が落ちた

## 確認項目

- [x] `allocate` の事後条件が保証する 4 つ（総量・引当数量・使える利用可能数量・使えないロット）を、INV-06・07 と対応させて説明できる
- [x] `Lot` の `require`（INV-01）と事後条件の分担を説明できる（型で守れるものを事後条件に重ねない）
- [x] `evolve` を全域関数にした理由と、失うもの（`decide` の結果の反映は ScalaCheck）を説明できる。ADR 0004 の変更を了承できる
- [x] INV-12 のうち、Stainless が保証する範囲（定義と漸化式）と ScalaCheck に残した範囲の違いを説明できる
- [x] FEFO が証明されていないことと、その影響範囲を理解した
- [x] 機能設計（`unit_inventory_domain_model.md`）と仮定 A-13〜A-20 を、要件定義と照らして確かめた（A-13〜A-19 は計画の承認時に暫定どおりで了承済み。A-20 は実装時に置いた仮定で、確認が要る）

## 結果

承認（2026-12-20、k2works。「確定してマージ」）。確認欄の全項目と ADR 0004 の変更、仮定 A-20 を k2works が了承した。
