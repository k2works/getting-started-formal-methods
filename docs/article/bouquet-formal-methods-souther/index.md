# 花束問題で学ぶ形式手法プログラミング（Souther 編）

[Scala 編](../bouquet-formal-methods/index.md)と同じ題材（花束 WEB ショップ）を、業務ルールを書く言語 [Souther](https://github.com/souther-lang/souther) で書き、**Stainless の証明と何が同じで、何が違うか**を、同じ要求 ID の上で比べる連載です。Souther は証明器ではありません。ルールを例と型の `invariant` で書き、**どの同値分割・境界値を例が踏んでいないか**をコンパイラが一覧します。保証の種類が違う、という比較が主題です。

状態：序・第 1〜7 章・付録 A・B を公開しています（全体レビューは[レビュー記録](../../review/bouquet/souther_article_review_2026-12-24.md)）。Souther に並行（スレッド）がないので、TLA+・SPIN の部分は Scala 編を参照します。

他の言語との比較は、[Kotlin 編](../bouquet-formal-methods-kotlin/index.md)・[Rust 編](../bouquet-formal-methods-rust/index.md)と、三言語を実測で比べた[比較編](../bouquet-formal-methods-compare/index.md)にあります（比較編の対象は Scala・Kotlin・Rust で、Souther は含みません）。

自分のプロジェクトに導入する手順は、[導入ガイド（Souther）](../bouquet-formal-methods-guide/souther.md)にあります。

## 読み方

- 読者は、プログラミングの基本が読める人です。Souther と形式手法の知識は要りません
- 記事のモデル（`.sou`）は、リポジトリの実装から機械で差し込み、件数は記録と CI の `souther examples --format json` で照合しています（`gulp article:check --series=souther`）。実行結果は、保存した出力です
- 実装は [apps/bouquet-souther](https://github.com/k2works/getting-started-formal-methods/tree/main/apps/bouquet-souther) にあります。Souther は 0.5 系で、版を固定しています

## 目次

| 章 | 題材 | 状態 |
| :-- | :-- | :-- |
| [序 花束問題と保証の地図](chapter-00.md) | 題材、要求 ID、Stainless と Souther の保証の違い | 執筆済み |
| [第 1 章 環境と最初のモデル](chapter-01.md) | 出荷日は届け日の前日（INV-02）。`stops` が `Date` の端を見つける | 執筆済み |
| [第 2 章 値オブジェクトと invariant](chapter-02.md) | 数量は正（INV-03）。`removeOne` の E2011 警告と、`guard` の線の上の例 | 執筆済み |
| [第 3 章 状態遷移と業務結果](chapter-03.md) | 出荷は多くて 1 回（INV-09）、出荷日は前日（INV-02 の型）。`match` の網羅と、`invariant` を破る構築（E2010） | 執筆済み |
| [第 4 章 在庫とロット](chapter-04.md) | 使える日・FEFO・予定在庫（INV-01・06・07・12）。証明の代わりに何が測れるか。`undetermined` と、型で言えなかった INV-07 | 執筆済み |
| [第 5 章 発注と購入単位](chapter-05.md) | INV-04・05。`>=` を `>` に変える変異は、境界の行がないと例を通り抜ける | 執筆済み |
| [第 6 章 外の世界は Java](chapter-06.md) | 実装を書かない behavior、`depends on`、`fake`。生成クラスを Java から呼ぶ。外の値との比較は境界が測られない | 執筆済み |
| [第 7 章 比較報告書](chapter-07.md) | 17 の要求 ID を、Scala 編の結果・Souther の結果・保証されないことで並べる | 執筆済み |
| [付録 A 環境構築の落とし穴](appendix-a.md) | JDK 25、実行ファイルの入手、`.jsa`、Maven | 執筆済み |
| [付録 B AI-DLC の記録](appendix-b.md) | Bolt・承認ゲート・仮定・学び | 執筆済み |

## 記号表

Scala 編の[記号表](../bouquet-formal-methods/index.md)と同じです（INV-nn は不変条件、BR-nn は要件定義の業務ルール、A-nn は暫定の仮定）。この連載で足した仮定は、A-S1（届け日は 2000-01-01 以降）です。

## 計画と記録

- [計画（outline）](outline.md)
- [Bolt S0 計画](bolt_s0_plan.md)・[Bolt S0 結果](bolt_s0_report.md)
- [Bolt S-A 計画](bolt_sa_plan.md)・[Bolt S-A 終了報告](bolt_sa_report.md)
- [Bolt S-B 計画](bolt_sb_plan.md)・[Bolt S-B 終了報告](bolt_sb_report.md)
- [Bolt S-C 計画](bolt_sc_plan.md)・[Bolt S-C 終了報告](bolt_sc_report.md)
- [Bolt S-D 計画](bolt_sd_plan.md)・[Bolt S-D 終了報告](bolt_sd_report.md)
- [Bolt S-E 計画](bolt_se_plan.md)・[Bolt S-E 終了報告](bolt_se_report.md)
- [連載全体レビュー](../../review/bouquet/souther_article_review_2026-12-24.md)
