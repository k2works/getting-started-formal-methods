---
type: Report
title: "Bolt S-D 終了報告（Souther 編・第 6〜7 章、付録 A・B）"
description: "外の世界は Java、比較報告書、付録を書いた結果、完了条件の照合、見つかったことと未了"
tags: [article, bouquet-formal-methods, souther, report]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T11:00:00Z }
sources:
  - resource: bolt_sd_plan.md
---

# Bolt S-D 終了報告

**状態**：PR 39 を、本人の「マージ」でマージ済み（2026-12-24）。

## 完了条件の照合

| 完了条件 | 結果 |
| :-- | :-- |
| 実装を書かない behavior（`depends on`）が書け、`fake` で例が通る | 達成。`port.sou`（`currentDay`・`storedVersion`・`wasProcessed`、`checkVersion`・`checkResend`・`checkChange`）。`--strict` は `satisfied` |
| 生成クラスを Java から呼べる | 達成。`souther compile` → `javac` → `java`。実行時ライブラリは `souther` の実行ファイルに含まれ、Maven は不要。CI が出力を保存結果と照合する |
| 比較報告書が、全要求 ID を並べる | 達成。第 7 章の表に 17 行。`article:check` が、行の漏れと、章に出る ID の漏れを検査する（Souther にも有効化） |
| 付録 A・B がそろう | 達成 |
| 他の連載が壊れない、CI が緑 | `article:check`（4 連載）、`node --test`、`souther fmt --check` で確認。CI は PR で確認する |

記録：behavior 27 件（実装 24、実装を書かない 3）、例 118 行、十分性 `satisfied`。

## 計画の判断の結果

| 判断 | 結果 |
| :-- | :-- |
| 1 Java 呼び出しをコミットして CI で動かす | そのとおり。CI は重くならない（`souther compile` と `javac` だけ） |
| 2 要求 ID の検査を足す | 足した（`requiredIds`、報告書の表の検査も有効化。`.java`・`.sh` も、記録のハッシュの対象に） |
| 3 全体レビューは別の Bolt | そのとおり。この PR には含めない |

## 見つかったこと

- **外から来た値との比較は、境界が測られない。** `checkVersion` の `actual == expected` を `<=` に変えても、`--strict` は通る（`borders 0`）。手で書いた「保存された版が古い」の行が、変異を見つける。第 6 章の中心
- 外の呼び出しは、`stop not resolved ... may stop at the call of storedVersion`。外の実装が、止まるかもしれない
- `expected + 1` が `Int` の上限であふれうることを、`stops` が言った（実際に来るかは、示されない）。`invariant` で上限を書けば消えるが、書かなかった
- `with` を書かない行は E1908、`fake` が尋ねられた入力に答えないと E1909
- Java 側：実装を書かない behavior は `$Behavior.<名前>` の抽象クラス、判定の behavior は `bind` で依存を渡す。`Changes.__construct` は `Result` を返し、`invariant` 違反は `Err`
- 並行・活性（INV-10・15、L-01・02）は、対象外と明記した。第 7 章に「保証されないこと」を書いた

## 未了と注意

- **全体レビュー（5 視点）と、公開**は別の Bolt（この PR の後）
- `souther backend`（Maven Central から別の実装先を取る）は試していない
- 章の練習問題の答えは、筆者が実行して確かめた。写経の確認は、承認ゲートで、あなたにお願いする
- 仮定 A-S1（届け日は 2000-01-01 以降）は、暫定のまま
- `mkdocs` のローカルビルドは未確認（CI の main で確認）

## 次

全体レビュー（5 視点）と対応、公開（サイトのビルド・目次リンク・CI）。
