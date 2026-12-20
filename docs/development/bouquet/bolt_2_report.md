---
type: Report
title: "Bolt 2 終了報告 - 単品・商品構成の値オブジェクト"
description: "Bolt 2 の達成状況、仮説の答え、計画からの差分、ふりかえり、Bolt 3 以降への申し送り。承認ゲート承認済み。"
tags: [report, bolt-2, retrospective]
status: final
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T08:00:00Z }
sources:
  - resource: bolt_2_plan.md
  - resource: ../../adr/bouquet/0002-value-objects-and-either-in-stainless.md
  - resource: ../../review/bouquet/bolt_2_gate_review.md
---

# Bolt 2 終了報告 - 単品・商品構成の値オブジェクト

## 完了条件の達成状況

| 完了条件 | 結果 |
| :--- | :--- |
| 不正な入力が `Left` になる | 達成（数量・品質維持日数・購入単位・リードタイム・単品・商品構成。例示テストと性質テスト） |
| 必要数量の計算の事後条件が Stainless で Valid | 達成（行数・単品の並び・数量の総和。仮実装では INVALID と反例を確認） |
| CI が緑 | 達成（PR 4 の `bouquet-scala` が緑） |
| CI が検証失敗で赤になる | 達成（ステップ 0） |
| 承認ゲート（R-08） | 達成（2026-12-20、k2works が[レビュー記録](../review/bouquet/bolt_2_gate_review.md)の全項目を確認） |

## 仮説の答え

> 型で不正な状態を減らせる範囲がわかる

- **型**: 仕入先が 1 つだけ（BR-05）、単品と数量の取り違えを防ぐ。値の範囲は防げない
- **`from`（`Either`）**: 実行時の外部入力の範囲、空・重複の構成を防ぐ。`from` を通さない生成は防げない
- **`require`**: `from` を通さない生成を Stainless の検証エラーにする。実行時は例外なので、入口は必ず `from`
- **証明**: 計算の結果の性質（総和など）。型で守れる性質（各数量が正）は事後条件に書かなくてよかった
- Stainless の `Either`・`List` は規約の標準ライブラリと違う。`domain` の中だけ使い、境界で変換する（ADR 0002）

## 計画からの差分

| 計画 | 実際 | 理由 |
| :--- | :--- | :--- |
| 名前の扱いはスパイクで比べる | 名前を持たない（`bigLength()` なら扱えることは確認） | A-7 のとおり範囲外 |
| 値オブジェクトの共通化を検討 | 型ごとに分けたまま | 型の区別（取り違えの防止）を優先した |
| 補題に分ける可能性 | 補題なしで Valid | 再帰の帰納だけで通った |

## ふりかえり

- **よかった**: スパイクで先に ADR にしたので、実装で版や型の迷いが無かった。事後条件を先に書いて INVALID の反例を見る流れが定着した
- **困った**: この環境の準備（sbt、z3、取得先）に最初の時間を使った
- **次に変える**: 型が守る性質を事後条件に重ねて書かない

## Bolt 3 への申し送り

- `application` モジュールを作るときの Scala 版は ADR 0001・0002 を見直す
- Decider の `decide` は `Either[Error, List[Event]]`。`stainless.lang.Either` と `stainless.collection.List` のまま `domain` に置く
- 「1 受注 = 1 届け先 = 1 商品」は受注の型（`PlaceOrder`）で表す
- ゲートの密度（提案）: `from`・`require`・事後条件の意味と、仮定の確認はゲートで。整形や命名の揃えは CI に任せる
