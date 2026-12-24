---
type: Plan
title: "Bolt S-D 計画（Souther 編・第 6〜7 章、付録 A・B）"
description: "外の世界は Java（depends on・fake・生成クラスを Java から呼ぶ）、比較報告書、付録を書く計画"
tags: [article, bouquet-formal-methods, souther, plan]
status: approved
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T10:30:00Z }
sources:
  - resource: souther_bolt_sc_plan.md
  - resource: souther_bolt_s0_report.md
---

# Bolt S-D 計画

Bolt S-C は PR 38 で 2026-12-24 にマージ済みです。この計画は、2026-12-24 に k2works が承認しました（判断 1〜3 は推奨案）。

## 目的と完了条件

連載の残りを書き、Souther 編を閉じます。第 6 章で「外の世界（保存・時刻）は Java に任せる」書き方と、生成クラスを Java から呼ぶところまでを実測し、第 7 章で Scala 編と並べた比較報告書を作ります。

| 完了条件 | 確かめ方 |
| :-- | :-- |
| 保存・時刻など、実装を持たない behavior（`depends on`）が書け、`fake` で例が通る | `souther examples --strict` が `satisfied` |
| 生成された Java クラスを、Java から呼べる | 小さな Java プログラムが動く（動かなければ、動かなかったことを章に書く） |
| 比較報告書が、全要求 ID（INV-01〜15・L-01/02）を、Stainless・Souther・TLA+/SPIN の 3 列で並べる | `article:check` が要求 ID の漏れを検査する（Kotlin 編と同じ方式を、Souther 用に足す） |
| 付録 A（環境構築の落とし穴）・付録 B（AI-DLC の記録）がそろう | 他の連載が壊れない、CI が緑 |

## 先に分かっていること（根拠）と、まだ分かっていないこと

| 事実 | 出どころ | 影響 |
| :-- | :-- | :-- |
| `let` を書かない behavior は「外から注入される」。呼ぶ側は `depends on` で名指しする。例では `fake` 表か行の `with` で代用する | 仕様書（injected-behavior、example-fakes） | INV-13・14（楽観的排他・再送）の「保存」「現在時刻」はこの形で書ける見込み |
| 注入される behavior は、**抽象基底クラス**として生成される | 仕様書（生成物の節） | Java 側は、これを継承して実装する。**書き方の細部は実測で確かめる** |
| 時刻は言語では得られない。実装のない behavior として宣言する | 仕様書（Date・DateTime の節） | 第 6 章の「現在日」の題材になる |
| **未確認**：`depends on` の構文の細部、`fake` 表の書き方、生成クラスのパッケージ名と呼び方、Maven での取得（このクラウドは Maven Central が 429） | S0 の報告 | 最初のステップで実測する。Maven が取れなければ、`souther` 実行ファイルのビルドと javac だけで Java 呼び出しを確かめる |

## 範囲（Unit）

| Unit | 成果物 | 置き場所 |
| :-- | :-- | :-- |
| 外の世界 | `port.sou`（保存・現在日・再送の `depends on`）と `fake`。変更回数の上限（A-35、3 回）の判定 behavior | `apps/bouquet-souther/src/main/souther/bouquet/` |
| Java 呼び出し | 生成クラスを呼ぶ最小の Java（`apps/bouquet-souther/` 配下。置き方は実測で決める） | 同上 |
| 第 6 章 | INV-13・14 と、並行は対象外とする理由（スレッドがない。TLA+/SPIN は Scala 編へ） | `docs/article/bouquet-formal-methods-souther/` |
| 第 7 章 | 比較報告書（要求 ID × 3 列）、**Souther 側の保証されないこと**、読者の選び方 | 同上 |
| 付録 A・B | 環境構築の落とし穴（JDK 25、`.jsa` の注意、429）、AI-DLC の記録（S0〜S-D の計画・ゲート・学び） | 同上 |
| 全体レビュー | 5 視点（Scala 版と同じ）。別 Bolt にしてもよい | `docs/review/` |

> 仮定 A-35（変更回数の上限は 3 回）は、Kotlin 編と同じく、Souther では**判定する behavior だけ**を書きます。時間・活性（L-01・02）は言いません。

## 設計の判断（承認してほしい）

| # | 判断 | 案 | 推奨 |
| :-- | :-- | :-- | :-- |
| 1 | Java 呼び出しを、リポジトリに置くか | (a) 最小の Java をコミットし CI で動かす、(b) 章にコード断片だけ書き、リポジトリには置かない | (a)。ただし JDK 25 と生成クラスの取り扱いで CI が重くなるなら (b) に下げる（その場合は報告する） |
| 2 | 第 7 章の要求 ID 検査を足すか | (a) 足す（`article:check` に Souther 用の検査）、(b) 足さない | (a)。比較表の漏れは、手では見つけにくい |
| 3 | 全体レビューを、この Bolt に含めるか | (a) 含める、(b) 別の Bolt にする | (b)。範囲が大きくなるので、S-D の PR と分ける |

## ステップ計画（承認ゲートは、各 PR）

| # | ステップ | 結果 |
| :-- | :-- | :-- |
| 0 | 仕様書の `depends on`・`fake`・生成物の節と、Scala 編の第 6〜9 章を読み直す | メモ |
| 1 | `port.sou` を書き、`souther examples --strict` を通す（Red：`fake` なしで落ちる、Green：`fake`） | モデルと出力の保存 |
| 2 | 生成クラスを Java から呼ぶ。Maven が取れなければ javac だけで | 動いた／動かなかったの記録 |
| 3 | 変更回数の上限の判定を書き、境界の行を `--strict` で埋める | 例 |
| 4 | 第 6 章のテンプレートと本文、保存した出力 | 章 |
| 5 | 第 7 章（比較報告書）と、要求 ID の検査 | 章・検査 |
| 6 | 付録 A・B、序・index・outline・mkdocs の更新、記録の更新 | 文書 |
| 7 | `article:check`（4 連載）、`node --test`、`souther fmt --check`、PR、CI | 緑 |
| 8 | 終了報告 `bolt_sd_report.md` | 承認ゲート |

## リスク

| リスク | 対応 |
| :-- | :-- |
| 生成クラスを Java から呼べない（Maven・版・JDK 25 の都合） | 動かなかったことを、そのまま第 6 章に書く。範囲を縮める場合は、あなたに相談する |
| `fake` で例が書けても、`depends on` の十分性の報告が `undetermined` になる | 第 4 章と同様、モデルを分けて試し、だめなら記録する |
| 比較報告書が、Souther に有利／不利に偏る | 「保証されないこと」を両側に書く。Scala 編の結果は、保存済みの記録から引用する |

## 承認してほしいこと

1. 上の範囲と、Bolt 分け（全体レビューは別 Bolt）
2. 判断 1〜3 の推奨案
3. この計画のまま S-D に着手してよいか
