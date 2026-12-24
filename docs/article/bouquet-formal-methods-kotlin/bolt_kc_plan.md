---
type: Plan
title: "Bolt K-C 計画（Kotlin 版・第 4〜5 章：在庫とロット、発注と購入単位）"
description: "在庫の引当・総量保存・予定在庫（INV-01・06・07・12）と、発注の購入単位・リードタイム（INV-04・05）を Kotlin に移す計画。承認待ち"
tags: [article, bouquet-formal-methods-kotlin, plan]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T03:10:00Z }
sources:
  - resource: bolt_kb_report.md
  - resource: outline.md
---

# Bolt K-C 計画

コーディネーターの判断で、返信を待たずに書いた計画です（k2works の承認ではありません）。**実装は、この計画への k2works 本人の承認を待ちます。**

## 目的と完了条件

Scala 版の第 4〜5 章を Kotlin に移します。Scala 版は在庫を `List[Lot]` の再帰と補題で証明しました。Kotlin 版は、**ロット数を区切った bmc4j の証明**と、**Kotest の性質テスト**に書き分けます。K-B で分かった限界（掛け算・ループは重い）を、最初から計画に織り込みます。

| 完了条件 | 確かめ方 |
| :-- | :-- |
| 在庫（`Lot`・`Stock`・`InventoryDecider`）と発注（`PurchaseOrder`・`PurchaseDecider`）が Kotlin で動く | Scala 版の `domainTest` の在庫・発注の分に相当する Kotest が通る |
| INV-01・06・07 を、**ロット数を区切って**証明する | bmc4j が緑（案：ロット 3 つまで）。引当の検査を壊した誤実装で反駁される |
| INV-04・05（購入単位の倍数・リードタイム）を全値で証明する | 数量・日数が `Long` の全値で緑。境界（以降／より後）の変異で反駁される |
| INV-12（予定在庫の式）を性質テストで確かめる | Kotest。証明の範囲外であることを、第 4 章に書く |
| 第 4〜5 章を写経できる | `gulp article:check --series=kotlin` と CI が緑 |

## 先に分かっていること

| 事実 | 影響 |
| :-- | :-- |
| Scala 版の在庫は `List[Lot]` の再帰（`reserve`・`release`・`consume`・`allocate`）で、ロットの総量保存を補題に分けて証明した（Bolt 4 で終わらない証明を補題に分けた） | Kotlin は再帰でなく `for` ループで書く。bmc4j はループを展開するので、**ロット数と引当の手数に上限**を置く |
| K-B の実測：`Long` の掛け算を重ねる性質は、個数 64 個まで・行数 2 までで限界。INV-09 は 3 手まで | 総量の足し算（INV-07）は掛け算がないので、もう少し伸びる見込み。**実測してから範囲を決める**（Step 1 の最初の仕事） |
| 数量の上限 A-K1（1,000,000）がある | ロットの数量・総量は `Long` に収まる（ロット数 × 上限）。桁あふれの心配は小さい |
| 購入単位の倍数の判定は `%`（剰余） | JBMC が剰余をどれだけ速く扱えるかは未測定。Step 1 で測る |
| `Day`・`DeliveryDate` は K-A・K-B で作った（前日が作れない最小の日を除く） | 品質維持期限・入荷日にも、同じ `Day` を使う |

## 範囲（Unit）

| Unit | 成果物 | 置き場所 |
| :-- | :-- | :-- |
| `unit-inventory` | `LotId`・`Lot`（利用可能・引当済・入荷日・期限）、`Pick`、`Stock`、`InventoryCommand`・`Event`・`Error`、`InventoryDecider`（`decide`・`evolve`・`replay`）、`Allocation`（`usableOn`・`allocate`・`reserve`・`release`・`consume`）、`Projection`（予定在庫） | `domain/src/main/kotlin/bouquet/inventory/` |
| `unit-purchase` | `PurchaseOrder`・`PurchaseStatus`・`PurchaseCommand`・`Event`・`Error`、`PurchaseDecider`（`decide`・`evolve`）、`Bridge`（発注から入荷予定・ロットへ） | `domain/src/main/kotlin/bouquet/purchase/` |
| テスト | Scala 版の在庫・発注の `*Spec` を Kotest に移す。INV-12 と FEFO の性質テストを足す | `domain-test/` |
| 証明 | `InventoryProofs`（INV-01・06・07、ロット数を区切る）、`PurchaseProofs`（INV-04・05、全値） | `domain-proofs/` |
| 記事 | 第 4・5 章のテンプレートと生成物、保存した出力、記録の更新、K-C 終了報告 | `docs/article/bouquet-formal-methods-kotlin/` |

## 設計の判断（承認してほしい）

1. **FEFO（期限の早いロットから使う）を実装するか**。Scala 版の `allocate` は FEFO で、並びは証明せず ScalaCheck で確かめました（ADR 0004）。
   - (a) **実装する（推奨）**。ロットを期限の昇順に並べて前から引く。並びの正しさは Kotest の性質テストで確かめ、bmc4j は総量保存・非負・期限切れ不使用だけを証明する。Scala 版と同じ構造になり、第 4 章で「何を証明し、何をテストに回すか」を同じ土俵で比べられる
   - (b) 実装しない。引当は「使えるロットを順に引く」だけにして、並びは問わない。第 4 章は短くなるが、Scala 版との比較が弱くなる
2. **INV-12（予定在庫の式）をどう扱うか**。Scala 版は ScalaCheck が主で、日付をまたぐ総和は補題に分けても重く、証明できた範囲だけを補題として記録しました。
   - (a) **性質テストだけにする（推奨）**。Kotest で、日を進めたときの増分の式を確かめる。bmc4j では証明しない理由（日付をまたぐ総和は、ループの展開で膨らむ）を、第 4 章に実測つきで書く
   - (b) 小さい範囲（ロット 2 つ・3 日）だけ bmc4j で証明する。実測次第で、足せるなら足す
3. **在庫の引当の証明範囲**：Step 1 の実測で決めます。案は「ロット 3 つまで、引当の手数 1」です。終わらなければ、2 つまで下げて記事に書きます（K-B と同じ流儀）。

## ステップ計画

| ステップ | 内容 | ゲート |
| :-- | :-- | :-- |
| 1 | **実測**：ロット 3 つの総量保存、`%` の判定、ループの展開を、bmc4j で小さく試す。どこまで全値で、どこから区切るかを決める | 実測結果を、承認ゲートで報告 |
| 2 | `unit-purchase` の Red（Kotest と証明）→ Green。購入単位・リードタイムの境界を押さえ、検査を外した誤実装・「以降」を「より後」に変えた変異で反駁を確かめる | 緑と反駁の記録 |
| 3 | `unit-inventory` の Red → Green。`Lot` の不変条件、`allocate`（FEFO）、`decide`・`evolve`。INV-01・06・07 の証明（ロット数を区切る）。引当の検査を壊した誤実装で反駁 | 緑と反駁の記録 |
| 4 | `Projection`（予定在庫）と INV-12 の性質テスト。`Bridge`（発注 → 入荷予定・ロット） | 緑 |
| 5 | 記録・テンプレート、第 4・5 章の執筆、`gulp article:check --series=kotlin`、`node --test`、CI | 緑 |
| 6 | 終了報告。**ユーザーの確認待ち**：FEFO・INV-12 の扱い、証明範囲の区切り | 承認ゲート |

TDD の三原則は変えません（テストを先に書き、失敗を確認してから最小の実装）。

## リスク

| リスク | 対応 |
| :-- | :-- |
| ロット数を増やすと bmc4j が終わらない | Step 1 で実測し、終わる範囲に区切る。区切りは記事に書く。区切りの外は性質テスト |
| 剰余（`%`）が重い | 重ければ、購入単位の範囲を区切って証明し、全値は性質テストに回す |
| 範囲を狭めると、Scala 版との差が「弱い」と読まれる | 第 4 章に、保証が及ぶ範囲を表で示す（K-B の第 3 章と同じ）。第 10 章で、型・有界・モデルの役割を肯定的にまとめる |
| main への PR が Rust 版と衝突する | `series.js`・`mkdocs.yml` は、Rust 版と同じ並びで足す。K-B のマージで衝突は解消済み |

## 承認してほしいこと

1. この Bolt の計画（Step 1〜6）
2. 設計の判断 1（FEFO は実装する）と 2（INV-12 は性質テスト）の案。変えたければ、返信で教えてください
