---
type: Plan
title: "Bolt K-A 計画（Kotlin 版・ウォーキングスケルトン：雛形・序・第 1 章）"
description: "Gradle 雛形、検査ツールの言語対応、CI、序と第 1 章（INV-02）を通しきる計画。承認待ち"
tags: [article, bouquet-formal-methods, kotlin, plan]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T00:55:00Z }
sources:
  - resource: outline.md
  - resource: bolt_k0_report.md
---

# Bolt K-A 計画

コーディネーターの判断で、返信を待たずに書いた計画です（k2works の承認ではありません）。**実装は、この計画への k2works の承認を待ちます。** 範囲・導入ライブラリ・置き場所は、2026-12-24 に承認済みです。

Scala 版の Bolt A と同じ目的です。連載の「仕組み」を第 1 章で通しきり、Bolt K-B 以降は章を足すだけにします。

## 完了条件

| 完了条件 | 確かめ方 |
| :-- | :-- |
| テンプレートから記事が生成され、コードは実装の原文から差し込まれる | `gulp article:build --series=kotlin` で `chapter-01.md` ができ、手で編集した箇所がない |
| 記事の転記コード・出力・件数が実装と一致する | `gulp article:check --series=kotlin` が緑。転記を 1 文字壊すと赤になる（Red を確認） |
| **Scala 版の検査が壊れていない** | `gulp article:check`（Scala 版）と `node --test ops/scripts/article/*.test.js`（34 件＋追加分）が緑 |
| 第 1 章の「予想の答え合わせ」が実行できる | bmc4j の出力（検証・反例）が、記事に貼った保存出力と一致する |
| サイトのビルドが警告なし | `gulp mkdocs:build` |
| CI で、証明とテストと記事検査が回る | PR のチェックが緑。誤実装を入れると赤になる |
| 第 1 章を写経できる | 承認ゲートで k2works が手順をたどる |

## 範囲（Unit）

| Unit | 成果物 | 置き場所 |
| :-- | :-- | :-- |
| Gradle 雛形 | `apps/bouquet-kotlin/`：`domain`（本体）、`domain-test`（Kotest）、`domain-proofs`（bmc4j）。**証明は別モジュール**（K0 の発見：bmc4j はテストソース全体を走査するため）。Gradle ラッパー、依存のバージョン固定（Kotlin 2.4.20、Arrow 2.2.3、Kotest 6.2.5、bmc4j 0.7.0） | `apps/bouquet-kotlin/` |
| 日付のモデル（INV-02） | `Day`（日数）と `shipDate`。Scala 版 Bolt 1 と同じ題材。暦（`LocalDate`）との変換は証明の外 | `domain/` |
| 検査ツールの言語対応 | 記録ファイルと設定を言語ごとに持つ。ソース拡張子（`.kt`）、`parseGradleLog`（テスト件数と `bmc4j: N proofs -> …` の行）、`--series=kotlin`。既存の Scala 版の動作は変えない | `ops/scripts/article/` |
| 序・第 1 章 | 保証の地図（3 段階）、環境、最初の性質。テンプレートと生成物 | `docs/article/bouquet-formal-methods-kotlin/` |
| つなぎ | `mkdocs.yml` のナビ、`docs/article/index.md` のリンク、CI（`bouquet-kotlin.yml`、記事検査の対象に追加） | 既存ファイルの編集、新規ワークフロー 1 件 |

## 設計の判断（承認してほしい）

1. **`Day` は `value class Day(val value: Long)` にし、`shipDate` の前提を型に持たせる。** K0 で、`Long.MIN_VALUE` の `d - 1` が桁あふれすることを bmc4j が見つけました。選択肢は (a) `Day` に `require(value > Long.MIN_VALUE)`（型で作れない）、(b) `Math.subtractExact` で例外、(c) `BigInteger`（Scala 版の `BigInt` と同じ。ただし bmc4j の代替モデルの範囲に依存）。**推奨は (a)**。第 1 章の「予想」に、「`Long.MIN_VALUE` の出荷日は？」を入れ、`assume` を外すと反例が出ることを見せます。(c) は、Scala 版との差を小さくできますが、bmc4j で検査できるかを確かめていません
2. **差し込みの単位は、Scala 版と同じ名前付きの範囲**（`// article:begin <名前>` / `// article:end`。Kotlin でも同じコメント）。検査ツールの差し込み処理は、言語に依存しないので共有します
3. **記録ファイルは `results/bouquet-kotlin.json`**（別ファイル）。項目は、`tests`（Kotest の件数）、`proofs`（verified・refuted・unknown）。Scala 版の `stainless` の項目は持ちません。記事の数値は、ここからだけ差し込みます
4. **bmc4j の結果はキャッシュされる**（K0 で確認）。CI では、キャッシュを使わず毎回実行します（`--rerun-tasks`）。K0 の実測で、1 件 2〜43 秒です
5. **答え合わせの出力は、保存した実行結果**（`results/ch1_*.txt`）。誤実装（当日出荷、`+ 1`）の反例は、実行して保存します
6. **CI**：`bouquet-kotlin.yml`（Gradle のテスト・証明・記事検査）。Maven Central が 429 のとき、`~/.gradle/init.d` のミラー設定を CI のステップで置く（付録 A に書く手順と同じもの）

## ステップ計画

| # | ステップ | 結果 | 承認ゲート |
| :-- | :-- | :-- | :-- |
| 0 | Scala 版 Bolt 1・第 1 章を再読し、Kotlin 版の第 1 章で変える点を一覧にする | 差分の一覧 | |
| 1 | Gradle 雛形（3 モジュール、ラッパー、バージョン固定）。空のテストと空の証明が通る | `gradle build` が緑 | |
| 2 | **Red**：`shipDate` の性質テスト（Kotest）と証明（bmc4j）を先に書き、未実装で失敗するのを確認 | 失敗の出力を保存 | |
| 3 | **Green**：`Day` と `shipDate` の最小実装。誤実装（当日・`+ 1`）で反例が出ることを確認。`assume` を外した反例も保存 | テスト・証明が緑、反例の出力を保存 | |
| 4 | 暦との橋渡し（`LocalDate` ⇔ `Day`）は証明の外で、テストで確かめる | テストが緑 | |
| 5 | 検査ツールの言語対応（`node --test` を先に書く。Red → Green。Scala 版が壊れていないことを確認） | `node --test` が緑 | |
| 6 | 記録ファイル、差し込みマーカー、テンプレート、`gulp article:build`/`check` の動作 | `check` が緑、転記を壊すと赤 | |
| 7 | 序・第 1 章の執筆（Scala 版の章の型：地図 → 準備 → 予想 → 考え方 → プログラミング → 答え合わせ → 規則で言うと → 練習問題 → まとめ） | `chapter-00.md`・`chapter-01.md` | |
| 8 | つなぎ（ナビ、目次、CI）。`mkdocs:build` と PR のチェック | 警告なし、CI 緑 | |
| 9 | 終了報告。第 1 章を写経する手順の確認 | `bolt_ka_report.md` | **ここ** |

## 範囲に含めないこと

- 第 2 章以降のドメイン（値オブジェクト、Decider、在庫、発注）
- TLA+・SPIN・Lincheck（K-D 以降）
- 付録（K-E）。ただし、第 1 章の「準備」に、ミラー設定の最小の手順は書く

## リスク

- bmc4j が `java.time` を扱えない可能性。扱えなくても、変換は証明の外にあるので影響しない（確かめる）
- 検査ツールの言語対応で、Scala 版の検査を壊す。`node --test` の追加分と、Scala 版の `article:check` を毎回通す
- CI の時間：証明は約 50〜100 秒の見込み（K0 の実測から）。長ければキャッシュを使う

## 承認してほしいこと

1. 上の範囲・ステップで始めてよいか（新規ファイルは、上の表の置き場所のみ。既存ファイルの編集は、`ops/scripts/article/`・`mkdocs.yml`・`docs/article/index.md`・CI）
2. 判断 1：`Day` は (a) `require(value > Long.MIN_VALUE)` の `value class`（推奨）か、(c) `BigInteger` か
3. 判断 3：記録ファイルを Kotlin 版だけ別にしてよいか
