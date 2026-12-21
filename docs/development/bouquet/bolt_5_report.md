---
type: Report
title: "Bolt 5 終了報告 - 発注と入荷"
description: "Bolt 5 の達成状況、仮説の答え、計画からの差分、ふりかえり、Bolt 6 への申し送り。承認ゲート承認済み。"
tags: [report, bolt-5, retrospective]
status: final
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T10:55:00Z }
sources:
  - resource: bolt_5_plan.md
  - resource: ../../adr/bouquet/0005-purchase-order-in-stainless.md
  - resource: ../../review/bouquet/bolt_5_gate_review.md
---

# Bolt 5 終了報告 - 発注と入荷

## 完了条件の達成状況

| 完了条件 | 結果 |
| :--- | :--- |
| 発注・入荷の `decide`・`evolve` が動く | 達成（例示テスト 15 件、性質テスト 4 件。全体で 75 件緑） |
| INV-04・05 が Stainless で Valid | 達成（全体 340 件 Valid、unknown 0。補題なし） |
| 発注から `Incoming` と `Lot` が導出でき ScalaCheck で確かめられる | 達成（`incomingOf` の数量合計は Stainless でも証明） |
| CI が緑 | 達成（PR 7 の `bouquet-scala` が緑） |
| 承認ゲート（R-08） | 達成（2026-12-20、k2works が[レビュー記録](../../review/bouquet/bolt_5_gate_review.md)の全項目と ADR 0005 を了承） |

## 仮説の答え

> 日付と倍数の制約は SMT で自動証明できる

- (1) 倍数（`quantity % unit == 0`）と日付の不等式は、補題なしで Valid。剰余も軽く、検証全体は 1 秒前後だった。`quantity = unit * k` の形は必要が出なかった
- (2) 状態遷移での保存は、不変条件を `PurchaseOrder` の `require` に入れたので、証明が要らなくなった（`copy` が検証条件になる）。`markReceived` が件数と数量の合計を変えないことだけを補題にした
- (3) Decider の形は、`evolve` を全域関数にする案（ADR 0004）にした。状態が 2 状態で不変条件を型が守るので、`canApply` は不要だった

## 計画からの差分

| 計画 | 実際 | 理由 |
| :--- | :--- | :--- |
| ステップ 5 の例示テストを実装より先に書く（Red） | 実装を先に書いた。Red は事後条件（仮実装で INVALID）で確認し、テストは変異で落ちることを確認した | Bolt 3・4 と同じ逸脱。ゲートで評価してほしい |
| ステップ 7 の `projectedStock` との結合テスト | 実装した（例示 1 件） | 計画どおり |
| 仮定 A-21〜A-26 | 暫定どおり。A-23 の「入荷日が発注日より前は拒否」を `ArrivalBeforeOrder` として実装 | 計画で選択肢として挙げていたもの |

## ふりかえり

- **よかった**: スパイクの代わりに「不変条件を型に寄せる」案 (b) を先に試し、保存の証明が消えた。Bolt 4 で詰まった Stainless の終わらない証明が、今回は 1 つも無かった
- **困った**: 環境（sbt・z3・Stainless の取得）の準備に時間がかかった。ScalaTest の `run` とヘルパー名が衝突した
- **次に変える**: 例示テストを先に書く順は 3 回続けて守れなかった。守れない理由（型と補題を同時に書く方が速い）を踏まえ、ルールを「Red は事後条件でもよい」に改めるか、ゲートで決める

## Bolt 6 への申し送り

- 発注の状態遷移（発注済 → 入荷済）を TLA+ に渡し、L-02（発注済はいずれ入荷済になる）を公平性の仮定つきで検査する
- 分割入荷・数量違い（未確定事項 9）は、`ArrivalRegistered` が発注の数量どおり 1 回という前提を外した形で比べる。INV-04 の「倍数」が分割後も保たれるかが論点
- 入荷日が入荷予定日と違うときの扱い（A-23）を、受注・在庫への影響とあわせて決める
- `Item` を引く単品マスタ（A-24）は、Bolt 7 の `application` で作る
