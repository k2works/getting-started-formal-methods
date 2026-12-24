---
type: Report
title: "Bolt K-A 終了報告（Kotlin 版・雛形・序・第 1 章）"
description: "Gradle 雛形、検査ツールの言語対応、序と第 1 章の結果と、計画から変えた点。承認ゲート待ち"
tags: [article, bouquet-formal-methods-kotlin, report]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T02:00:00Z }
sources:
  - resource: bolt_ka_plan.md
---

# Bolt K-A 終了報告

計画（[bolt_ka_plan.md](bolt_ka_plan.md)）は、k2works が 2026-12-24 に「承認」しました。このあと承認ゲートが必要です。

## 結果

| ステップ | 結果 | 確かめたこと |
| :-- | :-- | :-- |
| 1 Gradle 雛形 | 完了 | `apps/bouquet-kotlin`（`domain`・`domain-test`・`domain-proofs`）。Gradle 8.14.4、Kotlin 2.4.20、Arrow 2.2.3、Kotest 6.2.5、bmc4j 0.7.0 |
| 2 Red | 完了 | `shipDate` を `TODO()` にして、Kotest 5 件が失敗（`NotImplementedError`）、証明が反駁されることを確認。出力を保存 |
| 3 Green | 完了 | `- 1` で Kotest 5 件・証明 3 件が通る。`+ 1`・`- 2` で証明が反駁、`+ 1` で Kotest 5 件が失敗することを確認し、出力を保存 |
| 4 暦との橋渡し | 完了 | `DaySupport`（`LocalDate` ⇔ `Day`）。Kotest の性質テストで 1900〜2200 年を確認。0001〜9999 年に広げても通る（練習問題の答え） |
| 5 検査ツールの言語対応 | 完了 | `--series=<名前>`（`series.js`）。`node --test` 44 件（追加 10 件）、Scala 版の `article:check` は緑のまま。Rust 版のスレッドに連絡済み |
| 6 記録・テンプレート | 完了 | `results/bouquet-kotlin.json`、`_templates/`。転記を壊すと `article:check` が赤、実装を変えると「記録が古い」で赤になることを確認 |
| 7 序・第 1 章 | 完了 | `chapter-00.md`・`chapter-01.md`。コード・出力・件数は機械で差し込み |
| 8 つなぎ | 一部 | `mkdocs.yml` のナビ、記事の目次、`bouquet-kotlin.yml`、記事検査に `--series=kotlin`。**`mkdocs build` はローカルで完走しなかった**（PlantUML のサーバに接続できない）。CI で確かめる |

## 計画から変えた点

1. **`Day` の設計を、証明の結果で変えた**。計画の判断 1（a）は `Day` に `require(value > Long.MIN_VALUE)` だけでした。実装すると、bmc4j が `delivery = Long.MIN_VALUE + 1`（出荷日が `Long.MIN_VALUE` になり `Day` を作れない）を反例として返しました。そこで、`Day.MIN = Long.MIN_VALUE + 1` を持たせ、`DeliveryDate` に `require(day.value > Day.MIN)` を足しました。第 1 章の「設計の穴」の節にしています（ほかの案として挙げた、`Either` で返す案は練習問題に回しました）
2. **ロケールの設定を、ビルドに入れた**。ロケールが `C` のままだと、日本語の証明の名前が壊れて `UNKNOWN: ENGINE_CRASH` になりました（Bolt K0 では見つからなかった）。`build.gradle.kts` が、テスト実行時に `LC_ALL=C.UTF-8` を設定します
3. **Gradle のテスト件数の行**：Gradle は件数の要約を出さないので、`build.gradle.kts` が `[モジュール名] Tests: succeeded N, failed M` を出します。検査ツールは、この行と bmc4j の要約を読みます
4. **bmc4j は、証明がビルドを止めない**。Scala 版の Stainless は `compile` の一部でしたが、bmc4j は `test` です。第 1 章に書き、CI で必ず実行します

## 確認の状況

- ローカル：`./gradlew :domain-test:test :domain-proofs:test`（5 件・3 件、すべて緑）、`gulp article:check`（Scala 版・Kotlin 版とも緑）、`node --test`（44 件）、`gulp article:verify-log --series=kotlin`
- **CI は、PR を作ってから初めて走る**。未確認：CI での依存の取得、証明の実行時間（ローカルは 7 秒程度。キャッシュがあると 1 秒未満）、`mkdocs build` の警告
- 検査していないもの：章に手で書いた壊した例のコード（最初の `Day`）、保存した出力が最新の実装と合っているか（Scala 版と同じ）

## 残したこと

- Kotlin のコード整形（ktlint など）は入れていません（導入は、外部ツールの追加になるため、承認を待ちます）
- 付録 A（ミラー設定の手順）は、K-E で書きます。第 1 章の「準備」から、先にリンクしています（リンク先は未作成のため、章の中では「付録 A」と名前だけで書いています）

## 承認してほしいこと

1. 第 1 章を、手順どおりにたどって写経できるか（`./gradlew :domain-test:test :domain-proofs:test`）
2. `Day`・`DeliveryDate` の設計（`Day.MIN` と、`DeliveryDate` の制約）でよいか
3. 次の Bolt K-B（第 2〜3 章）の計画を書いてよいか
