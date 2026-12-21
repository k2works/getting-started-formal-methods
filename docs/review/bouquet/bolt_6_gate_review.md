---
type: Review
title: "Bolt 6 承認ゲート - TLA+・SPIN の検査と届け日変更のレビュー"
description: "反例の意味、公平性の仮定が何をもたらすか、二重引当が起きる実行を、レビュー担当が自分の言葉で説明できるかの確認。"
tags: [review, bolt-6, tla-plus, spin, approval-gate]
status: approved
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-21T01:20:00Z }
sources:
  - resource: ../../development/bouquet/bolt_6_plan.md
  - resource: ../../design/bouquet/verification_models.md
  - resource: ../../adr/bouquet/0008-delivery-change-and-exclusion.md
---

# Bolt 6 承認ゲート - TLA+・SPIN の検査と届け日変更のレビュー

リスク R-08 への対応です。下書きを読み、自分の言葉で言い直せたら確認欄にチェックを付けます。チェックを付けるのは人です。

## 対象

`apps/bouquet/verification/tla/Bouquet.tla`（と `*.cfg`）、`spin/Reserve.pml`、`OrderDecider` の `ChangeDeliveryDate`、`shipment/Shipment.scala`。実行は `run-tla.sh`・`run-spin.sh`（期待する結果と照合する）。

## 説明の下書き

- **INV-08 の反例**: 受注を受け付け、出荷し、その後に届け日を変えられる（`ChangeDate` が受注済かを見ていない）。直し方は、事前条件に「受注済」を入れること。Decider では `Shipped` の `ChangeDeliveryDate` が常に `AlreadyShipped` になる（Stainless で証明）
- **INV-11 の反例**: 入荷予定日 2 のロットで引き当てた受注を、在庫を見ずに前倒しすると、出荷日にそのロットが使えない。直し方は、引き当て直しを変更の中に入れ、足りなければ変更しない
- **公平性が L-01・L-02 にもたらすこと**: 「いずれ」は、時間が進み、出荷・入荷が有効な間に実行され続けるという仮定（弱公平）のもとだけで成り立つ。外すと、何も起きない実行が反例になる
- **届け日変更の繰り返し（C-05）**: 公平性があっても、変更を繰り返せると出荷できる瞬間が断続的になり、出荷されない。変更回数の上限（A-35）が要る。これは要件定義に無い論点で、未確定事項 4 に足す
- **二重引当が起きる実行（SPIN）**: 新規受注と届け日変更が同じ在庫の値を読み、一方が書いたあとに、もう一方が古い値から計算して書く。数量の過不足の式が崩れる。1 回の判断を原子的にするか、ロットを昇順にロックすれば起きない。逆順にロックするとデッドロックする
- **保証されないこと**: モデルの範囲（TLA+ は単品 1 種・受注 3・ロット 3・日数 4。SPIN はロット 2・受注 2）を超えた場合、入荷が遅れる期限、複数単品の引当、分割入荷の倍数（INV-04）、`stockEnough` が正しく渡されること
- **逸脱**: TLA+・SPIN は性質を先に書いて反例（Red）を見てから直した。Scala は、テストを先に書き Red（コンパイルエラー）を確かめてから実装した（Bolt 3〜5 より守れた）

## 確認項目

- [x] INV-08・INV-11 の反例が何を意味していたかを説明できる
- [x] 公平性（WF）が L-01・L-02 に何をもたらすか、変更回数の上限が要る理由を説明できる
- [x] SPIN の二重引当が起きる実行と、atomic・ロック順序で直る理由を説明できる。ADR 0008 を了承できる
- [x] モデルの範囲で保証されることと、されないことを言える
- [x] ADR 0007（未確定事項 3・5・9 の現状維持）を了承した。要件定義への反映を依頼する
- [x] 仮定 A-27〜A-35 を、要件定義と照らして確かめた

## 結果

2026-12-21 に承認（スレッドでの承認）。
