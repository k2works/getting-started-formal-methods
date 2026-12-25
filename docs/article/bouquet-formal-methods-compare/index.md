# 花束問題で学ぶ形式手法プログラミング（三言語比較編）

[Scala 編](../bouquet-formal-methods/index.md)・[Kotlin 編](../bouquet-formal-methods-kotlin/index.md)・[Rust 編](../bouquet-formal-methods-rust/index.md)を、同じ要求 ID の上で比べる記事です。保証の強さ、実行性能（必ず測ります）、検証と開発のコストを、実測と実コードの引用で書き、最後にレーダーチャートで評価をまとめます。

状態：序・第 1〜7 章・付録 A・B を公開しています。全章・付録の執筆が終わっています（Bolt C0〜C-D）。計画は、リポジトリの外の「三言語比較記事の執筆計画」にあります。

同じ題材の他の連載：[Souther 編](../bouquet-formal-methods-souther/index.md)（比較の対象外。業務ルールの言語）。

| 章 | 題材 | 状態 |
| :-- | :-- | :-- |
| [序 三言語の比べ方](chapter-00.md) | 比べ方、公平性のルール、測定環境 | 執筆済み |
| [第 1 章 保証の階段](chapter-01.md) | 17 件の要求 ID の、最も強い保証 | 執筆済み |
| [第 2 章 型で守る](chapter-02.md) | 数量・ロット | 執筆済み |
| [第 3 章 証明で守る](chapter-03.md) | 出荷日（INV-02）と、見つかった穴 | 執筆済み |
| [第 4 章 並行](chapter-04.md) | 二重引当をどこまで機械が見つけるか、排他の実行時間（W5） | 執筆済み |
| [第 5 章 パフォーマンス](chapter-05.md) | 引当・受注・イベント再生・並行の実測、メモリと起動 | 執筆済み |
| [第 6 章 開発体験](chapter-06.md) | 検証の時間、記述量、ツールの手間 | 執筆済み |
| [第 7 章 評価](chapter-07.md) | 7 つの軸のレーダーチャート | 執筆済み |
| [付録 A](appendix-a.md)・[付録 B](appendix-b.md) | 再現手順、採点式と用語 | 執筆済み |

実装は、[apps/benchmark-scala](https://github.com/k2works/getting-started-formal-methods/tree/main/apps/benchmark-scala)・[apps/benchmark-kotlin](https://github.com/k2works/getting-started-formal-methods/tree/main/apps/benchmark-kotlin)・[apps/benchmark-rust](https://github.com/k2works/getting-started-formal-methods/tree/main/apps/benchmark-rust) にあります。既存の 3 つの実装は、変えていません。
