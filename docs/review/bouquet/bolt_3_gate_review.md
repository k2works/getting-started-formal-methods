---
type: Review
title: "Bolt 3 承認ゲート - 受注の Decider と INV-02・03・09 の証明レビュー"
description: "decide・evolve の役割、evolve の事前条件、INV-09 のうち Stainless が保証する範囲と保証しない範囲を、レビュー担当が自分の言葉で説明できるかを確かめるための記録。説明の下書きと確認項目。承認（2026-12-20、k2works）。確認欄の全項目と ADR 0003 を k2works が確認した。"
tags: [review, bolt-3, stainless, approval-gate]
status: approved
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T08:15:00Z }
sources:
  - resource: ../../development/bouquet/bolt_3_plan.md
  - resource: ../../design/bouquet/unit_order_domain_model.md
  - resource: ../../adr/bouquet/0003-decider-shape-in-stainless.md
---

# Bolt 3 承認ゲート - 受注の Decider と INV-02・03・09 の証明レビュー

リスク R-08 への対応です。下書きを読み、自分の言葉で言い直せたら確認欄にチェックを付けます。チェックを付けるのは人です。

## 対象

`apps/bouquet/domain/src/main/scala/bouquet/order/`。中心は次の 3 つです。

```scala
def decide(state: OrderState, command: OrderCommand): Either[OrderError, List[OrderEvent]] = { ... }
  .ensuring(res => res match
    case Right(es) => applicable(state, es)   // 返したイベントは順に適用できる
    case Left(_)   => true)

def evolve(state: OrderState, event: OrderEvent): OrderState = {
  require(canApply(state, event))             // 適用できるイベントだけ
  ...
}

def shippedAtMostOnce(state: OrderState, events: List[OrderEvent]): Boolean = {
  require(OrderDecider.applicable(state, events))
  ...
  shippedCount(events) <= shipBudget(state)   // 初期・受注済は 1、出荷済は 0
}.holds
```

## 説明の下書き

- **`decide` と `evolve` の役割**: `decide` は「いまの状態でこのコマンドを受け付けてよいか」を判断し、よければイベントを返し、だめなら理由（`OrderError`）を返す。`evolve` は「起きたこと（イベント）を状態に反映する」だけで、判断はしない
- **`evolve` の事前条件が守るもの**: 状態に合わないイベント（例：出荷済に `OrderPlaced`）を適用する呼び出しを、検証エラーにする。`decide` の事後条件が「返したイベントは適用できる」を保証するので、`decide` の結果を `evolve` に渡す限り事前条件は満たされる
- **INV-09 で Stainless が保証すること**: 遷移 1 手分（`Ship` が通るのは受注済だけ、出荷直後は再出荷できない）と、適用できるイベント列の中の `OrderShipped` が上限を超えないこと（任意の長さ）
- **保証しないこと**: 並行する操作（同時の `Ship`）。Decider は 1 つずつ順に呼ばれる前提で、並行は Bolt 6 の TLA+・SPIN に残す。`Ship` に出荷日の検査が無いこと（A-10）、届け日の妥当性（A-9）、商品・届け先の実在（A-12）、ScalaCheck の生成範囲（コマンド列 0〜10、受注 ID 1〜3）
- **Red の確認**: `Shipped` の `Ship` を `Right` に変えると `decide` の事後条件が INVALID で、反例は出荷済の受注（`Shipped(Order(...))`）

## 確認項目

- [x] `decide` と `evolve` の役割の違いを、「判断」と「反映」で説明できる
- [x] `evolve` の事前条件と `decide` の事後条件が、どう組み合わさって安全になるかを説明できる
- [x] INV-09 のうち、Stainless が保証する範囲と、ScalaCheck・TLA+ に残した範囲の違いを説明できる
- [x] ADR 0003（汎用 trait にせず具象の object にする）を了承できる
- [x] 機能設計（`unit_order_domain_model.md`）と仮定 A-8〜A-12 を、要件定義と照らして確かめた（計画の承認時に暫定どおりで了承済み）

## 結果

承認（2026-12-20、k2works）。確認欄の全項目と ADR 0003 を k2works が確認した。
