---
type: Plan
title: "Bolt S-C 計画（Souther 編・第 4〜5 章：在庫・ロットと発注）"
description: "ロットの引当（INV-01・06・07・12）と発注（INV-04・05）を Souther で書き、境界値の 4 点と変異を実測する計画。承認待ち"
tags: [article, bouquet-formal-methods, souther, plan]
status: approved
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T09:50:00Z }
sources:
  - resource: souther_bolt_sb_report.md
  - resource: souther_bolt_s0_report.md
---

# Bolt S-C 計画

Bolt S-B は PR 37 で 2026-12-24 にマージ済みです。この計画は、2026-12-24 に k2works が「承認」しました（3 つの判断は提案どおり）。

## 目的と完了条件

Scala 編の第 4〜5 章（在庫・ロット：INV-01・06・07・12、発注：INV-04・05）を Souther で書き、**境界値の 4 点（ON・OFF・IN・OUT）と、変異（`>=` を `>` に変える）が、報告にどう現れるか**を実測します。この連載の中心の比較（証明と十分性の測定）が、いちばん見える章です。

| 完了条件 | 確かめ方 |
| :-- | :-- |
| ロットの `invariant`（INV-01）、使える日（INV-06）、総量の保存（INV-07）、予定在庫（INV-12）が書ける | `souther examples --strict` が `satisfied`。壊した版で、例または十分性が指摘する |
| 先に期限が来るロットから引き当てる（FEFO）が書ける | 複数ロットの例が通り、並べ替えを外すと例が落ちる |
| 発注の INV-04（購入単位の倍数）・INV-05（リードタイム）が書ける | `>=` → `>` の変異が、**境界の行がないと例を通り抜け、`--strict` が止める**。行を足すと例が落ちる（S0 で確認済み）を、章に保存 |
| 他の連載が壊れない、CI が緑、写経できる | `article:check`（4 連載）、`node --test`、承認ゲート |

## 先に分かっていること（根拠）

| 事実 | 出どころ | 影響 |
| :-- | :-- | :-- |
| Scala 編の `Lot` は `available`・`reserved` ≥ 0 と、入荷日 ≤ 期限（INV-01）。使える日は「入荷日 ≤ 出荷日 ≤ 期限」（INV-06）。総量は `available + reserved` の合計（INV-07） | `inventory/Lot.scala`・`Allocation.scala` | `Count`（0 以上）と `Lot` の `invariant` で書ける。使える日の比較には、境界が 2 本ある（入荷日と期限） |
| Scala 編の `allocate` は、並び順（`insertByExpiry`）に従って先頭から引き当てる。**INV-12 は FEFO ではなく予定在庫の漸化式**（`projectedStock`） | `Allocation.scala`・`Projection.scala` | FEFO は `List.sortBy` で並べてから引き当てる形で書く。INV-12 は `List.fold` の合計で書く |
| 試作（`/tmp`、リポジトリ外）で、`Lot`・`allocate`（`List.fold`）・`List.sortBy` は、コンパイルでき、例が通った | 本日の試作 | 複数ロットは書ける見込み。**ただし報告は `partial`**：`fold` の `stops` は `not resolved`、使える日の比較は「読めていない」（`not read`）と出る。隠さず、章の「保証しないこと」に書く |
| 発注は、S0 の試作（`purchase.sou`）で、`Int.floorMod` の倍数検査、`guard` の日付比較、`--generate` の 6 行まで確認済み。`%` はない | S0 の報告 | そのまま章にできる |

## 範囲（Unit）

| Unit | 成果物 | 置き場所 |
| :-- | :-- | :-- |
| 在庫 | `Count`・`LotId`・`Lot`・`Pick`・`Allocation`、`usableOn`・`totalOf`・`usableAvailable`・`byExpiry`・`allocate`、予定在庫 `projectedStock` | `bouquet/stock.sou` |
| 発注 | `PurchaseUnit`・`LeadTimeDays`・発注の依頼と結果、`placePurchase`（INV-04・05） | `bouquet/purchase.sou` |
| 検査 | `series.js` は変えない（件数は記録から差し込む）。保存出力と記録の更新のみ | `docs/article/bouquet-formal-methods-souther/results/` |
| 第 4〜5 章 | テンプレートと生成物 | `docs/article/bouquet-formal-methods-souther/` |
| つなぎ | `mkdocs.yml`・目次・`outline.md`・`index.md`（既存ファイルの編集） | |

新規ファイルは、上の表のものだけです。外部ライブラリの追加はありません。

## 設計の判断（承認してほしい）

1. **引当の範囲は `allocate` まで。** Scala 編の `release`（解放）・`consume`（消費）・`receive`（入荷）は書かない。Kotlin 編も同じ範囲です。第 4 章の「保証しないこと」に、書かなかったことを書く
2. **FEFO は、引当の前に `byExpiry`（`List.sortBy`）で並べる。** Scala 編のように、入荷のたびに並びを保つ形（`insertByExpiry`）は書かない。並べ替えを外す変異で、例が落ちることを保存する
3. **総量の保存（INV-07）は、例で支える。** `allocate` の前後で `totalOf` が変わらないことを、型や `ensuring` で言う方法は、この連載の範囲では見つかっていない。**見つからなければ**「証明していない」と書き、`invariant` で言える形（`Allocation` に総量を持たせる）を試して、結果を報告する
4. **複数単品の引当は書かない**（Scala 編・Kotlin 編と同じ。1 回の引当は、1 つの単品）

## ステップ計画

| # | ステップ | 結果 | 承認ゲート |
| :-- | :-- | :-- | :-- |
| 0 | Scala 編の第 4〜5 章と、`InventorySpec`・`PurchaseSpec` を読み直し、書く例の一覧を作る | 一覧 | |
| 1 | **Red**：`Lot` の `invariant`（INV-01）と使える日（INV-06）の例を先に書く。ON・OFF の行がないと言われる報告を保存。**Green**：行を足す | 保存出力 | |
| 2 | `totalOf`・`usableAvailable`（`fold`）と、`fold` の十分性（先頭だけ・種だけに置き換えても落ちない、が要求する行）を保存 | 保存出力 | |
| 3 | `byExpiry` と `allocate`（複数ロット）。並べ替えを外す変異・引き当てる数を間違える変異を保存。INV-07 の扱い（判断 3）を試す | 保存出力 | あれば確認 |
| 4 | 予定在庫（INV-12）：`fold` による合計と、日をまたぐ例 | 保存出力 | |
| 5 | 発注（INV-04・05）：S0 の試作を repo の形（`souther fmt`）に。`>=` → `>` の変異と、`--generate` の行を保存 | 保存出力 | |
| 6 | 記録の更新、テンプレート、第 4〜5 章の執筆（Scala 編との差を最後に一覧）、`article:check`（4 連載）、`node --test` | 緑 | |
| 7 | つなぎ、PR、CI | 緑 | |
| 8 | 終了報告 `bolt_sc_report.md` | | **ここ** |

## 範囲に含めないこと

- 解放・消費・入荷、複数単品、在庫の永続化。分割入荷と L-02（Scala 編の第 6 章）。Java との統合（S-D）
- 在庫の二重引当（INV-10・15）：Souther に並行がない（Scala 編・TLA+・SPIN を参照）

## リスク

- `fold` と使える日の比較が、報告で「読めていない」と出て、`--strict` が通らない可能性。そのときは、**型や `invariant` を作り直して**読ませる形を試し、できなければ「`--strict` を通さない箇所を、理由つきで記録する」か、**範囲を縮める**（あなたに相談します）
- `allocate` の例が、リスト 2 つ以上で冗長になる。`souther fmt` で縦に長くなる（S-B の order.sou は 700 行になりました）。本文には、印をつけた短い範囲だけを差し込みます
- 第 4〜5 章が長くなる。Scala 編の半分程度に抑える（類推で、実測ではない）

## 承認してほしいこと

1. 上の範囲・ステップで始めてよいか
2. 判断 1：`release`・`consume`・`receive` を書かない（範囲は `allocate` まで）でよいか
3. 判断 3：INV-07 の保存は、見つからなければ「例で支える」と書く、でよいか
