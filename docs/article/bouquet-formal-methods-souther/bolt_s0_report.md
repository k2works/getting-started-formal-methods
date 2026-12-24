---
type: Report
title: "Bolt S0 結果（Souther 比較編の実現性の確認）"
description: "Souther 0.5.1 と JDK 25 がこのクラウドで動くかの実測結果と、章構成の修正案"
tags: [article, bouquet-formal-methods, souther, report]
status: approved
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T09:00:00Z }
sources:
  - resource: bolt_s0_plan.md
---

# Bolt S0 結果

使い捨てのスクラッチ（`/tmp/s0`）で測りました。リポジトリは未変更です。モデルは `ship.sou`（INV-02）、`purchase.sou`（INV-04・05）、`order.sou`（INV-09 と在庫の減算）、`lots.sou`（ロットの `List` と `fold`）の 4 本です。

## 結果表

| 点 | 結果 | 実測 |
| :-- | :-- | :-- |
| S0-1 入手 | できた（API は不可） | `souther` 0.5.1 は `https://github.com/souther-lang/souther/releases/download/v0.5.1/souther`（約 22 MB、単一の実行ファイル）で取れた。JDK 25 は Temurin 25+36 を GitHub Release（`adoptium/temurin25-binaries`）から取れた（約 140 MB）。`api.adoptium.net` と GitHub の releases API はプロキシが拒否するので、**直接の URL を使う**。Maven は使っていない |
| S0-2 出荷日（INV-02） | できた | `Date.addDays(-1, delivery)` と例 2 行で `adequacy: satisfied`。**`stops` が「`delivery` が `Date` の下端から 3 日以内だと、この計算は止まる」と指摘**し、`invariant` で境界を宣言する提案まで出した。`souther run` で `-999999999-01-01` を入れると `ConstraintViolation` |
| S0-3 境界の取り違え | できた（INV-05 で） | 下の「S0-3 の詳細」。INV-02 は比較を含まないので、`>=` と `>` の取り違えは INV-05（リードタイム）で作った |
| S0-4 数量と不変条件 | できた | `invariant value >= 1` の `Quantity` に対し、**ON 点（値 1）の例がないと `!` で指摘**。`Stock(onHand.value - qty.value)` は **E2011 警告**（「この節が成り立つことは、ここまでで分からない」）で、`guard` を勧める |
| S0-5 状態と業務結果（INV-09） | できた | `data Order = Placed \| Shipped` を `match` で処理。**`Shipped` の腕を消すと E1201「`Order` の全ケースを覆っていない。`Shipped` を足せ」でコンパイルが通らない**。出荷済みからの出荷は `AlreadyShipped` を返す |
| S0-6 在庫・購入単位 | 一部できた | `List.fold` と `invariant uniqueLotIds = List.allDistinctBy(.lotId, value)` が書けた。購入単位の剰余は演算子 `%` がなく `Int.floorMod`。**ロットの引当（FEFO、複数ロット）と INV-12 は書いていない**（S-C で扱う） |
| S0-7 出力と検査ツール | できた（読んだだけ） | `souther examples --format json`（`schemaVersion` 28）に、`adequacy`・モジュール・behavior ごとの `rows`・`signature`・`partition`・`branch` などがある。既存の `ops/scripts/article/series.js` は連載ごとの設定（ログの読み方・記録の検査）を持つので、Souther 用の設定を足せば接続できる見込み。`--lang ja` で報告が日本語（JSTQB の用語）になる |

## S0-3 の詳細（INV-05 の `>=` を `>` に変えた変異）

| 状況 | 例の結果 | `--strict` | 報告 |
| :-- | :-- | :-- | :-- |
| 例 3 行（境界の行なし）・原本 | 通る | 落ちる（7 件の `!`） | ON 点の例がない、など |
| 例 3 行・変異 | **通る（変異は生き残る）** | 落ちる | 例では見つからないが、報告は境界の例がないと言う |
| `--generate` で境界の行を足した 6 行・原本 | 通る | 1 件の `!` が残る（2 つの式を区別する行がない） | 残りは、リードタイムと日付の差の 2 変数の境界 |
| 6 行・変異 | **例 1 件が落ちる（E1905）**。「Accepted のはずが TooEarly」 | 落ちる | 変異は例で殺される |

つまり、**Stainless が事後条件の反例で見つける取り違えを、Souther は「境界の例がない」と先に指摘し、境界の例を足すと変異が例で落ちる**、という流れが成り立ちます。同じ誤りの 2 つの見つけ方、という第 1 章の見せ場は、INV-05 の題材で成立します。

## 見つかった注意点

1. **`%` がない。** 剰余は `Int.floorMod(dividend, divisor)`。`Unit` の `invariant value >= 1` があっても、除数ゼロの扱いは `floorMod` の署名側で決まる（今回は警告なしで通った）
2. **`match` の腕の書き方**は `| Placed { orderId } -> …`（`{ }` の腕ではない）。仕様の `match` の節を読んでから書く必要があった
3. **`fold` の中の算術は `stops` が「決められない」と言う**（`not resolved`）。止まらないとも止まるとも言わない。この「分からない」を隠さない点も、記事で書く
4. **`souther fmt --check` は 1 行 1 行まで揃える**（`exposing ( x )`、`|` の桁そろえ）。手書きのモデルは `souther fmt -w` を通してから載せる
5. **JDK 25 の置き場所は約 300 MB。** CI やクラウドでは、毎回取るかキャッシュする

## 章構成の修正案（承認が必要）

- **第 1 章**は INV-02 のまま、見せ場を「`stops` が `Date` の端を見つけ、`invariant` で境界を宣言する」に変える（Kotlin 版の bmc4j が `Long.MIN_VALUE` を見つけたのに対応）。`>=` と `>` の取り違えは、Scala 版でも第 5 章に置いているので、**第 5 章（INV-04・05）の見せ場に移す**
- 第 4 章（在庫・ロット）の範囲は、**ロット一覧の不変条件と `fold`、引当の最小版**までとし、FEFO（INV-12）は書けるか S-C の最初に確かめる。書けなければ、書けなかったと記す
- 第 6 章の「`depends on`、`fake`、Java から呼ぶ」は、S0 では**未確認**（生成クラスを Java から呼ぶ部分と、Maven で `raoh` を取る部分）。S-D の計画の前に確かめる

## 次

Bolt S-A（ウォーキングスケルトン）の計画を書きます。範囲は、`apps/bouquet-souther/` の雛形、検査ツールの Souther 設定（`--series=souther`）、序・第 1 章です。
