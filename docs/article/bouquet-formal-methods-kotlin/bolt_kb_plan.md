---
type: Plan
title: "Bolt K-B 計画（Kotlin 版・第 2〜3 章：値オブジェクトと Decider）"
description: "Quantity などの値オブジェクト、Either、商品構成、受注の Decider（INV-03・09）を Kotlin に移す計画。承認待ち"
tags: [article, bouquet-formal-methods-kotlin, plan]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T01:30:00Z }
sources:
  - resource: bolt_ka_report.md
  - resource: outline.md
---

# Bolt K-B 計画

コーディネーターの判断で、返信を待たずに書いた計画です（k2works の承認ではありません）。**実装は、この計画への k2works の承認を待ちます。** あわせて、PR 22 のマージと `Day` の設計の確定も、k2works の承認待ちです（K-B は PR 22 の上に積みます）。

## 目的と完了条件

Scala 版の第 2〜3 章（INV-03 数量は正、INV-09 出荷は多くて 1 回）を Kotlin に移し、**Stainless の補題で言っていたことを、bmc4j と Kotest でどこまで言えるか**を実測で見せます。

| 完了条件 | 確かめ方 |
| :-- | :-- |
| 値オブジェクトと商品構成が Kotlin で動く | Scala 版の `ValueObjectSpec`・`ItemSpec`・`CompositionSpec`・`CompositionPropertySpec` に相当する Kotest が緑 |
| Decider（`decide`・`evolve`・`replay`）が動く | `PlaceOrderSpec`・`ShipOrderSpec`・`ChangeDeliveryDateSpec`・`OrderPropertySpec` に相当する Kotest が緑 |
| INV-03・INV-09 の証明が、Scala 版との**違いつきで**書ける | bmc4j の証明が緑。誤実装（検査を外す）で反駁されることを、各要求で確認 |
| 第 2〜3 章を写経できる | `gulp article:check --series=kotlin` が緑。CI が緑。承認ゲートで k2works が手順をたどる |

## 先に分かっていること（この計画の根拠）

| 事実 | 出どころ | 影響 |
| :-- | :-- | :-- |
| Scala 版の `Quantity` は `BigInt`。`Composition.scale` は、数量 × 個数を計算する | `product/Values.scala`・`Composition.scala` | Kotlin の `Long` では、**掛け算が桁あふれする**。第 1 章の `Long` の端と同じ種類の発見が、第 2 章で起きる見込み |
| `Composition` は `List` を再帰で処理し、補題で「サイズ・単品・合計」を証明している | `Composition.scala` | bmc4j は、ループ・再帰を**展開の上限**までしか調べない（既定の上限は自動、最大 16）。**入力の全部ではなく、長さ N 以下の全部**になる。ここが Stainless との最大の違い |
| `OrderDecider` の `evolve` は事前条件 `canApply`。履歴 `replay` の補題で INV-09 を言っている | `OrderDecider.scala`・`OrderProperties.scala` | 履歴の長さを区切った検査になる。長さ N 以下の、**すべての命令の列**を調べる形に書く |
| Kotlin に `Either` は標準でない | — | Arrow の `Either`（`domain` が `api` で持っている）。`Raise`（`either { }`）も紹介する |

## 範囲（Unit）

| Unit | 成果物 | 置き場所 |
| :-- | :-- | :-- |
| `unit-product` | `Quantity`・`ShelfLifeDays`・`PurchaseUnit`・`LeadTimeDays`・識別子、`ProductError`、`Item`、`Composition`（`from`・`scale`・`requiredItems`） | `domain/…/bouquet/product/` |
| `unit-order` | `Order`・`OrderState`・`OrderCommand`・`OrderEvent`・`OrderError`、`OrderDecider`（`decide`・`evolve`・`replay`・`canApply`・`applicable`） | `domain/…/bouquet/order/` |
| テスト | Scala 版の仕様（`*Spec`）を Kotest に移す。件数は Scala 版（`domainTest` 97 件のうち、product・order の分）と対応づけて数える | `domain-test/` |
| 証明 | `QuantityProofs`・`CompositionProofs`・`OrderDeciderProofs`（INV-03・09） | `domain-proofs/` |
| 記事 | 第 2・3 章のテンプレートと生成物、保存した出力、記録ファイルの更新 | `docs/article/bouquet-formal-methods-kotlin/` |

## 設計の判断（承認してほしい）

1. **`Quantity` に上限を置くか**。Scala 版は `BigInt` で上限がありません。Kotlin の `Long` では、掛け算の桁あふれを避けるために選びます。
   - (a) **`Quantity` は 1 以上、上限 `MAX_QUANTITY`（案：1,000,000）**。上限が**新しい業務の仮定（A-K1）**になります。第 2 章で、bmc4j が `scale` の桁あふれを見つけ、上限を決める流れにします。`scale` の個数にも同じ上限なら、積は `Long` に収まります
   - (b) 上限なし。`scale` が `Math.multiplyExact` で、桁あふれしたら `Either` の `Left` を返す。業務の仮定は増えませんが、`scale` の型が `Either` になり、呼ぶ側が増えます
   - **推奨は (a)**。花束の個数に 100 万を超える注文は、業務の通常の範囲にありません。ただし**業務の上限は要件定義の話**なので、k2works の判断が要ります。(b) は練習問題に回せます
2. **履歴・リストの検査は「長さ N 以下」と書く**。bmc4j の展開の上限（既定は自動で最大 16）を、`@BmcProof(unwind = …)` で明示します。章には「Stainless は任意の長さ、bmc4j は N 以下」と、**保証の差を書きます**。N は実測（実行時間）を見て決めます
3. **`Either` は Arrow**（Scala 版の `stainless.lang.Either` に対応）。`from` は `Either<ProductError, Quantity>` を返します。第 2 章で `Raise` の書き方を 1 節だけ紹介します（`domain` の本体では使わない）
4. **`evolve` の事前条件**は `require(canApply(…))` のまま。Kotlin では、`require` が実行時の例外になるので、bmc4j が「事前条件を破る呼び出し」を反例として出せます（Scala 版の「INVALID」に対応）
5. **trait にしない理由**（ADR 0003）は、Kotlin でも `object OrderDecider` にして、第 3 章で簡潔に触れます。`interface Decider<S, C, E>` にしない理由が、Kotlin でも成り立つかは、実装時に確かめます（確かめるまで、章には書きません）

## ステップ計画

| # | ステップ | 結果 | 承認ゲート |
| :-- | :-- | :-- | :-- |
| 0 | Scala 版の第 2・3 章と仕様を再読し、Kotlin 版で変える点を一覧にする | 差分の一覧 | |
| 1 | **Red**：`Quantity`・`Item`・`Composition` の Kotest と証明を先に書く（`TODO()`） | 失敗の出力を保存 | |
| 2 | **Green**：`unit-product` を実装。`scale` の桁あふれを bmc4j が見つけるところを保存（判断 1 の前の版） | テスト・証明が緑 | |
| 3 | 判断 1 を反映（上限、または `multiplyExact`）。上限を外すと反駁されることを確認 | 変異の出力を保存 | |
| 4 | **Red**：`OrderDecider` の Kotest と証明（INV-09、`decide` の結果は `applicable`）を先に書く | 失敗の出力を保存 | |
| 5 | **Green**：`unit-order` を実装。誤実装（出荷済みの再出荷を許す）で、証明が反駁されることを確認 | テスト・証明が緑 | |
| 6 | 記録ファイル・テンプレート、第 2・3 章の執筆 | `chapter-02.md`・`chapter-03.md` | |
| 7 | 検査（`article:check`・`node --test`・CI）、`mkdocs.yml` と目次の更新 | 緑 | |
| 8 | 終了報告 | `bolt_kb_report.md` | **ここ** |

## 範囲に含めないこと

- 在庫・発注（K-C）、TLA+・SPIN・Lincheck（K-D）、Event Sourcing（K-E）
- `CommandHandler`（`application` 層）。Scala 版の第 9 章に当たる
- Kotlin のコード整形ツールの導入

## リスク

- bmc4j の実行時間：リストと再帰を含む証明は、K0 で 40 秒台の例があった。N を大きくすると、CI の時間が伸びる。N は実測で決め、CI のタイムアウト（20 分）を見る
- bmc4j が `Either`（Arrow）や `sealed` の網羅を扱えない可能性：K0 では動いた。`List` の拡張関数（`map`・`fold`）は未確認。使えないときは、ループ（`for`）で書く
- 業務の仮定（判断 1）が決まらないと、第 2 章の核が決まらない。(a) を仮に進め、(b) に変わった場合は、`scale` を直す（小さな手戻り）

## 承認してほしいこと

1. 上の範囲・ステップで始めてよいか
2. 判断 1：`Quantity` の上限（案：1,000,000。**新しい仮定 A-K1**）を置く (a) か、上限なしで `multiplyExact` の (b) か
3. PR 22（K-A）のマージの判断（K-B は、これを土台にします）
