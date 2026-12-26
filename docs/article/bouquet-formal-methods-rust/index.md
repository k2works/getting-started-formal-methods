# 花束問題で学ぶ形式手法プログラミング（Rust 版）

花束 WEB ショップの受注・在庫・発注・出荷を題材に、形式手法を手で動かして学ぶ連載の Rust 版です。Verus による証明、Kani による有界モデル検査、proptest による性質テストを使い分け、**何が保証され、何が保証されないか**を要求 ID ごとに言えるようになることを目指します。Scala 版（[花束問題で学ぶ形式手法プログラミング](../bouquet-formal-methods/index.md)）と題材・要求 ID を共有します。

状態：公開可です（序・第 1〜10 章・付録 A/B。Bolt R-F まで）。FEFO・INV-12 は第 4 章にあります。在庫ストリームをまたぐ追記と読み取りモデルは未実装です（序・第 10 章）。

他の言語との比較は、[Scala 編](../bouquet-formal-methods/index.md)・[Kotlin 編](../bouquet-formal-methods-kotlin/index.md)・[Souther 編](../bouquet-formal-methods-souther/index.md)と、三言語を実測で比べた[比較編](../bouquet-formal-methods-compare/index.md)にあります。

自分のプロジェクトに導入する手順は、[導入ガイド（Rust）](../bouquet-formal-methods-guide/rust.md)にあります。

## 読み方

- 読者は、Rust の基本（所有権・`enum`・`Result`）と cargo が読める人です。形式手法の知識は要りません
- 記事のコードは、リポジトリの実装から機械で差し込み、件数は保存した実行結果と照合しています（`gulp article:check --series=rust`）。写経すると、同じ結果になるはずです
- 実装は [apps/bouquet-rust](https://github.com/k2works/getting-started-formal-methods/tree/main/apps/bouquet-rust) にあります

## 目次

| 章 | 題材 | 状態 |
| :-- | :-- | :-- |
| [序 花束問題と保証の地図](chapter-00.md) | 題材、要求 ID、ツールの使い分け | 公開可 |
| [第 1 章 環境と最初の証明](chapter-01.md) | 出荷日は届け日の前日（INV-02）。`i64::MIN` の穴 | 公開可 |
| [第 2 章 値オブジェクトと Result](chapter-02.md) | 数量は正（INV-03）。掛け算の端と補題 | 公開可 |
| [第 3 章 Decider と状態遷移](chapter-03.md) | 出荷は多くて 1 回（INV-09）。型で防げる範囲と、Verus の帰納 | 公開可 |
| [第 4 章 在庫とロット](chapter-04.md) | 総量は変わらない、使えないロットには触らない（INV-01・06・07）。ループの証明と、Kani が見逃す誤実装 | 公開可 |
| [第 5 章 発注と購入単位](chapter-05.md) | 倍数と入荷予定日（INV-04・05）。足し算の桁あふれは、proptest が見逃し Kani・Verus が見つける | 公開可 |
| [第 6 章 Kani で「全部試す」](chapter-06.md) | 区切りの 3 種類、時間の増え方、書かなかった表明は見えない | 公開可 |
| [第 7 章 「いつかは起きる」を調べる](chapter-07.md) | 活性は Verus に言えない。モデルの前提の置き場所と、TLC の反例を decide に流すトレース照合（L-01・02） | 公開可 |
| [第 8 章 SPIN と loom で競合を調べる](chapter-08.md) | 二重に引き当てない、行き詰まらない（INV-08・10・15）。型が防がない check-then-act、`Mutex` の取り直し、ロックの順序 | 公開可 |
| [第 9 章 イベントストアと楽観的排他](chapter-09.md) | 版の照合を Verus で証明、同時の書き手を loom で調べる。変更回数の上限（A-35）は `CommandHandler` | 公開可 |
| [第 10 章 検証報告書を書く](chapter-10.md) | 全要求 ID の結果と、保証されないこと。未実装も書く | 公開可 |
| [付録 A 環境構築の落とし穴](appendix-a.md) | Verus・SPIN のソースビルド、Kani・loom の落とし穴 | 公開可 |
| [付録 B AI-DLC の記録](appendix-b.md) | Bolt R0〜R-F と、人が決めたこと | 公開可 |

## 記号表

| 記号 | 意味 |
| :-- | :-- |
| INV-nn | 業務の不変条件（要求 ID）。常に成り立つべきこと |
| L-nn | 活性（Liveness）の要求。いずれ起きるべきこと |
| BR-nn | 要件定義の業務ルール |
