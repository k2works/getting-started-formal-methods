# 花束問題で学ぶ形式手法プログラミング（三言語比較編）

[Scala 編](../bouquet-formal-methods/index.md)・[Kotlin 編](../bouquet-formal-methods-kotlin/index.md)・[Rust 編](../bouquet-formal-methods-rust/index.md)を、同じ要求 ID の上で比べる記事です。保証の強さ、実行性能（必ず測ります）、検証と開発のコストを、実測と実コードの引用で書き、最後にレーダーチャートで評価をまとめます。

状態：**執筆前**。実測の準備（Bolt C0）まで済んでいます。計画は、リポジトリの外の「三言語比較記事の執筆計画」にあります。

| 章 | 題材 | 状態 |
| :-- | :-- | :-- |
| [序 三言語の比べ方](chapter-00.md) | 比べ方と、準備の結果（出力ハッシュの一致） | 骨組みのみ |
| 第 1〜7 章・付録 A・B | 保証の階段、型、証明、並行、パフォーマンス、開発体験、評価 | 未着手 |

実装は、[apps/benchmark-scala](https://github.com/k2works/getting-started-formal-methods/tree/main/apps/benchmark-scala)・[apps/benchmark-kotlin](https://github.com/k2works/getting-started-formal-methods/tree/main/apps/benchmark-kotlin)・[apps/benchmark-rust](https://github.com/k2works/getting-started-formal-methods/tree/main/apps/benchmark-rust) にあります。既存の 3 つの実装は、変えていません。
