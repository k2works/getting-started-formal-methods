---
type: ADR
title: "ADR 0001 - Scala と Stainless のバージョンを固定する"
description: "Stainless 0.11.5 が受け付けるのは LARA 版の Scala 3.11.0-RC1 nightly だけなので、検証対象の domain モジュールだけその版にし、sbt は 1.13.2 にする。"
tags: [adr, scala, stainless, bolt-1]
status: approved
generated: { by: claude-code/claude-opus-5-5, at: 2026-12-20T07:10:00Z }
sources:
  - resource: https://epfl-lara.github.io/stainless/installation.html
  - resource: https://github.com/epfl-lara/stainless/blob/v0.11.5/build.sbt
  - resource: https://github.com/epfl-lara/stainless/blob/v0.11.5/sbt-plugin/src/main/scala/ch/epfl/lara/sbt/stainless/StainlessPlugin.scala
  - resource: ../../development/bouquet/bolt_1_plan.md
---

# ADR 0001 - Scala と Stainless のバージョンを固定する

日付: 2026-12-20

## ステータス

2026-12-20 提案（Bolt 1 ステップ 1 の承認ゲート）

2026-12-21 承認（k2works）

## コンテキスト

コーディング規約（grokkingfp-excersice）は Scala 3.6.4・sbt 1.10.11 です。学習・開発計画のリスク R-09 で、Stainless が対応する Scala とずれる可能性を挙げていました。Bolt 1 のスパイクで次を確かめました。

| 確かめたこと | 結果 |
| :--- | :--- |
| Stainless の最新版 | v0.11.5（GitHub のタグと公式ドキュメント） |
| v0.11.5 がビルドに使う Scala | `3.11.0-RC1-bin-20261213-84c455a-NIGHTLY`（`build.sbt` の `stainlessScalaVersion`）。v0.10.5〜v0.11.4 は `3.10.1-RC1-bin-20260903-e1f9361-NIGHTLY` |
| sbt プラグインが受け付ける Scala | `supportedScalaVersions` は上の 1 つだけ。3.6.4 にすると `Project uses unsupported Scala version: 3.6.4` で読み込みに失敗した |
| Scala の配布元 | プラグインが `scalaOrganization` を `ch.epfl.lara` に切り替え、LARA 版のコンパイラを Maven Central から取る |
| sbt 1.10.11 | `org.scala-lang:scala3-sbt-bridge` を探して失敗した。Stainless 自身が使う sbt 1.13.2 では動いた |
| テストのソース | プラグインはテストのコード（ScalaTest、`java.time`）も抽出しようとして失敗した |
| 証明と反例 | 本体を仮の値にすると `INVALID`、反例 `DeliveryDate(Day(BigInt("0")))` でコンパイルが失敗し、実装後は `valid`（nativez3） |

## 決定

- Stainless は **v0.11.5** に固定する。`sbt-stainless.zip` はコミットせず、`npx gulp stainless:setup` で GitHub のリリースから取得する
- 検証対象の `domain` モジュールは **`3.11.0-RC1-bin-20261213-84c455a-NIGHTLY`（ch.epfl.lara）** を使う
- `domain` のテストは、プラグインを有効にしない `domain-test` モジュールに置く。`domain` の TASTy を読むため同じ LARA 版の Scala を使い、`-experimental` を付ける
- Stainless を使わない今後のモジュール（`application`・`api`）は、規約どおり **Scala 3.6.4** を使う。ただし `domain` に依存するモジュールは、TASTy の互換性から LARA 版以上の Scala が必要になる。Bolt 3 で `application` を作るときにもう一度判断する
- sbt はビルド全体で 1 つなので **1.13.2** にする（規約の 1.10.11 から外れる）
- ソルバーは CI では apt の z3、Nix シェルでは z3 と cvc5 を使う

## 影響

- 規約から外れるのは `domain`・`domain-test` の Scala と、ビルド全体の sbt。コンパイラオプション、scalafmt、ScalaTest・ScalaCheck の版は規約どおり
- nightly 版の Scala に依存するので、Stainless を上げるときは Scala も変わる。上げるときはこの ADR を更新する
- Stainless のライブラリ自身のコンパイル警告（`Catching Throwable` など）が出る。本プロジェクトのコードの警告ではないので許容する
- Maven Central が 429 を返す環境では、`~/.sbt/repositories` で Google のミラー（`maven-central.storage-download.googleapis.com`）に向けると取得できた（コミットはしない）

## コンプライアンス

- `apps/bouquet/build.sbt` の `stainlessScalaVersion` と `ops/scripts/stainless.js` の `STAINLESS_VERSION` が、この ADR と一致していること
- GitHub Actions の `bouquet-scala.yml` が、`compile`（Stainless の検証）で失敗すること

## 備考

- 著者: Claude Code（Bolt 1 のスパイク）、承認: k2works
