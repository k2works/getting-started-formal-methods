# 序 三言語の比べ方（執筆前の骨組み）

この連載は、花束問題を Scala・Kotlin・Rust で書いた 3 つの連載（[Scala 編](../bouquet-formal-methods/index.md)・[Kotlin 編](../bouquet-formal-methods-kotlin/index.md)・[Rust 編](../bouquet-formal-methods-rust/index.md)）を、同じ要求 ID の上で比べます。保証の強さ、実行性能、検証と開発のコストを、実測と実コードの引用で書きます。

本文は未執筆です。いまあるのは、実測の準備（Bolt C0）の結果だけです。

## 準備の結果：出力ハッシュの一致

三言語の `allocate`（FEFO 引当）に同じ入力を与え、出力のハッシュが共通の期待値と一致することを、計測の前提にしています。一致を確かめた規模は、次のとおりです。

| 言語 | 一致を確かめた規模（ロットの件数） |
| :-- | :-- |
| Scala | 10,1000,10000 |
| Kotlin | 10,1000,10000,100000 |
| Rust | 10,1000,10000,100000 |

Scala は 100000 を確かめていません。再帰が深く、10 分以上かかっても終わらなかったためです（[Bolt C0 報告書](bolt_c0_report.md)）。
