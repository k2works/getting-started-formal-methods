---
type: Review
title: "Bolt 7 承認ゲート - Event Sourcing・楽観的排他・検証報告書のレビュー"
description: "楽観的排他、冪等性、検証報告書を、レビュー担当が自分の言葉で説明できるかの確認。承認済み（2026-12-21）。"
tags: [review, bolt-7, event-sourcing, approval-gate]
status: approved
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-21T04:40:00Z }
sources:
  - resource: ../../development/bouquet/bolt_7_plan.md
  - resource: ../../development/bouquet/verification_report.md
  - resource: ../../adr/bouquet/0009-cross-stream-optimistic-append.md
---

# Bolt 7 承認ゲート

リスク R-08 への対応です。下書きを読み、自分の言葉で言い直せたら確認欄にチェックを付けます。チェックを付けるのは人です。

## 対象

`apps/bouquet/application/`（`InMemoryEventStore`・`CommandHandler`・`ReadModel`）、domain の `release`・`consume`、`verification/tla/BouquetResend.tla`、[検証報告書](../../development/bouquet/verification_report.md)。

## 説明の下書き

- **楽観的排他が二重引当を防ぐ仕組み**: 2 つの判断が同じバージョンの在庫を読む。先に追記した方がバージョンを進めるので、あとの方は「読んだバージョンと違う」ため追記できず（`VersionConflict`）、最初から読み直す。読み直した在庫は引当済なので `InsufficientStock` になる。SPIN の MODE=0 は検査なしで、両方が書いた
- **バージョン競合のとき**: 何も書かれない。最大 3 回やり直し、それでも合わなければ `Conflict` を呼び出し側に返す
- **冪等性がないと**: 再送で同じ効果が 2 回起きる。TLA+ の `Resend_Loose`（変更上限 2・記録なし）で、同じ変更コマンドの再送が 2 回目の変更として通った。今は domain の守りで多くは拒否されるが、上限を緩めると効く
- **検証報告書**: Stainless は `domain` の純粋な関数の範囲、TLA+ は単品 1・受注 3・ロット 3・日数 4、SPIN はロット 2・受注 2、殻はテストのみ。永続化・複数プロセスは未検証。未確定事項 3・5・9 を現状維持にした前提が崩れると L-01 などが成り立たない
- **逸脱**: EventStore・ハンドラはテストを先に書いた。Read Model の INV-13 のテストは、コンパイルエラー（Red）の後、実装すると最初から通った（変異で落ちることは確認した）

## 確認項目

- [ ] 楽観的排他が SPIN の二重引当をどう防ぐか、競合のときに何が起きるかを説明できる
- [ ] 冪等性がないと再送で何が壊れるか（TLA+ の反例）を説明できる
- [ ] 検証報告書を見て、何が保証され、何が保証されないかを言える
- [ ] ADR 0009（複数ストリームの追記）・ADR 0010（ビルド構成）を了承できる
- [ ] 仮定 A-44〜A-46 と、API・DB の試作の見送りを了承できる

## 結果

承認待ち。

## 判定

2026-12-21、ユーザーが「承認」と回答した。ADR 0009・0010、仮定 A-44〜A-46、API・DB の試作の見送りを含む。
