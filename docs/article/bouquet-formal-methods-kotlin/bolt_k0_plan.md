---
type: Plan
title: "Bolt K0 計画（Kotlin 版の実現性の確認）"
description: "bmc4j・Lincheck・Gradle がこの環境で使えるかを、小さな使い捨てプロジェクトで確かめる計画。承認待ち"
tags: [article, bouquet-formal-methods, kotlin, plan]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T00:35:00Z }
sources:
  - resource: outline.md
---

# Bolt K0 計画

[Kotlin 版の計画](outline.md)は、範囲（全章版）、外部ライブラリ（bmc4j・Lincheck）の導入、置き場所を k2works が 2026-12-24 に承認しました。K0 は、本編を書く前に「道具が実際に動くか」を確かめます。結果次第で第 1 章の方針を直します。

## 作るもの

使い捨ての Gradle プロジェクト（スクラッチの場所。**リポジトリには、結果の記録だけを置きます**）。Scala 版の出荷日の性質（出荷日 = 届け日の前日、日付は `Long` の日数）を題材にします。

## ステップ

- [ ] **K0-1 環境**：JVM 21、Gradle、Kotlin 2.4.20・Arrow 2.2.3・Kotest 6.2.5（grokkingfp の Kotlin 版と同じ）の依存が、このクラウドで取れるか。Maven が 429 のときは、Scala 版と同じミラー（`maven-central.storage-download.googleapis.com`）を試す
- [ ] **K0-2 bmc4j**：(a) `value class` + `require` の数量で反例が出るか、(b) 出荷日の性質を、日数の範囲を区切って検査できるか、(c) わざと間違えた実装（前日でなく当日）で反例が出るか、(d) `Either`・`sealed interface`・`List` を含む関数で動くか。動かないものは、そのまま記録する
- [ ] **K0-3 Lincheck**：「在庫を読んで、減らして書く」非原子な引当を作り、二重引当（Scala 版 `NaiveStore` と同じ筋書き）を見つけるか。排他（`Mutex`）や楽観的排他を入れると通るか
- [ ] **K0-4 代替**：bmc4j が使えない場合に備え、Kotest の `Exhaustive`（範囲を区切った全数検査）で同じ性質を書けるかを確かめる
- [ ] **K0-5 結果表**：上の各点を「できた・できない・制約」で表にし、第 1・8・9 章の方針（bmc4j を使う / 全数検査に置き換える）を決める。次の Bolt K-A の計画を書く

## 完了条件

- 4 点（環境・bmc4j・Lincheck・代替）の結果表がある
- 各結果に、実行したコマンドと出力の抜粋がある（実測のみ。見ていないことは書かない）
- 第 1 章で使う有界検査の道具が決まっている

## 範囲に含めないこと

- 花束問題のドメインの移植（K-A 以降）、記事の執筆、検査ツールの言語対応、TLA+・SPIN
- 常駐する CI の変更

## 承認してほしいこと

1. 上の 5 ステップで始めてよいか（外部ライブラリの導入は、スクラッチの上だけ。リポジトリは触らない）
2. 結果の記録の置き場所を `docs/development/bouquet-kotlin/k0_report.md`（新規ディレクトリ）にしてよいか。承認までは、`/mnt/project-files/` に置く
