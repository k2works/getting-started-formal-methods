---
type: Review
title: "Bolt 1 承認ゲート - 出荷日算出の証明レビュー"
description: "shipDate の事後条件と日数モデルの前提を、レビュー担当が自分の言葉で説明できるかを確かめるための記録。説明の下書きと確認項目。"
tags: [review, bolt-1, stainless, approval-gate]
status: approved
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T07:25:00Z }
sources:
  - resource: ../../development/bouquet/bolt_1_plan.md
  - resource: ../../adr/bouquet/0001-scala-and-stainless-versions.md
---

# Bolt 1 承認ゲート - 出荷日算出の証明レビュー

リスク R-08（AI が生成した証明を理解しないまま通す）への対応です。AI が書いた説明の下書きを読み、自分の言葉で言い直せたら、確認欄にチェックを付けます。チェックを付けるのは人です。

## 対象

`apps/bouquet/domain/src/main/scala/bouquet/order/Shipping.scala` の `shipDate`

```scala
def shipDate(delivery: DeliveryDate): ShipDate = {
  ShipDate(Day(delivery.day.value - 1))
}.ensuring(res => res.day.value + 1 == delivery.day.value)
```

## 説明の下書き

- **事前条件（`require`）は無い**。`shipDate` は全域関数で、どんな届け日にも出荷日を返す。届け日として受け付けられるか（過去日、休業日など）はここでは見ない。Bolt 3 で扱う
- **事後条件（`ensuring`）が INV-02 そのもの**。出荷日の日数に 1 を足すと届け日の日数になる、つまり出荷日は届け日の前日である。引き算ではなく足し算で書いたのは、証明の式を単純にするため
- **証明が保証すること**: `BigInt` の日数モデルの上では、任意の届け日で事後条件が成り立つ。反例を探した Z3 が見つけられなかった（Valid）
- **証明が保証しないこと**: 日数が本物の暦と対応していること。これは ScalaCheck で 1900〜2200 年の範囲だけ確かめた。範囲の外と、休業日による前倒しは未検証
- **Red の確認**: 本体を `ShipDate(delivery.day)` にすると、Stainless は反例 `DeliveryDate(Day(0))` を出して INVALID になった。事後条件が空振りしていないことの証拠

## 確認項目

- [x] `ensuring` の式を、「出荷日は届け日の前日」という業務ルール（BR-02）に結び付けて説明できる
- [x] 証明が保証する範囲（日数モデルの上）と、テストでしか確かめていない範囲（暦との一致、1900〜2200 年）の違いを説明できる
- [x] 事前条件が無い理由と、届け日の妥当性を Bolt 3 に回す判断に納得できる
- [x] ADR 0001 で規約から外れた範囲（`domain` の Scala と sbt の版）を了承できる
- [x] 仮定 A-1（休業日による出荷日の前倒しは無い）を、要件定義と照らして確かめた（2026-12-20 k2works が確認）

## 結果

承認（2026-12-20、k2works）。確認欄の全項目を k2works が確認した。
