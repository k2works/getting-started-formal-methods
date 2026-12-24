---
type: Report
title: "Bolt S-C 終了報告（Souther 編・第 4〜5 章）"
description: "在庫・ロットと発注を Souther で書いた結果、完了条件の照合、見つかったことと未了"
tags: [article, bouquet-formal-methods, souther, report]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T10:10:00Z }
sources:
  - resource: bolt_sc_plan.md
---

# Bolt S-C 終了報告

**状態**：承認ゲート待ち（PR のレビューと、「承認してマージ」）。

## 完了条件の照合

| 完了条件 | 結果 |
| :-- | :-- |
| ロットの `invariant`（INV-01）、使える日（INV-06）、予定在庫（INV-12）が書ける | 達成。`souther examples --strict` が `satisfied`。壊した版は、例または十分性が指摘する |
| 総量の保存（INV-07） | **型では書けなかった。例で支えるだけ**（第 4 章に明記）。`Allocation` の `invariant` に `fold` は書けるが、`fold` の途中の状態で破れる（E2011、例の実行中に abort） |
| FEFO が書ける | 達成。`byExpiry`（`List.sortBy`）。キーを入荷日に変えると例が落ちる |
| INV-04・05 と、`>=` → `>` の変異 | 達成。境界の行がないと変異は例を通り抜け、`--strict` が止める（終了コード 1）。`--generate` の行を足すと E1905 で落ちる |
| 他の連載が壊れない、CI が緑、写経できる | `article:check`（4 連載）OK、`node --test` 60 件、`souther fmt --check` OK。CI は PR で確認する |

記録：behavior 21 件（実装 21）、例 105 行（保留 0、不成立 0）、十分性 `satisfied`。

## 計画の判断の結果

| 判断 | 結果 |
| :-- | :-- |
| 1 範囲は `allocate` まで | そのとおり。解放・消費・入荷・複数単品は書かなかった |
| 2 FEFO は `byExpiry`、INV-12 は予定在庫 | そのとおり。INV-12 は 3 つの `fold`（`plannedIn`・`plannedOut`・`plannedExpiry`）に分けた |
| 3 INV-07 は例で支える。型で言える形があれば試す | 試した。`invariant` に `fold` は書けたが、途中の状態で破れた。`allocate` を `fold` 以外で書き直す案は、範囲外 |

## 見つかったこと

- **`adequacy: undetermined`**：2 つのフィールドと 3 つめの入力を結ぶ比較（`arrivedOn <= shipDate && shipDate <= expiresOn`）と、1 つの式に 3 つの `fold` を詰めた `projectedStock` は、報告が「読めない」と言った（`stopped at no figure 3`）。`guard` で 2 段にしても同じで、**比較を 1 つずつ別の behavior に分けると、読めた**
- ヘルパーの `let` は、behavior を呼べない（E1818）。`isUsable` を behavior にし、結果の `Bool` を `step` に渡した
- `Lot` の `invariant`（入荷日 ≤ 期限）の ON 点は、「入荷した日に期限が切れるロット」の行が埋める
- `fold` には、2 要素以上の行と、後ろの要素が効く行がいる
- 引き当てすぎると、例の実行中に `Count` の `invariant` が破られる（`aborted: invariant violated`）。E2010（コンパイル時）とは別の、実行時の検査
- 購入単位 1 の行（`floorMod` が常に 0 になる区間）と、「発注日の 1 日前に入荷」の行（置き換えの区別）が、`--strict` に求められた
- 全モデルの測定は、筆者の環境で 8 秒ほど

## 未了と注意

- INV-07 は例で支えるだけで、証明ではない（Scala 編との最大の差として第 4 章に書いた）
- 章の練習問題の答えは、筆者が実行して確かめた。**写経の確認は、承認ゲートで、あなたにお願いする**
- 仮定 A-S1（届け日は 2000-01-01 以降）は、暫定のまま
- 第 3 章の末尾の予告（「E2011 がもう一度現れる」）は、実際と違ったので直した
- `mkdocs` のローカルビルドは未確認（CI の main で確認）

## 次

Bolt S-D（第 6〜7 章、付録 A・B）：外の世界は Java（`depends on`・`fake`・生成クラスを Java から呼ぶ・Maven）、比較報告書。続いて全体レビュー（5 視点）と公開。
