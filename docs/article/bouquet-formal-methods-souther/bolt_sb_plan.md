---
type: Plan
title: "Bolt S-B 計画（Souther 編・第 2〜3 章：値オブジェクトと状態遷移）"
description: "Quantity などの値オブジェクトと、受注の Decider（INV-03・09）を Souther で書き、Stainless との違いを実測する計画。承認待ち"
tags: [article, bouquet-formal-methods, souther, plan]
status: approved
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T10:10:00Z }
sources:
  - resource: bolt_sa_report.md
  - resource: outline.md
---

# Bolt S-B 計画

Bolt S-A は PR 36 で 2026-12-24 にマージ済みです。この計画は、2026-12-24 に k2works が「承認」しました（判断 2 は案 (b)、判断 3 は提案どおり）。

## 目的と完了条件

Scala 編の第 2〜3 章（INV-03 数量は正、INV-09 出荷は多くて 1 回）を Souther で書き、**Stainless の証明で言っていたことを、`invariant`・`match` の網羅・例と十分性でどこまで言えるか**を実測します。

| 完了条件 | 確かめ方 |
| :-- | :-- |
| 値オブジェクト（数量・購入単位・リードタイムなど）が `invariant` で書ける | `souther examples --strict` が `satisfied`。誤実装（`invariant` を外す）で、例または十分性が指摘する |
| 受注の状態遷移（置く・出荷・届け日変更）が和型と `match` で書ける | 同上。`match` の腕を消すとコンパイルが通らない（E1201）ことを保存 |
| INV-03・INV-09 を Scala 編との**違いつきで**書ける | 章の「規則で言うと」に、保証する・しないを両側に書く |
| 他の連載が壊れない、CI が緑、写経できる | `article:check`（4 連載）、`node --test`、承認ゲート |

## 先に分かっていること（根拠）

| 事実 | 出どころ | 影響 |
| :-- | :-- | :-- |
| Scala 版の `Quantity` は `BigInt` で `require(value > 0)`、外部入力は `from` が `Either` で返す | `product/Values.scala` | Souther の `data Quantity = Int` + `invariant` は、**構築のたびに検査**し、境界（復号）では失敗として報告される（S-A で `souther run` で確認）。`from` に当たるものを別に書かなくてよい見込み。要確認 |
| Scala 版の `OrderState` は `Placed`・`Shipped`、コマンドは `PlaceOrder`・`Ship`・`ChangeDeliveryDate`、エラーは `AlreadyPlaced` など 5 種 | `order/Order.scala` | 和型と `match` で書ける（S0 で `Placed \| Shipped` と `AlreadyShipped` を確認済み） |
| Scala 版は `decide`（`Either[OrderError, List[OrderEvent]]`）、`evolve`、`replay`、事前条件 `canApply` | `order/OrderDecider.scala` | Souther の behavior は**出力が和**。`decide` は `Event \| Error` の形になる。`List<Event>` を返せるかは S-B の最初に確かめる |
| S0 で、`Stock(onHand - qty)` は E2011 警告（`invariant` を破りうる構築） | S0 結果 | `evolve` の「在庫を減らす」系で同じ指摘が出る。**`guard` で書き直す流れ**を第 3 章に入れる |
| `replay`（履歴を畳む）の補題を Stainless は証明した | `OrderProperties.scala` | Souther は `fold` を書けるが、**証明はない**。例と十分性で受ける。S0 で `fold` の `stops` は `not resolved` になった |

## 範囲（Unit）

| Unit | 成果物 | 置き場所 |
| :-- | :-- | :-- |
| 値オブジェクト | `Quantity`・`ShelfLifeDays`・`PurchaseUnit`・`LeadTimeDays`・識別子。商品構成（`Composition`）の最小版（`scale` は数量 × 個数） | `bouquet/product.sou` |
| 受注の Decider | `OrderState`・`OrderCommand`・`OrderEvent`・`OrderError`、`decide`・`evolve`・`replay`。`shipDateOf`（S-A）を呼ぶ | `bouquet/order.sou`（`ship.sou` は分けたまま `import`） |
| 検査 | `series.js` の設定は変えない（件数は記録から差し込む）。保存出力の追加のみ | `docs/article/bouquet-formal-methods-souther/results/` |
| 第 2〜3 章 | テンプレートと生成物 | `docs/article/bouquet-formal-methods-souther/` |
| つなぎ | `mkdocs.yml` のナビ、目次、`index.md`、`outline.md` の状態、CI は変更なし | 既存ファイルの編集 |

新規ファイルは上の表のものだけです。外部ライブラリの追加はありません。

## 設計の判断（承認してほしい）

1. **複数ファイルのモジュール間 `import` を使う。** `order.sou` が `ship.sou` の `shipDateOf` を使う形にする。S-A の CI（`souther examples` に全ファイルを渡す）のまま動くか、最初に確かめる。動かないときは、`-cp` が要るか確かめ、結果を章に書く
2. **`decide` の出力の形。** 案 (a)：`behavior decide : (state, command) -> Events | OrderError`（`Events` は `List<Event>` の newtype）。案 (b)：コマンドごとに behavior を分ける（`place`・`ship`・`changeDeliveryDate`）。**推奨は (b)。** Souther の `behavior` は「入力と全ての出力」を宣言する単位で、`>->` で合成できる（Scala 編の 1 つの `decide` より、境界が見える）。(b) で書けない場合だけ (a) に倒す
3. **数量の上限は置かない**（Scala 編と同じ。`Int` の範囲は Souther の `stops` が指摘するかを確かめ、指摘されたら第 2 章で、業務の上限の仮定 A-S2 を `invariant` に置く）。上限の値は、指摘が出たときにあなたに確認する
4. **`from` に当たるものは書かない**（`invariant` と復号に任せる）。Scala 編との差として章に書く。必要が出たら、`attempt` 形式（`... as name else ...`）を使う

## ステップ計画

| # | ステップ | 結果 | 承認ゲート |
| :-- | :-- | :-- | :-- |
| 0 | Scala 編の第 2〜3 章と `ValueObjectSpec`・`PlaceOrderSpec`・`ShipOrderSpec`・`ChangeDeliveryDateSpec` を再読し、差分の一覧と、書く例の一覧を作る | 一覧 | |
| 1 | `import` と、`Events` の形（判断 1・2）を、使い捨てで確かめる | 結果の表 | |
| 2 | **Red**：値オブジェクトの例を先に書き、`pending` を確認。**Green**：`invariant` を書く。誤実装（`invariant` を外す）で、例と十分性がどう言うかを保存 | 保存出力 | |
| 3 | 商品構成の最小版（`scale`）と、`stops` の指摘（桁あふれ）を確認し、仮定 A-S2 の要否を決める | 保存出力 | あれば確認 |
| 4 | **Red/Green**：`place`・`ship`・`changeDeliveryDate` の例を先に、次に実装。`match` の腕を消して E1201 を保存。`Shipped` からの出荷が `AlreadyShipped` になる例 | 保存出力 | |
| 5 | `evolve`・`replay` と、在庫を減らす系の E2011 警告 → `guard` で直す流れ | 保存出力 | |
| 6 | 記録の更新（`gulp article:record`）、テンプレート、第 2〜3 章の執筆（Scala 編の同じ章との差を最後に一覧）、`article:check`（4 連載） | 緑 | |
| 7 | つなぎ（ナビ、目次、`outline.md`）、PR、CI | 緑 | |
| 8 | 終了報告 | `bolt_sb_report.md` | **ここ** |

## 範囲に含めないこと

- 在庫・ロット、発注（S-C）、Java との統合・比較報告書（S-D）、TLA+・SPIN
- 届け日変更の時間的な性質（TLA+ の領分。Scala 編を参照）。`ChangeDeliveryDate` の**純粋な判定**（在庫が足りるか、出荷済みでないか）だけ書く

## リスク

- Souther の仕様の読み違い（構文）。S-A のように、書いて報告を読んで直す。分からないときは `souther doc` で仕様を読む
- `fold`・リストの `stops` が `not resolved` のまま残る。**隠さず**、第 3 章の「保証されないこと」に書く
- 第 2〜3 章が長くなる。Scala 編の半分程度に抑える（類推で、実測ではない）

## 承認してほしいこと

1. 上の範囲・ステップで始めてよいか
2. 判断 2：`decide` はコマンドごとの behavior に分ける案 (b)（推奨）でよいか
3. 判断 3：数量の上限は、`stops` が指摘したときにあなたに確認する、でよいか
