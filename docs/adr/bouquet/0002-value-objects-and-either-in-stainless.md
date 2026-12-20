---
type: ADR
title: "ADR 0002 - ドメイン層では stainless の Either・List を使い、境界で変換する"
description: "Stainless は scala.util.Either・標準 List を抽出できないので、domain では stainless.lang.Either・stainless.collection.List を使う。文字列は bigLength で扱えるが Bolt 2 では名前を持たない。"
tags: [adr, scala, stainless, value-object, bolt-2]
status: accepted
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T07:50:00Z }
sources:
  - resource: ../../development/bouquet/bolt_2_plan.md
  - resource: 0001-scala-and-stainless-versions.md
---

# ADR 0002 - ドメイン層では stainless の Either・List を使い、境界で変換する

日付: 2026-12-20

## ステータス

2026-12-20 提案、同日 k2works が承認（Bolt 2 ステップ 1 の承認ゲート）

## コンテキスト

規約（grokkingfp-excersice）は `scala.util.Either` と標準の `List` を使います。値オブジェクトの検査を `Either`、商品構成を `List` で書き、Stainless で検証できるかをスパイクで確かめました。

| 試したこと | 結果 |
| :--- | :--- |
| `stainless.lang.Either`（`Left`・`Right`）と `require` つきの case class | 抽出・検証できる |
| `stainless.collection.List` の再帰と `ensuring`（行数・総和・単品の並び） | 検証できる。非線形の積（`総和 × 花束数`）も nativez3 で Valid |
| `scala.util.Either` | 抽出エラー「`stainless.lang.Either` を使うこと」 |
| 標準の `List` | 抽出エラー「`stainless.collection.List` を使うこと」 |
| `String` の `length` | 抽出エラー（Unsupported call）。`bigLength()` なら Valid |

## 決定

1. `domain` モジュールでは `stainless.lang.Either`・`stainless.collection.List`・`stainless.lang.Option` を使う
2. `scala.util.Either`・標準 `List` への変換は、Stainless を有効にしない境界（Bolt 3 以降の `application`、テスト）に置く。`List.fromScala`・`toScala` が使える
3. 外部入力は各値オブジェクトの `from(...): Either[ProductError, T]` で受ける。コンストラクタの `require` は、`from` を通らない不正な生成を Stainless の検証エラーにするための二重の守りとする
4. Bolt 2 では名前（文字列）を持たない。要件の属性に名前の検証は無く、必要になったら `bigLength()` で扱える

## 結果

- 規約との違いは `domain` の中だけで、ADR 0001 の例外の延長として扱える
- 型（`Quantity` など）の不変条件が事後条件の一部を肩代わりする。`requiredItems` の「各数量が正」は証明せず、`Quantity` の `require` で保たれる
- 境界で型変換が増える。Bolt 3 の `application` で確かめる（`application` の Scala 版は ADR 0001 の申し送りを参照）
