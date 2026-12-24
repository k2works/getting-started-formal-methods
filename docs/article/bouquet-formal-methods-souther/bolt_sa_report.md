---
type: Report
title: "Bolt S-A 終了報告（Souther 編・ウォーキングスケルトン）"
description: "出荷日のモデル、検査ツールの Souther 対応、序・第 1 章、CI を通しきった結果と、見つかった注意点"
tags: [article, bouquet-formal-methods, souther, report]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T09:40:00Z }
sources:
  - resource: bolt_sa_plan.md
---

# Bolt S-A 終了報告

承認ゲートです。マージは k2works の「承認してマージ」を待ちます。

## 完了条件の確認

| 完了条件 | 結果 |
| :-- | :-- |
| テンプレートから記事を生成 | `gulp article:build --series=souther` で `chapter-00.md`・`chapter-01.md` を生成 |
| 転記・件数が実装と一致 | `gulp article:check --series=souther` 緑。モデルの転記を 1 文字壊すと赤になることを確認（Red） |
| 他の連載が壊れていない | Scala・Kotlin・Rust の `article:check` 緑。`node --test ops/scripts/article/*.test.js` 60 件緑（追加 7 件は Red → Green） |
| 答え合わせが実行できる | 第 1 章の出力は、`souther` 0.5.1 の実行結果を `results/` に保存して差し込み |
| `souther fmt --check` | 緑 |
| 例と十分性 | `souther examples --strict` が `adequacy: satisfied`（例 3 行） |
| サイトのビルド・CI | **未確認**（CI の初回の実行で確かめる） |
| 写経できる | **承認ゲートで確認してほしい** |

## 判断（A-S1）

届け日の下限は、案 (a) の業務の仮定 `2000-01-01`（A-S1）で実装しました。機械の提案値は `-999999999-01-02`（`stops` の出力どおり。計画の `-01-04` は S0 の別の式での値で、第 1 章は実測の値を載せている）です。

## 見つかった注意点

1. **Red が「失敗」にならない。** 実装のない behavior は `injected`・`pending N` と報告され、`--strict` も落ちない。TDD の Red は、この行を読んで確かめる
2. **起動スクリプトのクラス・データの保存**（`~/.cache/souther/<版>.jsa`）を、`souther --version`・`souther api` が先に作ると、後の `souther examples` が `IncompatibleLibraryError` で止まる環境があった（実行するディレクトリで起きたり起きなかったりした）。`~/.cache/souther` を消して `examples` からやり直すと直った。CI は、最初のコマンドを `examples` にしている
3. **誤った実装は、例の不成立（E1905）としてコンパイルの失敗になる。** Scala 編の反例とは形が違う
4. **`stops` が、書いていない境界（`Date` の端）を見つけ、`invariant` の宣言まで勧める。** 提案の値は機械の最小値で、業務の値は人が決める
5. **十分性は `invariant` の線の上の例も要求する**（下限の行がないと `!`）

## 次

Bolt S-B（第 2〜3 章：値オブジェクトと `invariant`、状態遷移と業務結果）の計画を書きます。S0 で動いた `Quantity`・`Order` の形が出発点です。
