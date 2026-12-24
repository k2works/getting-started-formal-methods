---
type: Plan
title: "Bolt S0 計画（Souther 比較編の実現性の確認）"
description: "Souther と JDK 25 がこの環境で動くか、花束問題の要求を書けるかを、使い捨てのスクラッチで確かめる計画。承認待ち"
tags: [article, bouquet-formal-methods, souther, plan]
status: approved
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T08:20:00Z }
sources:
  - resource: outline.md
---

# Bolt S0 計画

[Souther 比較編の計画](outline.md)は、k2works が 2026-12-24 に承認しました（範囲・置き場所・Souther と JDK 25 の導入・`souther fmt` に従う・S0 から着手）。S0 は、本編を書く前に「道具が実際に動くか、要求が書けるか」を確かめます。結果次第で章構成を直し、再度承認を求めます。

## 作るもの

使い捨てのスクラッチ（`/tmp/s0`。**リポジトリには、結果の記録だけを置きます**）。題材は Scala 版と同じ出荷日（INV-02）、数量（INV-03）、出荷の 1 回性（INV-09）、ロット在庫（INV-01・06・07・12 の一部）、購入単位（INV-04・05 の一部）です。

## ステップ

- [ ] **S0-1 入手**：JDK 25 と `souther` 0.5.1 以降をこのクラウドに入れる。順に、(a) GitHub Release の実行ファイル、(b) JDK は GitHub 上で配布される Temurin など許可ホストのもの、(c) だめなら `souther-lang/souther` のソースからのビルド（Maven が 429 のときは Scala・Kotlin 版と同じミラー）。どこまで入ったかを記録する
- [ ] **S0-2 出荷日（INV-02）**：`behavior` と `example` で書き、`souther examples` の報告を読む。`Date` の算術が端で止まる件（`stops`）が出るかを見る
- [ ] **S0-3 境界の取り違え**：`<=` を `<` に変えたモデルで、報告が「その境界の例がない」と言うか、`--strict` が落ちるかを見る（第 1 章の見せ場の成立確認）
- [ ] **S0-4 数量と不変条件（INV-03）**：`data Quantity = Int` と `invariant`。E2011 の警告が出る書き方と、ON 点の例を十分性が要求するかを見る
- [ ] **S0-5 状態と業務結果（INV-09）**：状態を和型で書き、出荷済みからの出荷が `match` の網羅で書けなくなるか。`>->` で合成できるか
- [ ] **S0-6 在庫・購入単位**：ロットの `List` と `fold`、`invariant` に `List.allDistinctBy` など。購入単位の剰余の境界が 4 点（ON・OFF・IN・OUT）で報告されるか。**書けなかったものは、書けなかったと記録する**
- [ ] **S0-7 機械可読な出力と接続**：`souther examples --format json` の中身と、既存の `ops/scripts/article/`（`--series` 方式）から件数を取れそうかを、読んで確かめる（リポジトリは触らない）
- [ ] **S0-8 結果表**：上の各点を「できた・できない・制約」で表にし、章構成の修正案と、次の Bolt S-A の計画を書く

## 完了条件

- 7 点（入手・出荷日・取り違え・数量・状態・在庫と購入単位・出力の接続）の結果表がある
- 各結果に、実行したコマンドと出力の抜粋がある（**実測のみ。見ていないことは書かない**）
- 第 1 章の見せ場（同じ誤りを Stainless は反例で、Souther は未踏の境界で見つける）が成り立つか決まっている

## 範囲に含めないこと

- 花束問題の本格的な移植（S-A 以降）、記事の執筆、検査ツールの `--series=souther` 対応、TLA+・SPIN
- 常駐する CI の変更、`souther-lang/souther` への書き込み

## 承認してほしいこと

1. 上の 8 ステップで始めてよいか（導入はスクラッチの上だけ。リポジトリは触らない）
2. 結果の記録の置き場所を `docs/development/bouquet-souther/s0_report.md`（新規ディレクトリ）にしてよいか。承認までは `/mnt/project-files/` に置く
