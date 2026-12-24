---
type: Plan
title: "Bolt K-F 計画（Kotlin 版・application の補完：出荷・読み取りモデル・現在日の検査）"
description: "K-E で写さなかった 3 つを足し、報告書の未実装・未確認を減らす計画。承認待ち"
tags: [article, bouquet-formal-methods-kotlin, plan]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T06:00:00Z }
sources:
  - resource: bolt_ke_report.md
  - resource: ../bouquet-formal-methods/chapter-09.md
---

# Bolt K-F 計画

状態: **承認待ち**（k2works）。「足す」の返信を、ship・読み取りモデル・現在日の検査を足す、の意味で受け取って書きました。違っていれば止めてください。実測していない見込みを含みます。

## 目的と完了条件

K-E の全体レビューと報告書で、「未実装」「未確認」とした部分を、Scala 版の `application` に合わせて足します。

| 完了条件 | 確かめ方 |
| :-- | :-- |
| `CommandHandler.ship`：受注を出荷済にし、引当済を消費する（在庫から出る）。出荷済の受注の届け日変更・再出荷が、殻を通して拒否される（INV-08・09 の殻経由の確認） | Kotest（Red を保存）。壊して落ちることを確認 |
| `changeDeliveryDate` に現在日（A-30）を足す：変更後の出荷日が現在日より前なら `ShipDateInPast` で拒否 | Kotest（Red → Green） |
| 読み取りモデル：イベントから、受注と在庫のビューを復元する（INV-13）。受注の `replay` と `Projections` の復元が、性質テストで一致する | Kotest の性質テスト |
| 第 9 章・第 10 章の更新：INV-08・09・13 の水準と、未実装の記述を実態に合わせる。`article:check` が緑 | CI 緑 |

## 判断してほしいこと（案つき）

1. **`changeDeliveryDate` の引数に `today` を足す**（呼び出し側が値で渡す。Scala 版の仮定 A-41 と同じ）。既存のテストの呼び出しを直します。案：足す。
2. **読み取りモデルは、同期の関数（`ReadModel.build`）だけにする**。Scala 版の fs2 の購読（`follow`）は、Kotlin 版に対応する道具（Flow・コルーチン）を足すことになるので、写さない。案：build だけ。
3. **範囲外**：解放が Decider を通らない件、カタログ依存の解放、複数単品の受注は、この Bolt に入れません（別の判断）。

## ステップ

| Step | 内容 |
| :-- | :-- |
| 0 | Scala 版の `ship`・`ReadModel` の挙動を読み、Kotlin の写しを決める |
| 1 | `ship`（Red → Green）。消費は `Consume` の判断を通す。壊して確認 |
| 2 | 現在日の検査（Red → Green） |
| 3 | 読み取りモデルと性質テスト（受注の `replay`、`Projections` の復元） |
| 4 | 第 9・10 章の更新、記録、CI |
| 5 | 終了報告、PR |

## リスク

- **K-F1**：`ship` は、複数単品の消費を 1 回の追記にまとめる。複数単品のテスト（K-E の指摘）が、ここで必要になる。2 単品の商品をフィクスチャに足して、片方だけ不足の場合を確かめる。
- **K-F2**：`Consume` は、いまの Decider が何も検査しない（K-E の指摘）。`ship` の正しさは、Decider ではなく殻の `activePicks` に依存する。

