---
type: Report
title: "Bolt 7 終了報告 - Event Sourcing・楽観的排他・検証報告書"
description: "Bolt 7 の達成状況、仮説の答え、計画からの差分、ふりかえり、12 週間全体のふりかえり。承認済み。"
tags: [report, bolt-7, retrospective]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-21T04:40:00Z }
sources:
  - resource: bolt_7_plan.md
  - resource: verification_report.md
  - resource: ../../adr/bouquet/0009-cross-stream-optimistic-append.md
  - resource: ../../adr/bouquet/0010-application-module-build.md
  - resource: ../../review/bouquet/bolt_7_gate_review.md
---

# Bolt 7 終了報告 - Event Sourcing・楽観的排他・検証報告書

## 完了条件の達成状況

| 完了条件 | 結果 |
| :--- | :--- |
| `application` モジュールが入り、Event Store の追記・読み出し・楽観的排他が例示・性質テストで確かめられる | 達成（`EventStoreSpec` 10 件、`CommandHandlerSpec` 14 件ほか。application 35 件緑） |
| INV-13・14 が ScalaCheck で通る | 達成（INV-13：`ReadModelSpec`、INV-14：`IdempotencySpec` と TLA+ `BouquetResend`） |
| 並行に同じロットを引き当てるテストで二重引当が起きない | 達成（排他ありで片方のみ成功、`NaiveStore` では二重。200 回繰り返しても毎回同じ） |
| CI が緑 | PR で確認する（`bouquet-scala.yml`・`bouquet-verification.yml`。ローカルは `scalafmtCheckAll`・`test` が緑、TLC の `Resend_*` が期待どおり） |
| 検証報告書に全件の結果と未検証範囲 | 達成（[verification_report.md](verification_report.md)） |
| 承認ゲート（R-08） | 承認済み（2026-12-21、[レビュー記録](../../review/bouquet/bolt_7_gate_review.md)） |

## 仮説の答え

> 純粋な Decider を殻から呼ぶ形にしても、確かめた性質が結合した実装でも保たれる

- (1) **保たれた**。判定と確定を 1 回の追記にまとめ、期待バージョンを検査すると、SPIN の二重引当の実行（両方が同じ在庫を読んでから書く）を再現しても、片方は競合になり、再読み込みで `InsufficientStock` になった。排他を外すと二重引当が起きる
- (2) **粒度は収まった**。殻のテストは「バージョンの扱い」「判定結果の受け渡し」「再試行」だけを見た。変異（期待バージョンの無視、`stockEnough` を常に真）で、対応するテストが落ちた。業務ルールの再確認にはならなかった
- (3) 報告書は要求 ID ごとに「保証されること・されないこと」を書いた。読み手が言えるかは、ゲートで確かめる

## 計画からの差分

| 計画 | 実際 | 理由 |
| :--- | :--- | :--- |
| API・DB の試作（拡張目標） | 見送り | 優先順位を守った。DB のスキーマ・外部ライブラリの承認も要る |
| 在庫は単品ごと（計画では「在庫 1 本」A-37） | 単品ごとのストリーム | 商品構成が複数単品なので、単品ごとに分けた。全部をまとめて検査する追記（ADR 0009）で原子性は保てる |
| 旧引当の解放は扱わない（A-44） | 解放を domain に足した | 解放しないと、自分の引当で在庫を使い切った受注が届け日変更できない。`StockReleased` を足し、Stainless で証明した |
| 発注ストリーム（`purchase`）を Read Model に | つないでいない（A-46） | 優先順位。予定在庫の入荷予定・出庫予定は空 |
| TLC の構成ごとの並列実行 | 見送り | 30 分の上限に収まっている |
| `aidlc/` の知識の同期（計画 11 章） | Bolt 7 の外で実施 | `aidlc/spaces/default/knowledge/documents/bouquet/` に ADR・仮定・検証結果・学びの 4 文書を置き、索引と `project.md` を更新した。`/aidlc knowledge sync`（文書カタログへの登録）は aidlc-workflows 側で行う |

## ふりかえり

- **よかった**: 性質を先に書き、反例（Red）を見てから直す順を、Scala・TLA+ で守れた。再送を判断の前に確認する漏れは、最初の結合テストで見つかった
- **困った**: 並行のテストを「両方が読むまで待つ」ように固定するのに、ゲートの置き場所で 2 回ハマった（準備の読み取りまで数えた。NaiveStore の version 読み取りが原子的でなかった）
- **次に変える**: 殻のテストは変異テストと組にして書く。永続化ストアを入れるときは、同じ仕様テスト（`EventStoreSpec`）を流す

## 12 週間全体のふりかえり

- 仮説「設計段階の反例が実装の Decider の修正につながる」は、Bolt 6（届け日変更の回数上限）と Bolt 7（再送・排他）で成り立った。ただし TLA+ から Decider への変換は人が行う
- 一番効いたのは、**検証の層を分けたこと**（純粋な関数は Stainless、設計は TLA+・SPIN、殻はテスト）。層ごとに「保証される範囲」が違うことを、報告書の形にした
- 残る課題：要件定義への反映（未確定事項 3・5・9 の決定と A-35）、永続化ストア、複数単品のモデル検査、発注・出荷を Read Model につなぐこと
