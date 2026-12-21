# 設計判断（ADR 0001〜0010 の要旨）

正本は `docs/adr/bouquet/`。ここは AI-DLC のエージェントが判断に迷ったときに引く要旨で、Bolt 7 終了時点（2026-12-21）。迷ったら正本を読む。

| ADR | 決定 | Bolt | 状態 | 覚えておくこと |
| :--- | :--- | :--- | :--- | :--- |
| 0001 | Stainless 0.11.5 に合わせ、domain は LARA 版 Scala 3.11.0-RC1 nightly、sbt 1.13.2 | 1 | 提案のまま（ファイル status: draft） | 通常の Scala 3.6.4 では Stainless が動かない。版を動かすときは `apps/bouquet` の小さなスパイクで先に確かめる |
| 0002 | domain は stainless の `Either`・`List` を使い、境界で標準型に変換する | 2 | 承認 | 検証対象は Stainless が扱える型（`BigInt` など）で書く |
| 0003 | Decider は汎用 trait にせず、具象 object と補題で書く | 3 | 承認 | 汎用 trait は `evolve` の事前条件と両立しない。`decide` の事後条件に `applicable` を置く |
| 0004 | ロットは available と reserved を持ち、順序（FEFO）を仮定せずに引き当てる。`evolve` は全域関数 | 4 | 承認 | 順序は ScalaCheck で確かめ証明の前提にしない。大きな holds にまとめず帰納の補題を分ける |
| 0005 | 発注は発注時点の購入単位・リードタイムを持ち、不変条件は型の `require` で守る | 5 | 承認 | 不変条件を型に寄せると保存の証明が消える |
| 0006 | TLC は tla2tools.jar、SPIN は apt の spin 6.5.2。モデルは `apps/bouquet/verification/` | 6 | 承認 | TLC 全構成は約 10 分。CI では main への push だけで全構成を回す |
| 0007 | 未確定事項 3・5・9 は現状維持（キャンセルなし・在庫不足は受け付けない・入荷は 1 回） | 6 | 承認 | 変えると L-01 が成り立たない。要件定義への反映は別 PR |
| 0008 | 届け日変更は在庫の判定結果を渡す。二重引当は判断の原子性（楽観的排他）で防ぐ | 6 | 承認 | SPIN：排他なしは違反、atomic・昇順ロックは通る |
| 0009 | 複数ストリームの期待バージョンをまとめて検査して追記する（案 c） | 7 | 承認 | 在庫は全ロットで 1 ストリーム。競合は再試行最大 3 回 |
| 0010 | application は domain と同じ LARA 版 Scala でビルドする（cats-effect 3.6.0・fs2 3.11.0） | 7 | 承認 | 版が揃わないとモジュール間で型が合わない |

## 横断の原則

- 設計の選択肢は、形式モデルまたはスパイクで比べてから人が決め、ADR に残す
- 検証の層を分ける：純粋な関数は Stainless、設計は TLA+・SPIN、殻（application）はテスト。層ごとに保証の範囲が違うので、検証報告書に書く
- ADR を足したら `docs/adr/bouquet/index.md` の一覧を更新する
