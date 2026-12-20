---
type: Design
title: "検証モデル（TLA+・SPIN）の設計"
description: "Bolt 6 で作る TLA+ と SPIN のモデルの状態・動作・公平性・探索範囲と、Scala の型との対応。反例の記録先。"
tags: [design, verification, tla-plus, spin, bolt-6]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-21T06:50:00Z }
sources:
  - resource: ../../development/bouquet/bolt_6_plan.md
  - resource: ../../adr/bouquet/0006-tla-and-spin-setup.md
  - resource: https://github.com/k2works/case-study-bouquet-ai-dlc/blob/main/docs/requirements/bouquet/requirements_definition.md
---

# 検証モデル（TLA+・SPIN）の設計

モデルは `apps/bouquet/verification/tla/`（TLA+）と `.../spin/`（Promela）に置きます。業務ルールだけを書き、永続化・通信は書きません。

## 1. 状態と Scala の型の対応

| TLA+ の変数 | 値 | Scala の型 | 出典 |
| :--- | :--- | :--- | :--- |
| `orderState[o]` | `"受注済"`・`"出荷済"`（比較用に `"取消済"`） | `OrderState`（`Placed`・`Shipped`） | 要件定義の受注の状態モデル |
| `deliveryDay[o]` | 1..日数 | `Order` の届け日（`Day`） | BR-02 |
| `shipDay[o]` | `deliveryDay[o] - 1` | 出荷日（INV-02） | BR-02 |
| `lotAvail[l]`・`lotRes[l]` | 0..数量 | `Lot.available`・`Lot.reserved` | Bolt 4（ADR 0004） |
| `poState[p]` | `"発注済"`・`"入荷済"` | `PurchaseOrder.status` | Bolt 5 |
| `today` | 1..日数 | 現在日。`Tick` で 1 日ずつ進む | A-1 と同じ離散日 |

## 2. 動作（Next）

| 動作 | 事前条件 | 効果 | 関係する ID |
| :--- | :--- | :--- | :--- |
| `PlaceOrder(o)` | 引当できる（`Σ available ≥ 必要数`） | `受注済`にし、ロットを引き当てる | INV-06・10 |
| `ChangeDate(o, d)` | `受注済`（INV-08）、変更後の出荷日 `d-1 ≥ today`（A-30）、変更後の出荷日の予定在庫が足りる（INV-11、A-31） | 引当を付け替え、届け日を更新 | INV-08・10・11 |
| `Ship(o)` | `受注済`、`shipDay[o] = today`（BR-03） | `出荷済`にし、引当を消費する（A-32） | INV-09 |
| `PlacePO(p)` / `Arrive(p)` | `発注済` / 入荷予定日以降 | `入荷済`にし、ロットを足す | L-02、INV-04 |
| `Tick` | `today < 最大日` | `today` を 1 進める | L-01 |

## 3. 公平性と探索範囲

- 公平性：`Tick`・`Ship`・`Arrive` に弱公平（WF）。L-01・L-02 はこの仮定のもとだけで成り立つ。仮定を外した版で反例が出ることを確かめる（ステップ 5）
- 範囲（R-04）：単品 2 種・ロット 3 つ・受注 3 件・日数 4 日。対称性（`Permutations`）を使う。この範囲を超えた性質は保証しない
- 時間：TLC は 1 回 5 分以内、SPIN は 1 分以内。超えたら範囲を縮め、縮めた範囲を `verification_requirements.md` の未検証範囲に書く

## 4. 反例の記録

反例は、見つけたステップごとに次の形で追記します（ステップ 3・7 で埋める）。

| ID | ツール | 性質 | 状態の列（要約） | 足りなかった前提 | 直し方 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| — | — | — | — | — | — |

## 5. 仮定

仮定 A-27〜A-32 は [Bolt 6 計画](../../development/bouquet/bolt_6_plan.md) の 5 章を正とし、回答を受けたらこの節に決定を書きます。
