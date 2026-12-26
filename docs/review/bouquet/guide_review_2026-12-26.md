---
type: Review
title: "導入ガイド全体レビュー（言語別 4 本・5 視点）"
description: "言語別の形式手法導入ガイド（入口・Scala・Kotlin・Rust・Souther）を 5 視点で確認した結果と、対応の状況"
tags: [review, article, bouquet-formal-methods, guide]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-26T09:00:00Z }
sources:
  - resource: ../../article/bouquet-formal-methods-guide/index.md
---

# 導入ガイド全体レビュー

Bolt G-C の計画（プロジェクトの共有フォルダ guide_bolt_gc_plan.md）の結果です。対象は、入口 index.md と、scala.md・kotlin.md・rust.md・souther.md です。

## 確認の範囲

**確認したこと（実行して確かめた）**

- Kotlin の最初の 1 時間（Gradle・bmc4j）を再実行：1 件が検証済み。保存した出力と同じ結果（秒数だけが変わる）
- Souther の最初の 1 時間（`souther examples --strict`）を再実行：通常の出力・`addDays(1, …)` の出力が、保存した出力と一致。終了コード 1 も再確認
- Rust の最初の 1 時間（`cargo test`）を再実行：3 件が通る。**テスト名の行の順序は、保存した出力と違った**（並列に走るため）。本文に書き足した
- `gulp article:check`（6 連載）、`node --test`（70 件）
- 4 本の本文の数値・版・保証の強さを、元の連載の章と比較編の表に照合（Scala・Kotlin・Rust の保証の強さは、`guarantees_table.md` の 17 行と照合）
- Scala の CI の別ジョブ（TLA+・SPIN）を、`.github/workflows/bouquet-verification.yml` で確認

**確認していないこと**

- Stainless・Verus・Kani・TLC・SPIN・Lincheck・Kotest の実行（この環境にない、または重い）。4 本に、連載の保存結果の引用と書いてある
- Rust は、連載の 1.97.0 ではなく 1.100.1 で確かめた（proptest の最小例のみ）
- 「向く場面」「落とし穴」などの要約の文章は、連載の本文との照合を目で読んで行った。機械検査ではない

## 視点別の結果

| 視点 | 結果 | 指摘 | 対応 |
| :-- | :-- | :-- | :-- |
| 技術の正確さ | 1 件 | scala.md の「大きな証明は補題に分ける」が、ADR 0004 を根拠にしていた。ADR 0004 が言うのは、期限の昇順（FEFO）の証明が終わらなかったこと。補題の話は、第 4 章（漸化式を 1 つの事後条件にすると 600 秒で打ち切り） | 根拠を第 4 章に直し、ADR 0004 は FEFO の話（順序は証明せず ScalaCheck）として別の項目にした |
| 比較の公平さ | 問題なし | 「最も低い」は、比較編の採点（成熟・導入、記述量で Rust が最も低い）に、根拠がある。「同じ強さではない」を入口の冒頭に書いてある | — |
| 読者の流れ | 1 件 | 4 連載の目次から、ガイドへ行けなかった | 4 連載の index.md に、ガイドへのリンクを 1 行ずつ足した（本人が計画の承認で了承） |
| 再現性 | 2 件 | (1) Rust のテスト出力の行の順序が、実行のたびに変わる。(2) Kotlin の証明の秒数が、初回と再実行で違う | (1)(2) とも、本文に書き足した。件数と結果の行を見るよう案内した |
| 文体・体裁 | 1 件 | 状態表記が「公開可」で、公開後に古くなる | 入口と表を「公開」にそろえ、レビュー記録へのリンクを入口に足した |

## 好みの範囲（直していません）

| 項目 | 内容 |
| :-- | :-- |
| 章の長さ | rust.md は 248 行で、ほかより長い。Verus・Kani の説明が増えるため。分けるか、このままかは好み |
| 4 本の型 | 10 節の共通の型にそろえた。言語によっては、節が薄い（Souther の CI など）。そのまま残した |

## 結論

事実の誤り 1 件（scala.md の根拠）と、再現性の注意 2 件、リンクと体裁 2 件を直しました。実行して確かめたのは、Kotlin・Souther・Rust（proptest）の最初の 1 時間だけです。それ以外は、連載の保存結果の引用です。
