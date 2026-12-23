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
- 範囲（R-04）：TLA+ は単品 1 種（計画の 2 種から簡略化）・ロット 3 つ・受注 3 件・日数 4 日。SPIN はロット 2・受注 2・プロセス 3（競合は 2 者で再現する）。対称性（`Permutations`）を使う。この範囲を超えた性質は保証しない
- 時間：TLC は 1 回 5 分以内、SPIN は 1 分以内。超えたら範囲を縮め、縮めた範囲を `verification_requirements.md` の未検証範囲に書く

## 4. 反例の記録

構成は `apps/bouquet/verification/tla/*.cfg`、実行は `apps/bouquet/verification/run-tla.sh`（期待する結果と照合する）です。同じ `Bouquet.tla` を、フラグで「検査を外した版」にして Red（反例）を確かめ、全部入れた版で Green にします。

| ID | 構成 | 性質 | 反例（状態の列の要約） | 足りなかった前提 | 直し方 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| C-01 | `Bouquet_NoStateCheck` | INV-08 | 受注 `o1` を受け付け → 出荷 → `ChangeDate(o1)` で届け日が 2 から 3 に変わる（3 ステップ） | `ChangeDate` が受注済かを見ていない | `ChangeDate` の事前条件に「受注済」を入れる（`CheckState`） |
| C-02 | `Bouquet_NoStockCheck` | INV-11 | `o1` を入荷予定日 2 のロット `l2` で引き当て（届け日 3）→ 在庫を見ずに届け日を 2 に変更。出荷日 1 に `l2` は使えない | 変更後の出荷日に足りるかを見ていない | 引き当て直しを `ChangeDate` の中で行い、足りなければ変更しない（`CheckStock`） |
| C-03 | `Bouquet_L_NoFair` | L-01・L-02 | 公平性なしだと、`Tick`・`Arrive`・`Ship` が選ばれ続けない実行がある | 弱公平（WF）の仮定 | `Tick`・`Ship`・`Arrive` に WF を置く。仮定として記録（A-33） |
| C-04 | `Bouquet_L_NoTickGuard` | L-01 | 出荷日が来ても出荷されないまま日が進み、`Ship`（`today = 出荷日`）が二度と成り立たない | 運用の前提「出荷日の当日に出荷する」 | `Tick` に「出荷日が来た受注済がある間は日を進めない」を置く（`GuardTick`、A-33） |
| C-05 | `Bouquet_L_Unlimited` | L-01・L-02 | 届け日変更を繰り返し続けると、出荷が成り立つ瞬間が断続的になり出荷されない。日も進まないので入荷（L-02）も起きない | 届け日変更の回数の上限 | 受注 1 件あたり `MaxChanges` 回まで（A-35。未確定事項 4 の一部）。要件定義に反映を依頼する |

C-05 は、最初の `Bouquet_L` で TLC が見つけた反例で、設計の漏れでした（公平性があっても、受注スタッフが届け日変更を延々と繰り返せると L-01 が成り立たない）。直してから通しています。

### 検査結果（範囲：単品 1 種・受注 3・ロット 3・日数 4。R-04）

| 構成 | 性質 | 結果 | 探索した状態 |
| :--- | :--- | :--- | :--- |
| `Bouquet` | INV-08（`ShippedDateFixed`）・INV-09・INV-10・INV-11・型 | 反例なし | 15,567 |
| `Bouquet_L` | 上に加えて L-01・L-02（公平性あり、ガードあり、変更回数 3。2026-12-23 に 1 から 3 へ） | 反例なし | 771,651（変更回数 1 のときは 105,387） |

## 4.1 未確定事項 3・5・9 の比較

同じモデルに、選択肢をフラグ（`AllowCancel`・`AcceptShort`・`Split`）で足して比べました。**決めるのは人です。** ここは比較と推奨です。

| 未確定事項 | 選択肢 | INV-08・09・10・11 | L-01・L-02 | 気づいたこと |
| :--- | :--- | :--- | :--- | :--- |
| 3. 受注のキャンセル | 取消済の状態を足し、取消で引当を戻す（`Alt3_*`） | 成り立つ（取消済は出荷されず、引当を持たない。二重引当なし） | L-01 は**成り立たない**（取り消した受注は出荷済にならない）。「出荷済または取消済になる」（L-01'）に改めると成り立つ。L-02 は影響なし | 採用するなら L-01 を L-01' に書き換え、INV-16「取消済は出荷しない・引当を持たない」を足す。いつまで取り消せるかは未確定事項 4 と同じ論点 |
| 5. 在庫が足りない注文 | (a) 受け付けない（基本モデル） | 成り立つ | 成り立つ | — |
| | (b) 受け付けて発注で補う（`Alt5_*`） | INV-10 は成り立つ。INV-11 は「必要数量ちょうど」を「補えるまで足りない」に弱める必要がある | L-01 は**成り立たない**（補う入荷が無いと出荷できない。日を止めると L-02 も成り立たない。止めなくても出荷日を過ぎる）。**ガードの有無にかかわらず反例** | 採るなら「出荷日までに補えなかった受注の扱い」（届け日の変更を促す、取消）を要件に足す必要がある |
| 9. 分割入荷・数量違い | 入荷を 2 回に分け、「一部入荷」の状態を足す（`Alt9_*`） | 成り立つ（出荷で使う数量は入荷済の数量を超えない） | **「残りの入荷がいずれ届く」という公平性の仮定のもとで**成り立つ。仮定を外すと L-01・L-02 とも成り立たない | 採るなら「残りの入荷の期限」と、期限を過ぎたときに人が判断する運用（未確定事項 8 に近い）が要る。INV-04（倍数）は数量の水準の性質で、TLA+ では確かめていない。分割した各回が購入単位の倍数とは限らない点を Stainless 側で決める |

推奨：(3) キャンセルを扱うなら L-01' と INV-16 を足してから採用する。(5) は「受け付けない」のまま（基本モデル）。(9) は当面「1 回で入荷」のままにし、分割が現実に起きるなら、残りの入荷の期限を決めてから採用する。

## 5. 仮定

仮定 A-27〜A-35 は [Bolt 6 計画](../../development/bouquet/bolt_6_plan.md) の 5 章を正とします。A-27〜A-29 は [ADR 0007](../../adr/bouquet/0007-open-issues-3-5-9.md)（現状維持）で決まりました。A-33〜A-35 は反例から出た仮定で、A-35（届け日変更の回数の上限）は要件定義への追記を依頼します。

## CI で動くジョブ（Bolt 7）

| ジョブ | 内容 | いつ |
| :--- | :--- | :--- |
| `bouquet-scala.yml` | `sbt scalafmtCheckAll scalafmtSbtCheck compile test`。Stainless の検証（`domain`）、`domain-test`・`application` のテスト（並行テストの 200 回繰り返しを含む） | PR と main（`apps/bouquet/**` の変更） |
| `bouquet-verification.yml` | `run-tla.sh`（`Bouquet`・`BouquetResend` の全構成、約 10 分）と `run-spin.sh` | PR と main（`apps/bouquet/verification/**` の変更） |

TLC の構成ごとの並列実行は、実行時間が 30 分の上限に収まっているので見送った（Bolt 7 のふりかえりの宿題に残す）。

