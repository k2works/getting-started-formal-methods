---
type: Plan
title: "Kotlin 版連載の執筆計画（花束問題で学ぶ形式手法プログラミング・Kotlin 編）"
description: "Scala 版連載を Kotlin に移すときの範囲・検証手段の置き換え・Bolt 分割・リスク。承認待ちの計画"
tags: [article, bouquet-formal-methods, kotlin, plan]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T00:40:00Z }
---

# Kotlin 版連載の執筆計画

依頼（2026-12-24）：「Kotlin 版の執筆計画を立てて」。連載「花束問題で学ぶ形式手法プログラミング」（序・第 1〜10 章・付録 A・B、公開済み）の Kotlin 版と読みました。コードも記事も、ここでは作りません。承認待ちの計画です。

## 1. いちばん大きな事実：Stainless は Kotlin に使えない

Scala 版の第 1〜5 章は、Stainless（Scala 専用の証明器）で「常に成り立つ」ことを**証明**しています。Kotlin には同じ立場のツールがありません。したがって Kotlin 版は、Scala 版の翻訳ではなく、**保証の強さが下がる代わりに、何が下がったかを言えるようにする**連載になります。ここが Kotlin 版の価値です。

| 手段 | 保証の強さ | Kotlin での道具 | 状態（調べた範囲） |
| :-- | :-- | :-- | :-- |
| 型・不変条件 | 作れない値を作らせない | `value class` + `init { require }`、`sealed interface`、Arrow `Raise` | 安定 |
| 性質テスト | サンプルの範囲で成り立つ | Kotest Property（`Arb`、`checkAll`）。コマンド列を作る状態機械テスト | 安定（grokkingfp の Kotlin 編と同じ構成） |
| 有界モデル検査 | 範囲を区切れば、全入力で成り立つ | [bmc4j](https://github.com/bmc4j/bmc4j)（`@BmcProof`、JUnit として動く）。研究では ESBMC-Jimple も | **v0.6.0（1.0 前）**。第 1 章の前に実際に動かして確かめる（Bolt K0） |
| 並行の検査 | 実装の交錯を調べる | Lincheck（JetBrains）。SPIN と違い**実装そのもの**を調べる | 導入前に確認（Bolt K0） |
| 設計の検査 | モデルの全状態 | TLA+/TLC、SPIN（言語に依存しない） | **Scala 版のモデルをそのまま使える** |

> 「証明済み」「有界で検査」「サンプルで検査」の 3 段階を、要求 ID ごとに書き分けます。Scala 版の検証報告書の「保証されないこと」の節が、Kotlin 版では章ごとに厚くなります。

## 2. 要求 ID ごとの置き換え（暫定。Bolt K0 で確かめて直す）

| 要求 | Scala 版 | Kotlin 版の主な手段 | 強さ |
| :-- | :-- | :-- | :-- |
| INV-02 出荷日は届け日の前日 | Stainless 証明 | bmc4j（日数の範囲を区切る）+ Kotest | 有界 |
| INV-03 数量は正 | 型 + 証明 | `value class` の `require`、`Either`/`Raise` | 型（作れない） |
| INV-09 出荷は多くて 1 回 | Decider の証明 | `sealed interface` の `when` 網羅 + コマンド列の性質テスト | サンプル（+ 有界） |
| INV-01・06・07・12 在庫・ロット | 帰納の補題で証明 | 状態機械テスト（コマンド列の生成と縮小）、bmc4j で列の長さを区切る | サンプル / 有界 |
| INV-04・05 購入単位・リードタイム | 証明 + 変異確認 | 性質テスト + 境界の変異確認 | サンプル |
| INV-08・11 届け日変更 | TLA+ | **同じモデル**。実装との対応表を足す | モデル |
| L-01・L-02 活性 | TLA+（公平性） | **同じモデル** | モデル |
| INV-10・15 二重引当・デッドロック | SPIN | **同じモデル** + Lincheck で実装を調べる | モデル + 実装の探索 |
| INV-13・14 楽観的排他・再送 | 並行テスト | コルーチンの並行テスト + Lincheck | 探索 |

## 3. 章構成（案）

Scala 版と番号をそろえ、相互に行き来できるようにします。第 6〜8 章は、モデルが同じなので**短く**し、Kotlin 実装との接続（対応表、反例トレースの再生）に絞ります。

| 章 | 題材 | Kotlin 版で見せること |
| :-- | :-- | :-- |
| 序 | 保証の地図（3 段階） | 証明が使えないときに何が残るか |
| 1 | 環境と最初の性質 | Gradle、Kotest、bmc4j の導入。出荷日の性質を有界検査で。**わざと間違えた実装で反例が出る**ところまで |
| 2 | 値オブジェクトと Either | `value class`、Arrow `Raise`。「型で作れない」と「検査で見つける」の差 |
| 3 | Decider と状態遷移 | `sealed interface`、`when` の網羅。コマンド列の性質テスト |
| 4 | 在庫とロット | 状態機械テスト、縮小（反例が小さくなる）。Scala の「補題に分ける」との対比 |
| 5 | 発注と購入単位 | 境界の変異確認。サンプルが見逃すものを見せる |
| 6 | TLA+ と実装の対応（届け日変更・活性） | 既存モデルを使う。モデルの 1 状態遷移 ⇔ Kotlin の 1 コマンドの対応表 |
| 7 | 反例を実装で再生する | TLC の反例トレース（C-01〜C-05）を Kotest で再生し、実装が守ることを確かめる |
| 8 | SPIN と Lincheck | 二重引当（S-01〜S-03）を、Lincheck で実装に対して探す |
| 9 | Event Sourcing と楽観的排他 | コルーチン、`Mutex`、楽観的排他。`NaiveStore` の二重引当を Lincheck で再現 |
| 10 | 検証報告書を書く | 3 段階の凡例。Scala 版との**保証の差**の表 |
| 付録 A | 環境構築の落とし穴 | Gradle、Maven ミラー（このクラウドは 429）、bmc4j・Lincheck の入手 |
| 付録 B | AI-DLC の記録 | Bolt K の計画・承認ゲート・学び |

## 4. 置き場所と技術（確認必須の項目を含む）

| 項目 | 案 | 理由 |
| :-- | :-- | :-- |
| 実装 | `apps/bouquet-kotlin/`（Gradle Kotlin DSL、domain / application の 2 モジュール） | Scala 版の `apps/bouquet` と並べる |
| 記事 | `docs/article/bouquet-formal-methods-kotlin/` | 別連載として、サイトに目次を足す |
| 版 | Kotlin 2.4.20、Arrow 2.2.3、Kotest 6.2.5、JVM 21 | [grokkingfp の Kotlin 版](https://github.com/k2works/grokkingfp-excersice)（`app/kotlin`）にそろえる。実際の互換は Bolt K0 で確認 |
| 検査ツール | 既存の `ops/scripts/article/`（Node）を、**言語を引数にして**拡張 | いまは `.scala` を前提にしている。差し込み・件数・保存出力の検査は同じ仕組みを使う |
| 外部ライブラリ | bmc4j、Lincheck を新規導入 | CLAUDE.md の「確認必須（外部連携）」。K0 の結果を見て確定する |
| 共有物 | 要件定義、TLA+/SPIN モデル、ADR 0006〜0008 | 複製せず、参照する（片方だけ直って食い違うのを避ける） |

コードの規約は、grokkingfp-excersice の Kotlin 版（Arrow、Kotest の `checkAll`/`Arb`、`sealed interface` + `when`）に従います。

## 5. Bolt 分割（案）

Scala 版の記事づくり（Bolt A〜H）と同じ運用です。各 Bolt は計画を書いて承認 → 実装 → 承認ゲート。

| Bolt | 内容 | 完了条件 |
| :-- | :-- | :-- |
| K0（実現性の確認） | 小さな Gradle プロジェクトで、(1) bmc4j が `value class` と `Either` の性質を検査できるか、(2) Lincheck が簡単な二重引当を見つけるか、(3) このクラウドで依存が取れるか、(4) Scala 版と同じ出荷日の性質を書けるか | 4 点の結果表。**無理なら第 1 章の方針を直す** |
| K-A（ウォーキングスケルトン） | Gradle 雛形、検査ツールの言語対応、序・第 1 章 | 第 1 章を写経できる。検査が緑 |
| K-B | 第 2〜3 章（INV-03・09） | 同上 |
| K-C | 第 4〜5 章（INV-01・04・05・06・07・12） | 同上 |
| K-D | 第 6〜8 章（TLA+・SPIN との対応、Lincheck） | 反例の再生が答え合わせになる |
| K-E | 第 9〜10 章・付録 A・B | 報告書の要求 ID がそろう |
| 全体レビュー | 5 視点（Scala 版と同じ） | 高を対応済み |
| 公開 | サイトのビルド・CI | 警告なし・CI 緑 |

実装は、Scala 版の `domainTest` 97 件・`application` 39 件に相当するテストを Kotest で書き直すところから始めます（TDD。テストを先に、失敗を確認して最小実装）。

## 6. リスク

- **bmc4j が 1.0 前**。使えなければ、有界検査の節を Kotest の全数探索（小さな範囲を `Exhaustive` で列挙）に置き換える。それでも「範囲を区切った全数検査」は言える
- **Scala 版より保証が弱い**ことを、読者が「Kotlin は形式手法に向かない」と読み違える恐れ。第 10 章で、型・有界・モデルで**何が残るか**を肯定的に書く
- **TLA+/SPIN の共有**で、モデルを直したとき両連載がずれる。検査ツールで、記事の状態数・反例を記録と突き合わせる（Scala 版と同じ）
- **クラウドの依存取得**（Maven が 429）。付録 A に、ミラーの手順を Kotlin 版でも書く
- 記事の量：Scala 版は約 218 KB。第 6〜8 章を短くして、Kotlin 版は 150 KB 前後を想定する

## 7. 承認してほしいこと（1 は 2026-12-24 に全章版で承認済み。2・3 は未承認）

1. 範囲：上の章構成（全 10 章 + 付録、第 6〜8 章は短く）でよいか。代案は、第 1〜5 章と第 9 章だけの差分連載
2. 外部ライブラリ（bmc4j、Lincheck）の導入を、Bolt K0 の結果次第で進めてよいか
3. 置き場所：`apps/bouquet-kotlin/` と `docs/article/bouquet-formal-methods-kotlin/`、検査ツールの言語対応

承認後、最初に Bolt K0 の計画（実現性の確認）を書きます。
