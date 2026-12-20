---
type: ADR
title: "ADR 0006 - TLA+（TLC）と SPIN の入手方法と配置"
description: "TLC は GitHub リリースの tla2tools.jar、SPIN は apt の spin 6.5.2 を使い、モデルは apps/bouquet/verification/ に置く。開発・CI のみの依存でアプリには入れない。"
tags: [adr, tla-plus, spin, bolt-6]
status: approved
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T13:30:00Z }
sources:
  - resource: ../../development/bouquet/bolt_6_plan.md
  - resource: https://github.com/tlaplus/tlaplus/releases
  - resource: https://spinroot.com/
---

# ADR 0006 - TLA+（TLC）と SPIN の入手方法と配置

日付: 2026-12-20

## ステータス

2026-12-20 提案、2026-12-21 承認（Bolt 6 ステップ 1 の承認ゲート）

## コンテキスト

Bolt 6 は TLA+ と SPIN でモデル検査をします。Bolt 1・5 で Stainless・sbt・z3 の準備に時間を取られたので、先に入手と動作を確かめました（クラウド環境、Java 21 あり）。

| 確かめたこと | 結果 |
| :--- | :--- |
| TLC | `https://github.com/tlaplus/tlaplus/releases/latest/download/tla2tools.jar`（約 4.5 MB）が取得でき、`java -cp tla2tools.jar tlc2.TLC` が動く。確認したバージョンは 2026.12.16.022133 |
| SPIN | `apt-get update` のあと `apt-get install spin` で 6.5.2 が入る（更新前は「パッケージが見つからない」）。`spin -run` は gcc で `pan` を作るので gcc も要る |
| 最小モデル（TLA+） | 受注 3 件の `受注済 → 出荷済` で `TypeOK`・INV-09 の `ShippedAtMostOnce`・原型の Liveness が 0.7 秒で通る。出荷済の条件を外した変異で `ShippedAtMostOnce` の反例が出る |
| 最小モデル（Promela） | 排他なしで 2 プロセスが同じ在庫を読んで書くと、`assert(reserved <= 1)` の違反（二重引当の形）が 14 ステップで出る |

## 決定

- TLC は GitHub リリースの `tla2tools.jar` を使う。リポジトリにはコミットせず、CI とローカルで取得する。**最新版は動くが、タグ固定の取得はステップ 2 で CI を作るときに決める**（今回は release の一覧を引けなかったため、動いたバージョンだけを記録した）
- SPIN は apt の `spin`（6.5.2）を使う
- モデルは `apps/bouquet/verification/tla/`（`.tla`・`.cfg`）と `.../spin/`（`.pml`）に置く。生成物は `.gitignore` で除く
- どちらも開発・CI でのみ使い、アプリケーションの依存には入れない

## 結果

- 良い点：Stainless のような専用 JVM 版・nightly の固定が要らず、入手が軽い
- 悪い点：最新版の取得は再現性が弱い。CI を作るときにタグかチェックサムで固定する。SPIN 6.5.2 は 2019 年版で、新しい機能（Spin 6.5.2 以降）は使えない
