---
type: Plan
title: "Bolt S-A 計画（Souther 比較編・ウォーキングスケルトン：雛形・序・第 1 章）"
description: "apps/bouquet-souther の雛形、検査ツールの Souther 対応、CI、序と第 1 章（INV-02）を通しきる計画。承認待ち"
tags: [article, bouquet-formal-methods, souther, plan]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T09:30:00Z }
sources:
  - resource: outline.md
  - resource: bolt_s0_report.md
---

# Bolt S-A 計画

範囲・外部ツール・置き場所は 2026-12-24 に承認済みです。**実装は、この計画への k2works の承認を待ちます。** Scala 版の Bolt A、Kotlin 版の K-A と同じ目的です。連載の「仕組み」を第 1 章で通しきり、S-B 以降は章を足すだけにします。

## 完了条件

| 完了条件 | 確かめ方 |
| :-- | :-- |
| テンプレートから記事が生成され、モデルは実装の原文から差し込まれる | `gulp article:build --series=souther` で `chapter-01.md` ができ、手で編集した箇所がない |
| 記事の転記モデル・報告の抜粋・件数が実装と一致する | `gulp article:check --series=souther` が緑。転記を 1 文字壊すと赤になる（Red を確認） |
| **Scala・Kotlin・Rust 版の検査が壊れていない** | 各 `--series` の `article:check` と `node --test ops/scripts/article/*.test.js` が緑 |
| 第 1 章の「予想の答え合わせ」が実行できる | `souther examples` の出力（`stops` の指摘、境界の宣言後の報告）が、記事に貼った保存出力と一致する |
| `souther fmt --check` が緑 | 手書きのモデルは `souther fmt -w` を通す |
| サイトのビルドが警告なし | `gulp mkdocs:build` |
| CI で、例・十分性・書式・記事検査が回る | PR のチェックが緑。例を 1 つ壊すと赤になる |
| 第 1 章を写経できる | 承認ゲートで k2works が手順をたどる |

## 範囲（Unit）

| Unit | 成果物 | 置き場所 |
| :-- | :-- | :-- |
| モデルの雛形 | `src/main/souther/bouquet/` に `.sou`。ビルド記述は置かない（S0 で、`souther examples` と `souther fmt` は単一ファイルで動くと確認。Java・Maven の統合は S-D で確かめる）。`README.md`（導入手順と、Souther 0.5.1・JDK 25 の固定） | `apps/bouquet-souther/` |
| 出荷日のモデル（INV-02） | `shipDateOf`（`Date.addDays(-1, …)`）、届け日の型 `DeliveryDate`、例、境界の宣言 | `bouquet/ship.sou` |
| 検査ツールの Souther 対応 | `series.js` に `souther` の設定を 1 つ足す。記録は `souther examples --format json` の出力から作る（`adequacy`・behavior ごとの `rows`・`partition`・`branch` の件数）。ソース拡張子 `.sou`。Scala・Kotlin・Rust 版の動作は変えない | `ops/scripts/article/` |
| 序・第 1 章 | 保証の地図（証明 / 例の十分性 / モデル検査）、環境、最初のモデル。テンプレートと生成物 | `docs/article/bouquet-formal-methods-souther/` |
| つなぎ | `mkdocs.yml` のナビ、`docs/article/index.md` のリンク、CI（`bouquet-souther.yml`、記事検査の対象に追加） | 既存ファイルの編集、新規ワークフロー 1 件 |

## 設計の判断（承認してほしい）

1. **届け日の型 `DeliveryDate = Date` に、下限の `invariant` を置く。** S0 で `stops` が「`Date` の下端 3 日以内だと止まる」と指摘し、機械が出した最小の境界は `Date("-999999999-01-04")` でした。これは業務の値ではありません。**案 (a)**：業務の仮定として `invariant value >= Date("2000-01-01")` を置く（仮定 A-S1。花束の受注は 2000 年より前にない）。**案 (b)**：機械の提案値をそのまま使い、「業務の値を宣言する」と記事で述べる。**推奨は (a)**。第 1 章の予想は「下限を書かないとどうなる？」で、答え合わせに `stops` の指摘を見せ、宣言後に消えることを見せます。A-S1 は暫定仮定で、あなたの確認を取ります
2. **差し込みの単位は、Scala 版と同じ名前付きの範囲**（`// article:begin <名前>` / `// article:end`。Souther の行コメントは `//`）。差し込み処理は言語に依存しないので共有する
3. **記録ファイルは `results/bouquet-souther.json`**。項目は、`souther` と JDK の版、`examples`（behavior 数・行数・`adequacy`）、`gaps`（`!` の件数）。記事の数値は、ここからだけ差し込む
4. **CI は、`souther` と JDK を固定して取る。** `souther` は GitHub Release の v0.5.1（`SHA256SUMS` と照合）、JDK は Temurin 25+36（S0 で取れた URL。ハッシュを照合）。JDK は約 140 MB なので、Actions のキャッシュを使う
5. **答え合わせの出力は、保存した実行結果**（`results/ch1_*.txt`）。誤実装（当日出荷、`+1`）の例の失敗と、下限なしの `stops` を実行して保存する
6. **`souther examples --strict` を CI の品質ゲートにする。** 第 1 章のモデルは `!` がゼロで通す。`not resolved` や `undetermined` は、`--strict` が落とさない（README）ので、**記録に件数を残し、記事に書く**

## ステップ計画

| # | ステップ | 結果 | 承認ゲート |
| :-- | :-- | :-- | :-- |
| 0 | Scala 版 Bolt 1・第 1 章と、Kotlin 版の第 1 章を再読し、Souther 版で変える点を一覧にする | 差分の一覧 | |
| 1 | **Red**：`shipDateOf` の `example` を先に書き（`let` なし）、`souther examples` が「実装待ち（pending）」と報告するのを確認 | 出力を保存 | |
| 2 | **Green**：`Date.addDays(-1, …)` の最小実装。誤実装（当日、`+1`）で例が落ちることを確認 | 例が緑、失敗の出力を保存 | |
| 3 | `stops` の指摘を保存し、`DeliveryDate` の下限を宣言して指摘が消えることを確認。`--strict` が緑 | 前後の出力を保存 | |
| 4 | 暦の橋渡し：`souther run` で JSON の日付を入れて確かめる（範囲外は `ConstraintViolation`） | 出力を保存 | |
| 5 | 検査ツールの Souther 対応（`node --test` を先に書く。Red → Green。他の 3 連載が壊れていないことを確認） | `node --test` が緑 | |
| 6 | 記録ファイル、差し込みマーカー、テンプレート、`gulp article:build`/`check` の動作 | `check` が緑、転記を壊すと赤 | |
| 7 | 序・第 1 章の執筆（Scala 版の章の型：地図 → 準備 → 予想 → 考え方 → プログラミング → 答え合わせ → 規則で言うと → 練習問題 → まとめ。Scala 版の同じ章との差を最後に一覧） | `chapter-00.md`・`chapter-01.md` | |
| 8 | つなぎ（ナビ、目次、CI）。`mkdocs:build` と PR のチェック | 警告なし、CI 緑 | |
| 9 | 終了報告。第 1 章を写経する手順の確認 | `souther_bolt_sa_report.md` | **ここ** |

## 範囲に含めないこと

- 第 2 章以降のドメイン（数量、状態、在庫、発注）、Java・Maven との統合（S-D）
- TLA+・SPIN（Scala 版へ誘導するだけ）
- 付録（S-D）。ただし第 1 章の「準備」に、導入の最小手順（直接 URL と JDK）は書く

## リスク

- **Souther の版が動く。** 0.5.1 に固定し、CI と記録に版を書く。`--format json` の `schemaVersion`（現在 28）を記録し、変われば検査が赤になるようにする
- **JDK 25 の取得に失敗する CI**（GitHub の一時的な障害）。キャッシュと再試行。恒常的に失敗するなら、付録 A に手元の手順を書く
- **検査ツールの対応で、既存の 3 連載を壊す。** `node --test` の追加分と、各 `--series` の `article:check` を毎回通す
- 記事の分量：第 1 章は、Scala 版の同じ章の半分程度を想定する（類推で、実測ではない）

## 承認してほしいこと

1. 上の範囲・ステップで始めてよいか（新規ファイルは、上の表の置き場所のみ。既存ファイルの編集は、`ops/scripts/article/`・`mkdocs.yml`・`docs/article/index.md`・CI）
2. 判断 1：届け日の下限は (a) 業務の仮定 `2000-01-01`（推奨）か、(b) 機械の提案値か
