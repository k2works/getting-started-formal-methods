# 付録 B AI-DLC の記録

この連載の題材（花束問題の形式手法プログラミング）は、AI-DLC（Intent → Unit → Bolt）で作りました。この付録は、**どの Bolt で何を決め、何を作ったか**への案内です。内容は、リポジトリに残っている記録へのリンクだけで書きました。ここに要約は足していません。

## AI-DLC の進め方（この連載で守ったこと）

- 作業の前に、チェックボックス付きの計画を書き、**人が承認してから**実装する（計画の承認）
- Bolt の終わりに、承認ゲート（人が検証する）を置く。承認を得たものだけをマージする
- TDD の三原則は変えない。テストを書き、失敗を確認してから、最小限を実装する
- 確認なしに「通った」と書かない。数値は、実測したものだけ載せる

## プロジェクトの Bolt（Bolt 1〜7）

題材のプログラムとモデルを作った Bolt です。計画・終了報告・承認ゲートの記録が、それぞれ残っています。

| Bolt | 内容（計画の説明より） | 計画 | 終了報告 | ゲート |
| :-- | :-- | :-- | :-- | :-- |
| 1 | 出荷日算出（INV-02）を Stainless で証明。ScalaTest・ScalaCheck・scalafmt と一緒に GitHub Actions で回す | [計画](../../development/bouquet/bolt_1_plan.md) | [報告](../../development/bouquet/bolt_1_report.md) | [ゲート](../../review/bouquet/bolt_1_gate_review.md) |
| 2 | 単品マスタと商品構成を、不正な値を作れない値オブジェクトとして実装 | [計画](../../development/bouquet/bolt_2_plan.md) | [報告](../../development/bouquet/bolt_2_report.md) | [ゲート](../../review/bouquet/bolt_2_gate_review.md) |
| 3 | 受注（注文の受付と出荷）を Decider で実装。INV-02・03・09 | [計画](../../development/bouquet/bolt_3_plan.md) | [報告](../../development/bouquet/bolt_3_report.md) | [ゲート](../../review/bouquet/bolt_3_gate_review.md) |
| 4 | ロット単位の在庫・引当・在庫推移。INV-01・06・07・12 | [計画](../../development/bouquet/bolt_4_plan.md) | [報告](../../development/bouquet/bolt_4_report.md) | [ゲート](../../review/bouquet/bolt_4_gate_review.md) |
| 5 | 発注・入荷。INV-04・05 | [計画](../../development/bouquet/bolt_5_plan.md) | [報告](../../development/bouquet/bolt_5_report.md) | [ゲート](../../review/bouquet/bolt_5_gate_review.md) |
| 6 | 出荷と届け日変更を、TLA+ と SPIN で検査。反例を設計と Decider の修正に反映 | [計画](../../development/bouquet/bolt_6_plan.md) | [報告](../../development/bouquet/bolt_6_report.md) | [ゲート](../../review/bouquet/bolt_6_gate_review.md) |
| 7 | `application`（インメモリの Event Store・Read Model・楽観的排他・再送の冪等性）と検証報告書。INV-13・14 | [計画](../../development/bouquet/bolt_7_plan.md) | [報告](../../development/bouquet/bolt_7_report.md) | [ゲート](../../review/bouquet/bolt_7_gate_review.md) |

全体の計画は [学習・開発計画](../../development/bouquet/learning_development_plan.md) にあります。結果は [検証報告書](../../development/bouquet/verification_report.md)（第 10 章）にまとめました。

## 設計判断（ADR）

| ADR | 決めたこと |
| :-- | :-- |
| [0001](../../adr/bouquet/0001-scala-and-stainless-versions.md) | Scala と Stainless のバージョン（付録 A の落とし穴 1） |
| [0002](../../adr/bouquet/0002-value-objects-and-either-in-stainless.md) | Stainless での値オブジェクトと Either |
| [0003](../../adr/bouquet/0003-decider-shape-in-stainless.md) | Decider の形 |
| [0004](../../adr/bouquet/0004-lot-inventory-in-stainless.md) | ロットと在庫 |
| [0005](../../adr/bouquet/0005-purchase-order-in-stainless.md) | 発注 |
| [0006](../../adr/bouquet/0006-tla-and-spin-setup.md) | TLA+ と SPIN の入手 |
| [0007](../../adr/bouquet/0007-open-issues-3-5-9.md) | 未確定事項 3・5・9 |
| [0008](../../adr/bouquet/0008-delivery-change-and-exclusion.md) | 届け日変更と排他（第 8 章） |
| [0009](../../adr/bouquet/0009-cross-stream-optimistic-append.md) | ストリームをまたぐ楽観的追記（第 9 章） |
| [0010](../../adr/bouquet/0010-application-module-build.md) | `application` モジュールのビルド |

## この連載を作った Bolt（Bolt A〜E）

記事を作る作業も、同じ進め方で行いました。章の構成は [outline](outline.md) にあります。

| Bolt | 章 | 計画 | 終了報告 |
| :-- | :-- | :-- | :-- |
| A | 序・第 1 章 | [計画](bolt_a_plan.md) | [報告](bolt_a_report.md) |
| B | 第 2〜3 章 | [計画](bolt_b_plan.md) | [報告](bolt_b_report.md) |
| C | 第 4〜5 章 | [計画](bolt_c_plan.md) | [報告](bolt_c_report.md) |
| D | 第 6〜8 章 | [計画](bolt_d_plan.md) | [報告](bolt_d_report.md) |
| E | 第 9〜10 章・付録 | [計画](bolt_e_plan.md) | [報告](bolt_e_report.md) |

## プロジェクトの知識の要約

`aidlc/` には、Bolt の終わりに更新した要約があります。

- [設計判断（ADR 要旨）](https://github.com/k2works/getting-started-formal-methods/blob/main/aidlc/spaces/default/knowledge/documents/bouquet/%E8%A8%AD%E8%A8%88%E5%88%A4%E6%96%AD_ADR%E8%A6%81%E6%97%A8.md)
- [仮定一覧（A-1〜A-46）](https://github.com/k2works/getting-started-formal-methods/blob/main/aidlc/spaces/default/knowledge/documents/bouquet/%E4%BB%AE%E5%AE%9A%E4%B8%80%E8%A6%A7_A-1_A-46.md)
- [検証結果の要約](https://github.com/k2works/getting-started-formal-methods/blob/main/aidlc/spaces/default/knowledge/documents/bouquet/%E6%A4%9C%E8%A8%BC%E7%B5%90%E6%9E%9C%E3%81%AE%E8%A6%81%E7%B4%84.md)
- [学びとガードレール](https://github.com/k2works/getting-started-formal-methods/blob/main/aidlc/spaces/default/knowledge/documents/bouquet/%E5%AD%A6%E3%81%B3%E3%81%A8%E3%82%AC%E3%83%BC%E3%83%89%E3%83%AC%E3%83%BC%E3%83%AB.md)
