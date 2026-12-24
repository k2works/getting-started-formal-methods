---
type: Report
title: "Bolt S-B 終了報告（Souther 編・第 2〜3 章）"
description: "値オブジェクトと状態遷移を Souther で書いた結果、完了条件の照合、見つかったことと未了"
tags: [article, bouquet-formal-methods, souther, report]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T09:40:00Z }
sources:
  - resource: bolt_sb_plan.md
---

# Bolt S-B 終了報告

**状態**：承認ゲート待ち（PR のレビューと、「承認してマージ」）。

## 完了条件の照合

| 完了条件 | 結果 |
| :-- | :-- |
| 値オブジェクトが `invariant` で書ける | 達成。`ItemId`・`Quantity`（INV-03）。`souther examples --strict` が `satisfied`。`invariant` を消すと、`guard` の下側に例の行を要求する `!` が出る（第 2 章に保存） |
| 受注の状態遷移が和型と `match` で書ける | 達成。`placeOrder`・`shipOrder`・`changeDeliveryDate`・`evolve`・`replay`。腕を消すと E1201、誤りの向きを取り違えると E1905（第 3 章に保存） |
| INV-03・INV-09 を、Scala 編との違いつきで書ける | 達成。各章の「規則で言うと」に、保証する・しないを両側に書いた |
| 他の連載が壊れない、CI が緑、写経できる | `article:check`（4 連載）OK、`node --test` 60 件、`souther fmt --check`・`examples --strict` OK。CI は PR で確認する |

記録：behavior 9 件（実装 9）、例 45 行（保留 0、不成立 0）、十分性 `satisfied`。

## 計画の判断の結果

| 判断 | 結果 |
| :-- | :-- |
| 1 `import` で複数ファイル | 動いた。`import bouquet.ship ( DeliveryDate, shipDateOf )` の形（`exposing` ではない）。CI の「全ファイルを渡す」のまま動く |
| 2 `decide` はコマンドごとの behavior | 案 (b) で書けた。`List<Event>` を返す必要はなかった |
| 3 数量の上限 | `stops` は、数量の掛け算を「決められない」と報告するだけで、上限（桁あふれ）は指摘しなかった。**仮定 A-S2 は不要**とした |
| 4 `from` に当たるもの | 書かない。復号が `invariant` で拒む（`/quantity: must be at least 1`） |

## 見つかったこと

- 型の `invariant` を破る構築が、**確実に破れる場合は E2010（エラー）、破れるかもしれない場合は E2011（警告）**。`shipDate = deliveryDate.value` は、例を実行する前に止まった
- `guard` の線にも ON の点の行が要る。`invariant` があると、その側（OUT）の行は要らなくなる。**型が例の義務を減らす**
- 同じ ID かどうかの比較にも、線の上・すぐ隣・遠くの行が要る。比較を `isOrder` に切り出すと、指摘は 1 か所分になる（ヘルパーの引数は、型を書く必要がある。E1811）
- 比較の置き換え分析が、ID が 1 以外で同じ行（`2` と `2`）まで要求した
- `replay`（`List.fold`）の `stops` は「決められない」。`Order` を作る行（E2010 でも E2011 でもない）も `not resolved` で、`evolve`・`replay` につながって報告される。**INV-02 の保証は、構築ごとの検査に頼る**
- `data Initial`（本体なし）が、本体のない状態の書き方。`data Initial = { }` は E1008

## 未了と注意

- INV-09「どんなコマンド列でも、2 回出荷されない」は、例と網羅で支えるだけで、証明はない（第 3 章に明記）
- Souther の `evolve` は、適用できないイベントでは状態をそのまま返す（Scala 編の `canApply` にあたる事前条件はない）
- 章の練習問題の答えは、筆者が実行して確かめた（第 2 章は予想と練習 3 件、第 3 章は練習 3 件）。**写経の確認は、承認ゲートで、あなたにお願いします**
- 仮定 A-S1（届け日は 2000-01-01 以降）は、暫定のまま
- `mkdocs` のローカルビルドは未確認（PlantUML が通信を要する。CI の main で確認）

## 次

Bolt S-C（第 4〜5 章：在庫・ロットと発注）。FEFO（INV-12）と複数ロットの引当、`Int.floorMod` による購入単位、`>=` → `>` の変異の話を扱う。計画は、マージ後に書く。
