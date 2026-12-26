# 花束問題で学ぶ形式手法プログラミング

花束 WEB ショップの受注・在庫・発注・出荷を題材に、形式手法を手で動かして学ぶ連載です。Scala 3 と Stainless による証明、ScalaCheck の性質テスト、TLA+（TLC）と SPIN による設計の検証を使い分け、**何が保証され、何が保証されないか**を要求 ID ごとに言えるようになることを目指します。

状態：序・第 1〜10 章・付録 A・B を公開。全体レビュー（[報告書](../../review/bouquet/article_review_2026-12-23.md)）への対応中。計画は [outline](outline.md) にあります。

他言語・他の道具との比較は、[Kotlin 編](../bouquet-formal-methods-kotlin/index.md)・[Rust 編](../bouquet-formal-methods-rust/index.md)・[Souther 編](../bouquet-formal-methods-souther/index.md)と、三言語を実測で比べた[比較編](../bouquet-formal-methods-compare/index.md)にあります。

自分のプロジェクトに導入する手順は、[導入ガイド（Scala）](../bouquet-formal-methods-guide/scala.md)にあります。

## 読み方

- 読者は、Scala の基本構文と sbt が読める人です。形式手法の知識は要りません
- 記事のコードは、リポジトリの実装から機械で差し込み、件数は記録と CI のログで照合しています（`gulp article:check`）。実行結果は、保存した出力です。写経して、同じ結果になるはずです。ただし、TLC の状態数など、実行のたびに変わる値があります（章に書きました）
- 実装は [apps/bouquet](https://github.com/k2works/getting-started-formal-methods/tree/main/apps/bouquet) にあります

## 目次

| 章 | 題材 | 状態 |
| :-- | :-- | :-- |
| [序 花束問題と保証の地図](chapter-00.md) | 題材、要求 ID、ツールの使い分け | 公開 |
| [第 1 章 環境と最初の証明](chapter-01.md) | 出荷日は届け日の前日（INV-02） | 公開 |
| [第 2 章 値オブジェクトと Either](chapter-02.md) | 数量は正（INV-03）、`from` と型の不変条件 | 公開 |
| [第 3 章 Decider と状態遷移](chapter-03.md) | 出荷は多くて 1 回（INV-09） | 公開 |
| [第 4 章 在庫とロット](chapter-04.md) | 数は減らない、使えないロットは触らない（INV-01・06・07・12）。終わらない証明を補題に分ける | 公開 |
| [第 5 章 発注と購入単位](chapter-05.md) | 倍数でなければ発注できない（INV-04・05）。Stainless が見ないもの | 公開 |
| [第 6 章 TLA+ で届け日変更を調べる](chapter-06.md) | 出荷済の届け日は変わらない、変更後も在庫が足りる（INV-08・11）。設計の段階で反例を見つける | 公開 |
| [第 7 章 「いつかは起きる」を調べる](chapter-07.md) | 受注済はいつか出荷済、発注済はいつか入荷済（L-01・02）。公平性という前提 | 公開 |
| [第 8 章 SPIN で同時に動く処理の競合を調べる](chapter-08.md) | 二重に引き当てない、行き詰まらない（INV-08・10・15）。排他・`atomic`・ロックの順序 | 公開 |
| [第 9 章 Event Sourcing と楽観的排他](chapter-09.md) | 「atomic」という前提を実装で守る。同時の引当・再送（INV-10・13・14） | 公開 |
| [第 10 章 検証報告書を書く](chapter-10.md) | 何を保証し、何を保証しないか。書き漏らしを検査で見つける | 公開 |
| [付録 A 環境構築の落とし穴](appendix-a.md) | 再現した症状と、筆者の環境で起きたこと | 公開 |
| [付録 B AI-DLC の記録](appendix-b.md) | Bolt ごとの計画・報告・承認ゲート・ADR への案内 | 公開 |

## 記号表

| 記号 | 意味 |
| :-- | :-- |
| INV-nn | 業務の不変条件（要求 ID）。常に成り立つべきこと |
| L-nn | 活性（Liveness）の要求。いずれ起きるべきこと |
| BR-nn | 要件定義の業務ルール |
| A-nn | 暫定の仮定（[仮定一覧](https://github.com/k2works/getting-started-formal-methods/blob/main/aidlc/spaces/default/knowledge/documents/bouquet/%E4%BB%AE%E5%AE%9A%E4%B8%80%E8%A6%A7_A-1_A-46.md)）。付録 A の節は「落とし穴 n」と呼ぶ |
| C-nn | TLC・実装の検証で見つかった反例（C-01〜C-07） |
| S-nn | SPIN の検証で見つかった反例（S-01〜S-03） |
| ADR nnnn | 設計判断の記録（一覧は[付録 B](appendix-b.md)） |
