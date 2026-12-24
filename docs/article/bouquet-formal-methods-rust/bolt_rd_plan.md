---
type: Plan
title: "Bolt R-D 計画（Rust 版・第 7〜8 章：時間と並行）"
description: "TLA+ の「いつかは」と、SPIN・loom による競合を Rust に結ぶ計画。承認待ち"
tags: [article, bouquet-formal-methods-rust, plan]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T03:40:00Z }
sources:
  - resource: bolt_rc_plan.md
  - resource: bolt_r0_report.md
---

# Bolt R-D 計画

状態: 承認済み（2026-12-24 13:35、k2works の「承認してマージ」を計画への承認と読んだ。違う意図ならスレッドで訂正される）。**ステップ 0 の結果で、リスクと設計の判断 3 を更新した**（下の「ステップ 0 の結果」）。実測していない見込みは「見込み」と書きます。

## 目的と完了条件

Scala 版の第 7 章（TLA+ で「いつかは起きる」）と第 8 章（SPIN で競合）を、Rust 版に移します。**TLA+ と SPIN のモデルは Scala 版と共有**します（言語が変わっても、モデルは同じ）。Rust 版で新しく書くのは、**モデルと実装をつなぐ部分**です。

| 完了条件 | 確かめ方 |
| :-- | :-- |
| 第 7 章：L-01・02 を、モデルでは TLC、実装では「動かしたら着く」テストで示し、Verus が言えないことを書く | テスト緑。章で「証明できないこと」を名指し |
| 第 8 章：二重引当（INV-10）を loom で再現し、`Mutex` で直し、ロックの順序で行き詰まる例を出す | loom のテスト緑（見つかる版は `should_panic`）。SPIN の保存出力と対応づける |
| 第 7〜8 章を写経できる | `article:check --series=rust` と CI が緑。承認ゲートで k2works が手順をたどる |

## 章の筋（案）

| 章 | 題材 | 要求 | Rust 版の見せ場 |
| :-- | :-- | :-- | :-- |
| 7 「いつかは起きる」を調べる | 受注済はいつか出荷済、発注済はいつか入荷済 | L-01・02 | Verus は「ある状態にならない」（安全性）は言えるが、「いつかは」（活性）は言えない。モデル（TLC）の前提（公平性・日の進み方・変更回数の上限）を、Rust の実装ではどこが担うか。**モデルが出した反例の列を、Rust の `decide`・`evolve` に流して、状態が一致するか確かめる**（トレース照合） |
| 8 SPIN と loom で同時に動く処理の競合を調べる | 二重に引き当てない、行き詰まらない | INV-08・10・15 | SPIN の反例（排他なし）を、loom が**同じインターリーブで再現**する。`Mutex`、ロック順序（逆順は行き詰まり）。Rust の型は、データ競合は防ぐが、**check-then-act の論理の競合は防がない**ことを実測 |

## 設計の判断（案）

1. 新しい domain のコードは**足さない**。在庫（`Stock`）は第 4 章のものを使う。並行の例は、`apps/bouquet-rust/concurrency/`（新しい crate。**構造変更なので承認ゲート**）に分け、loom は dev-dependency にする（外部ライブラリの追加。R-0 で動作確認済み、0.7.x）
2. 第 7 章のトレース照合は、**TLC の反例を手で書き写した列**を、`decide`・`evolve` のテストにする。TLC の出力を自動で読む仕組みは作らない（見込み。読みやすさを優先）
3. 公平性は Rust には書けない。`Tick` のガード（A-33）と変更回数の上限（A-35）が、実装のどこに対応するかを表にする（上限は Scala 版と同じく application 側。Rust 版には、まだ application がない。第 9 章の範囲か、第 7 章で最小限の `CommandHandler` を足すかを、ステップ 0 で決める）
4. SPIN と TLC は、Scala 版の `run-spin.sh`・`run-tla.sh` の保存結果を引用する。Rust 版 CI で再実行するかは、実行時間（TLC 約 17〜20 分）とのかね合いで決める

## ステップ

| # | 内容 | 保存するもの |
| :-- | :-- | :-- |
| 0 | スパイク：①`concurrency` crate で loom が `Stock` 相当の二重引当を再現し、`Mutex` で通り、逆順ロックを行き詰まりとして検出するか ②TLC・SPIN をこの環境で動かせるか（spin は未導入。`cargo` 経由か apt か） ③最小の `CommandHandler` が要るか | 実測。計画の更新 |
| 1 | `unit-concurrency`：loom のテスト 3 本（排他なし・`Mutex`・逆順ロック）（Red → Green） | テスト緑 |
| 2 | 第 8 章 | `article:check` |
| 3 | `unit-trace`：TLC の反例（`Bouquet_NoStateCheck` など）の列を `decide`・`evolve` に流すテスト | テスト緑 |
| 4 | 第 7 章 | `article:check` |
| 5 | 記録・目次・CI（loom のテストを追加）を更新。新しいクローンで写経確認 | 検査緑 |
| 6 | R-D 終了報告 | 報告書 |

## ステップ 0 の結果（実測 2026-12-24）

| 確かめたこと | 結果 |
| :-- | :-- |
| loom 0.7.3：排他なしの check-then-act | `double allocation` を検出（`should_panic` で通る） |
| loom：`Mutex` で囲む | 全インターリーブで通る |
| loom：ロックの逆順 | `deadlock; threads = [...]` を検出。**ただしプロセスが SIGABRT で終わる**（ガードを持ったまま panic すると、破棄時に panic が重なる）。`should_panic` では受けられない。`#[ignore]` にして別実行し、出力を保存する（見込み） |
| TLC | `tla2tools.jar` は GitHub Releases から取得できた。`Bouquet_NoStateCheck` は 1.2 秒で反例（PlaceOrder → Ship → ChangeDate の 3 手）。トレース照合に使える |
| SPIN | apt・pip には無い。**`codeload.github.com` のソース zip を `make` して 6.5.4 が動いた**。`run-spin.sh` の 8 構成がすべて期待どおり（約 6 秒） |
| 最小の `CommandHandler` | 要らない。受注の `decide` が `ChangeDeliveryDate` を持つ。変更回数の上限（A-35）は Scala 版でも application 側で、Rust 版には application がないので、第 7 章は「Rust 版では、ここは未実装」と書く |

- R-D1・R-D2 は、実測で小さくなった。R-D2 は「再現手順を書く」で足りる（SPIN の入手手順は付録の素材）
- 設計の判断 4：TLC・SPIN とも短い構成は Rust 版 CI でも動かせそう。実行時間の長い `Bouquet_L`（約 6 分）は引用のみにする

## リスク

| # | リスク | 対応 |
| :-- | :-- | :-- |
| R-D1 | loom の状態爆発（スレッド 3 本・ロット 2 個で数分以上） | スレッドとロットを最小にして実測。時間は章に書く |
| R-D2 | spin・TLC がこの環境で動かない | Scala 版の保存結果を引用し、再現手順だけ書く（章の約束は「保存した結果と照合」で守る） |
| R-D3 | トレース照合が、モデルの抽象度のせいで 1 対 1 にならない（モデルは日を 1 ずつ進め、実装は日付を直接持つ） | 対応表を章に書き、一致しない所は「一致しない」と書く |
| R-D4 | 活性（L-01）を Rust で何も示せず、章が薄くなる | 「示せないこと」を主題にし、実装の `replay` が着くことのテスト（終了すること）を示す |

## 承認してほしいこと

1. 章の筋（第 7 章は活性の限界とトレース照合、第 8 章は loom の再現）
2. 新しい crate `apps/bouquet-rust/concurrency/` と loom の追加（構造変更・外部ライブラリ。ステップ 0 の結果で確定）
3. TLA+・SPIN は Scala 版の結果を引用してよいか
