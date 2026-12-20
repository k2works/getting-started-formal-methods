---
type: ADR
title: "ADR 0004 - ロットは available と reserved を持ち、順序を仮定せずに引き当てる"
description: "ロット在庫の引当を Stainless で証明するための形。引当済はロットの reserved に持ち、リストの順序（期限の昇順）は証明の前提にしない。"
tags: [adr, scala, stainless, inventory, bolt-4]
status: proposed
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T09:10:00Z }
sources:
  - resource: ../../development/bouquet/bolt_4_plan.md
  - resource: 0003-decider-shape-in-stainless.md
---

# ADR 0004 - ロットは available と reserved を持ち、順序を仮定せずに引き当てる

日付: 2026-12-20

## ステータス

2026-12-20 提案（Bolt 4 ステップ 1 のスパイク結果。承認待ち）

## コンテキスト

`unit-inventory` は、ロット（入荷日・品質維持期限・数量をもつ）の列から、出荷日に使えるものだけを引き当てます。INV-01・06・07 を Stainless で証明したいので、次の 2 つの選択を、最小の実装で試しました。

## 試したこと

| 試したこと | 結果 |
| :--- | :--- |
| ロットに `available` と `reserved` を持たせ（案 A）、`List[Lot]` を先頭から再帰で走査する `allocate`。事後条件：総量保存（INV-07）、件数の保存、引当数量の合計 = 要求、出荷日に使えるロットの利用可能数量の減少 = 要求、使えないロットの列が変わらない（INV-06） | 補題なしで **すべて Valid**（nativez3、全体 139 件、検証 25 秒前後） |
| `Lot` の `require`（`available >= 0 && reserved >= 0 && arrivedOn <= expiresOn`）と、`Quantity(take)` の生成 | クラス不変条件の検証条件も Valid。`take > 0` は分岐から自動で導かれた |
| 期限の昇順を前提にする案（a）：`sorted(lots)` を述語にして、`insertSorted` と「`allocate` が `sorted` を保つ」を証明 | **終わらなかった**（5 分以上応答せず打ち切り）。`insert` の件数の事後条件だけなら Valid。`insertSorted` の `sorted` の保存は、挿入結果の先頭要素についての補題が要ると見られるが、補題は書いていない |
| 引当済を別の引当イベントの集合として持つ案 B | 試していない。案 A が補題なしで通ったので比較を打ち切った |

## 決定（提案）

1. 引当済はロットの `reserved` に持つ（案 A）。引当は `available` から `reserved` への移動で、総量（`available + reserved`）が変わらないことを事後条件にする
2. `allocate` は、リストの順序を仮定せず、先頭から順に使えるロットを取る。INV-01・06・07 の証明は、順序に依存しない
3. 期限の近いロットから使う（FEFO、仮定 A-15）は、証明の前提にしない。`Stock` に入れるときに期限の昇順に並べる設計にして、順序は ScalaCheck の性質（`StockAllocated` の `picks` が期限の昇順）で確かめる。昇順の保存を証明するかは、時間があれば補題を書いて再挑戦する（未検証範囲として記録する）
4. Decider は ADR 0003 の形（具象の `object`、`canApply`、事後条件の `applicable`）を使う
5. `application` モジュールは Bolt 4 では作らない（境界変換はテストの `.toScala` で足りる見込み）

## 結果

- 良い点: 計画のステップ 3〜4 の事後条件が、補題なしで書ける見込み。型の不変条件（`Lot` の `require`）が非負を守るので、事後条件には非負を重ねて書かない
- 悪い点: FEFO は証明されず、テストで確かめる範囲になる。`unusable(res) == unusable(lots)` のような列の等しさは、ロットが増えると重くなる可能性がある（ステップ 6〜10 で再確認する）
- スパイクのコードは、そのまま `inventory/Lot.scala` として残し、ステップ 3 以降で Red の仮実装・事後条件に分け直す
