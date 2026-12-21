# 花束問題で学ぶ形式手法プログラミング

花束 WEB ショップの受注・在庫・発注・出荷を題材に、形式手法を手で動かして学ぶ連載です。Scala 3 と Stainless による証明、ScalaCheck の性質テスト、TLA+（TLC）と SPIN による設計の検証を使い分け、**何が保証され、何が保証されないか**を要求 ID ごとに言えるようになることを目指します。

状態：執筆中（序と第 1〜3 章を公開）。計画は [outline](outline.md) にあります。

## 読み方

- 読者は、Scala の基本構文と sbt が読める人です。形式手法の知識は要りません
- 記事のコード・実行結果・件数は、リポジトリの実装から機械で差し込んでいます（`gulp article:check`）。写経して同じ結果になるはずです
- 実装は [apps/bouquet](https://github.com/k2works/getting-started-formal-methods/tree/main/apps/bouquet) にあります

## 目次

| 章 | 題材 | 状態 |
| :-- | :-- | :-- |
| [序 花束問題と保証の地図](chapter-00.md) | 題材、要求 ID、ツールの使い分け | 公開 |
| [第 1 章 環境と最初の証明](chapter-01.md) | 出荷日は届け日の前日（INV-02） | 公開 |
| [第 2 章 値オブジェクトと Either](chapter-02.md) | 数量は正（INV-03）、`from` と型の不変条件 | 公開 |
| [第 3 章 Decider と状態遷移](chapter-03.md) | 出荷は多くて 1 回（INV-09） | 公開 |
| 第 4〜10 章・付録 A・B | [outline](outline.md) を参照 | 執筆予定 |

## 記号表

| 記号 | 意味 |
| :-- | :-- |
| INV-nn | 業務の不変条件（要求 ID）。常に成り立つべきこと |
| L-nn | 活性（Liveness）の要求。いずれ起きるべきこと |
| BR-nn | 要件定義の業務ルール |
| A-nn | 暫定の仮定 |
| C-nn | 検証で見つかった反例 |
