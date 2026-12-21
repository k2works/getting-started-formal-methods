# bouquet — ADR

bouquet プロジェクトの ADR ドキュメントです。

## ドキュメント一覧

| ADR | 決定内容 | ステータス |
| :--- | :--- | :--- |
| [0001](0001-scala-and-stainless-versions.md) | Stainless 0.11.5 に合わせ、domain は LARA 版 Scala 3.11.0-RC1 nightly、sbt は 1.13.2 にする | 提案 |
| [0002](0002-value-objects-and-either-in-stainless.md) | domain では stainless の Either・List を使い、境界で変換する | 承認 |
| [0003](0003-decider-shape-in-stainless.md) | Decider は汎用 trait にせず、具象の object と補題で書く | 承認 |
| [0004](0004-lot-inventory-in-stainless.md) | ロットは available と reserved を持ち、順序を仮定せずに引き当てる（evolve は全域関数） | 承認 |
| [0005](0005-purchase-order-in-stainless.md) | 発注は発注時点の購入単位とリードタイムを持ち、不変条件を型の require で守る | 承認 |
| [0006](0006-tla-and-spin-setup.md) | TLC は tla2tools.jar、SPIN は apt の spin 6.5.2。モデルは `apps/bouquet/verification/` に置く | 承認 |
| [0007](0007-open-issues-3-5-9.md) | 未確定事項 3・5・9 は現状維持（キャンセルなし・在庫不足は受け付けない・入荷は 1 回） | 承認 |
| [0008](0008-delivery-change-and-exclusion.md) | 届け日変更は在庫の判定結果を渡す。二重引当は判断の原子性（楽観的排他）で防ぐ | 承認 |
| [0009](0009-cross-stream-optimistic-append.md) | 複数ストリームの期待バージョンをまとめて検査して追記する（案 c） | 提案 |
| [0010](0010-application-module-build.md) | application は domain と同じ LARA 版 Scala でビルドする | 提案 |

## 補足

- 実ドキュメントを追加したら、この一覧を更新します。
