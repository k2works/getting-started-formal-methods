---
type: Review
title: "Bolt 2 承認ゲート - 値オブジェクトと必要数量の証明レビュー"
description: "from と require の役割分担、requiredItems の事後条件、Stainless が保証する範囲を、レビュー担当が自分の言葉で説明できるかを確かめるための記録。説明の下書きと確認項目。"
tags: [review, bolt-2, stainless, approval-gate]
status: approved
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T08:00:00Z }
sources:
  - resource: ../../development/bouquet/bolt_2_plan.md
  - resource: ../../design/bouquet/unit_product_domain_model.md
  - resource: ../../adr/bouquet/0002-value-objects-and-either-in-stainless.md
---

# Bolt 2 承認ゲート - 値オブジェクトと必要数量の証明レビュー

リスク R-08 への対応です。下書きを読み、自分の言葉で言い直せたら確認欄にチェックを付けます。チェックを付けるのは人です。

## 対象

`apps/bouquet/domain/src/main/scala/bouquet/product/`。中心は次の 2 つです。

```scala
final case class Quantity(value: BigInt):
  require(value > 0)
object Quantity:
  def from(value: BigInt): Either[ProductError, Quantity] =
    if value > 0 then Right(Quantity(value)) else Left(ProductError.NonPositiveQuantity)

def scale(lines: List[CompositionLine], bouquets: Quantity): List[CompositionLine] = { ... }
  .ensuring(res =>
    res.size == lines.size &&
      itemIds(res) == itemIds(lines) &&
      totalQuantity(res) == totalQuantity(lines) * bouquets.value)
```

## 説明の下書き

- **`from` と `require` の分担**: `from` は実行時に入ってくる外部入力を `Either` で受ける。`require` は「`from` を通さずに `Quantity(0)` と書く」コードを Stainless の検証エラーにする守り。実行時の外部入力に `require` だけを頼ると例外になるので、入口は必ず `from`
- **事後条件の意味**: 花束を n 個作るときの必要数量は、行数も単品の並びも構成のままで、数量の総和が構成の総和の n 倍になる。各数量が正であることは、`Quantity` の型の不変条件が保つので事後条件には書いていない
- **証明が保証すること**: `BigInt` と `stainless.collection.List` の上で、任意の構成と花束数について事後条件が成り立つ（nativez3 で Valid、補題なし）
- **証明が保証しないこと**: 構成が業務として妥当か（重複なし・空でないのは `require` と `from` の仮定 A-4・A-5）、数量の上限（A-6）、単品名、`scala.util.Either`・標準 `List` との変換（境界は Bolt 3 以降）
- **Red の確認**: 本体を `lines` のままにすると INVALID で、反例は花束 2 個・数量 1 の 1 行の構成

## 確認項目

- [x] `from` と `require` の役割分担を、「外部入力」と「プログラム内の生成」の違いで説明できる
- [x] `requiredItems` の事後条件を、「花束 n 個に必要な数量」という業務の言葉で説明できる
- [x] 証明が保証する範囲と、テスト・仮定でしか確かめていない範囲（A-4〜A-6、性質テストの範囲）の違いを説明できる
- [x] ADR 0002（stainless の `Either`・`List` を使い、境界で変換する）を了承できる
- [x] 仮定 A-4〜A-7 を、要件定義と照らして確かめた（2026-12-20 に暫定どおりで了承済み）

## 結果

承認（2026-12-20、k2works）。確認欄の全項目を k2works が確認した。
