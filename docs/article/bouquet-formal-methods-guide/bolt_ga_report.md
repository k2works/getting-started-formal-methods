# Bolt G-A 終了報告：Scala ガイドと Kotlin ガイド

計画：guide_bolt_ga_plan.md（プロジェクトの共有フォルダ bouquet-formal-methods/。2026-12-26 に本人が「ok」で承認）

## 実施したこと

- scala.md・kotlin.md を、テンプレートから生成した。コードは実装の `article:begin` 範囲から、件数は G0 の記録から、CI の時間と採点は比較編の保存結果から差し込んでいる（実装側の目印は足していない）
- index.md の「ガイドの構成」表に 2 本へのリンクを足した。mkdocs のナビに追加した
- Kotlin の「最初の 1 時間」を、新しいプロジェクト（`/tmp` のスクラッチ。リポジトリには入れていない）に写して実行した

## 実行して確かめたこと（Kotlin）

- 環境：JDK 21、Gradle 8.14.9（連載のラッパーは 8.14.4）、Kotlin 2.4.20、bmc4j 0.7.0
- Maven Central が 429 を返したので、付録 A のミラー設定（`~/.gradle/init.d`）を使って取得できた。つまり、**付録 A の落とし穴 1 は、この環境でも再現した**
- 証明は検証済み（1 件、約 6 秒）。`- 1` を `+ 1` に変えると反駁され、ビルドは赤になった。出力は `results/kotlin_first_hour_ok.txt`・`kotlin_first_hour_refuted.txt` に保存した
- 最初の実行は、依存の取得を含めて約 1 分

## 実行していないこと

- Scala（Stainless）の手順。scala.md の冒頭と第 4 節に、連載の保存結果の引用と書いた
- Kotlin の Kotest・Lincheck・TLA+・SPIN。連載の保存結果の引用

## 検査

- `gulp article:check`：6 連載（bouquet・kotlin・rust・souther・compare・guide）すべて OK
- node のテスト：70 件成功

## 保証されないこと・持ち越し

- 反例の値は、Kotlin の最初の 1 時間の出力に出なかった（連載の第 1 章への案内にとどめた）
- 「向く場面」「落とし穴」などの文章は、連載の本文から要約した定性的な記述で、機械検査の対象ではない（G-C の全体レビューで読み直す）
- Kotlin の最初の 1 時間のビルド設定（build.gradle.kts）は、実行したものを本文に手で写している（機械の差し込みではない）
