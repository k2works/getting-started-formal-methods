---
type: Report
title: "Bolt K0 結果（Kotlin 版の実現性の確認）"
description: "bmc4j 0.7.0・Lincheck 2.39・Kotest 6.2.5 が、このクラウドで動くかの実測結果と、第 1・8・9 章の方針"
tags: [article, bouquet-formal-methods, kotlin, report]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T01:10:00Z }
sources:
  - resource: bolt_k0_plan.md
---

# Bolt K0 結果

使い捨ての Gradle プロジェクト（`/tmp/k0`。リポジトリは未変更）で測りました。題材は出荷日（`shipDate(d) = d - 1`、日数は `Long`）、`Quantity`（`value class` + `require`）、`Either` と `sealed interface` の Decider、非原子な在庫の引当です。

## 結果表

| 点 | 結果 | 実測 |
| :-- | :-- | :-- |
| K0-1 環境 | できた（要ミラー） | JDK 21.0.13、Gradle 8.14.3、Kotlin 2.4.20、Arrow 2.2.3、Kotest 6.2.5。`repo1.maven.org` は 429。Gradle の初期化スクリプトで、依存を `maven-central.storage-download.googleapis.com` から取るようにして解決（Scala 版と同じ手当て） |
| K0-2 bmc4j | できた | 0.7.0（紹介記事の 0.6.0 より新しい）。`value class` の `require`（`assumeValid`）、`Either`・`sealed interface`・`List` を含む関数で動く。**証明は `Long` の全値**に対する（範囲を区切るのはループの展開だけ） |
| 　反例 | 出る | 当日の実装は `d = -1` で REFUTED。`assume` を外すと `d = Long.MIN_VALUE` で `shipDate` の桁あふれを検出（`Long.MIN_VALUE` の回帰は Scala 版の `BigInt` では起きない） |
| 　時間 | 2〜43 秒 | 単純な性質は約 2 秒。`Either`・`sealed` の関数は 13〜24 秒、`List` を含む合計は 43 秒（7 件で 46.5 秒、並列 4）。結果はキャッシュされる（再実行は即時） |
| K0-3 Lincheck | できた | 2.39。非原子な引当（在庫 1 に 2 件の `reserve`）で、二重引当の**具体的な交錯**を出す（`available ➜ 1` → switch → `available = -1`）。`@Synchronized` を付けると通る。Java エージェントの動的読み込みの警告が出る |
| K0-4 代替 | できた | `Exhaustive.longs(-1000..1000)` の全数、`Arb.long()` の標本。標本は `Long.MIN_VALUE` を **393 回目で**見つけた（Kotest が端の値を混ぜるため。任意の 1 値だけが悪い場合は見つからない） |

## 見つかった注意点

1. **bmc4j は、テストソース全体を走査する**。Kotest や Lincheck のテストも「proving」の対象に数えられた（結果は OK だが、無駄に時間がかかる）。→ 記事の実装では、証明用のソースセットを分けて、Kotest・Lincheck と混ぜない
2. **有界ではなく、整数については全値**。計画で「有界検査」と書いていた強さは、整数の範囲では**全入力の証明**に近い。ただし、ループの展開上限（自動、上限 16）と、JDK の標準ライブラリの代替実装（model）の範囲に依存する。第 10 章では「証明済み（Stainless）」と「全入力で検査（bmc4j）」の差を、**前提を書いて**述べる
3. **1.0 前**で、README が「API・DSL・モデルの範囲は動く」と明記している。バージョンを固定し、付録 A に書く
4. `Long` の `d - 1` は桁あふれする。Scala 版の `BigInt`（無制限）との違いを、第 1 章の「予想」に使える（`Long.MIN_VALUE` の出荷日）

## 方針（計画への反映）

- **第 1 章は bmc4j を使う**（Kotest の `Exhaustive` は、代替でなく比較として併用する）。「わざと間違えた実装で反例が出る」「`assume` を外すと桁あふれが見つかる」を、実測の出力で見せられる
- **第 8・9 章は Lincheck を使う**。`NaiveStore` の二重引当を、SPIN の反例（S-01〜S-03）と対応づけて見せられる
- 計画の「有界」の列を「全入力（ループは展開の範囲）」に直す。3 段階（型 / 検査 / サンプル）の名前は、第 10 章で決める
- 環境（付録 A）：Gradle の初期化スクリプトによるミラー、bmc4j 0.7.0 の固定、Java エージェントの警告

## 残したこと

- 在庫のロット（`List` の再帰的な不変条件）や、コマンド列に対する bmc4j の性質は、K0 では測っていません（第 4 章の Bolt で測る）
- Stainless 版と同じ強さの「証明」にはならないこと（ライブラリの代替実装への依存）の細部は、第 4 章までに確かめる

## 次

Bolt K-A（Gradle 雛形、検査ツールの言語対応、序・第 1 章）の計画を書きます。
