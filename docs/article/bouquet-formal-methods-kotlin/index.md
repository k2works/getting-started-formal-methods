# 花束問題で学ぶ形式手法プログラミング（Kotlin 編）

[Scala 編](../bouquet-formal-methods/index.md)と同じ題材（花束 WEB ショップの受注・在庫・発注・出荷）で、形式手法を Kotlin で手で動かす連載です。Scala 編の第 1〜5 章は Stainless で「どんな入力でも」を**証明**しました。Kotlin には同じ立場の証明器がないので、**型（`value class` の `require`）、bmc4j（有界モデル検査）、Kotest（性質テスト）、TLA+・SPIN（Scala 編のモデルを共有）、Lincheck（実装の並行の探索）**に受け持ちを分け、要求 ID ごとに保証の強さを書き分けます。

状態：序・第 1〜10 章・付録 A・B を執筆済み（Bolt K-A〜K-E）。全体レビューと公開が残っています。計画は [outline](outline.md) にあります。

他の言語との比較は、[Scala 編](../bouquet-formal-methods/index.md)・[Rust 編](../bouquet-formal-methods-rust/index.md)・[Souther 編](../bouquet-formal-methods-souther/index.md)と、三言語を実測で比べた[比較編](../bouquet-formal-methods-compare/index.md)にあります。

自分のプロジェクトに導入する手順は、[導入ガイド（Kotlin）](../bouquet-formal-methods-guide/kotlin.md)にあります。

## 読み方

- 読者は、Kotlin の基本構文と Gradle が読める人です。形式手法の知識は要りません
- 記事のコードは、リポジトリの実装から機械で差し込み、件数は記録と CI のログで照合しています（`gulp article:check --series=kotlin`）。実行結果は、保存した出力です。写経して、同じ結果になるはずです。ただし、反例の値など、ツールが選ぶ値は、実行のたびに変わることがあります（章に書きました）
- 実装は [apps/bouquet-kotlin](https://github.com/k2works/getting-started-formal-methods/tree/main/apps/bouquet-kotlin) にあります

## 目次

| 章 | 題材 | 状態 |
| :-- | :-- | :-- |
| [序 花束問題と保証の地図](chapter-00.md) | 題材、要求 ID、ツールの使い分け、Scala 編との違い | 執筆済み |
| [第 1 章 環境と最初の検査](chapter-01.md) | 出荷日は届け日の前日（INV-02）。`Long` の端という設計の穴 | 執筆済み |
| [第 2 章 値オブジェクトと Either](chapter-02.md) | 数量は正（INV-03）。`Long` の掛け算の桁あふれ | 執筆済み |
| [第 3 章 Decider と状態遷移](chapter-03.md) | 出荷は多くて 1 回（INV-09）。手数を区切った証明 | 執筆済み |
| [第 4 章 在庫とロット](chapter-04.md) | INV-01・06・07・12。複数ロットで証明ツールが偽の反例を返す | 執筆済み |
| [第 5 章 発注と購入単位](chapter-05.md) | INV-04・05。剰余は証明を重くする。同じ述語で検査すると見逃す | 執筆済み |
| [第 6 章 TLA+ の反例を Kotlin の約束に写す](chapter-06.md) | INV-08・11。モデルは Scala 版と共有。反例の道筋を人が写す | 執筆済み |
| [第 7 章 「いつかは起きる」は言えない](chapter-07.md) | L-01・02。bmc4j も Kotest も活性を言えない | 執筆済み |
| [第 8 章 Lincheck で競合を見つける](chapter-08.md) | INV-10。二重引当と行き詰まり。既定のシナリオでは見つからない | 執筆済み |
| [第 9 章 Event Sourcing と楽観的排他](chapter-09.md) | INV-10・14、A-35。期待バージョンが二重引当を防ぐ | 執筆済み |
| [第 10 章 検証報告書を書く](chapter-10.md) | 要求 ID ごとの水準。Scala 編との保証の差 | 執筆済み |
| [付録 A 環境構築の落とし穴](appendix-a.md) | Maven ミラー、LC_ALL、Lincheck の JVM オプション | 執筆済み |
| [付録 B AI-DLC の記録](appendix-b.md) | Bolt K の計画・決定・学び | 執筆済み |

## 記号表

Scala 編の[記号表](../bouquet-formal-methods/index.md)と同じです（INV-nn は不変条件、L-nn は活性、BR-nn は要件定義の業務ルール、A-nn は暫定の仮定、C-nn・S-nn は反例）。
