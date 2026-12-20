---
type: Report
title: "Bolt 1 終了報告 - 出荷日算出のウォーキングスケルトン"
description: "Bolt 1 の達成状況、仮説の答え、計画からの差分、ふりかえり、Bolt 2 以降への申し送り。"
tags: [report, bolt-1, retrospective]
status: final
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T07:25:00Z }
sources:
  - resource: bolt_1_plan.md
  - resource: ../../adr/bouquet/0001-scala-and-stainless-versions.md
  - resource: ../../review/bouquet/bolt_1_gate_review.md
---

# Bolt 1 終了報告 - 出荷日算出のウォーキングスケルトン

## 完了条件の達成状況

| 完了条件 | 結果 |
| :--- | :--- |
| `shipDate` が Stainless で証明される | 達成（INV-02、Valid、nativez3）。仮実装では INVALID と反例が出ることも確認 |
| ScalaTest・scalafmt と一緒に GitHub Actions で回る | 達成（`bouquet-scala.yml`、PR 2 のチェックが緑） |
| 検証を壊したときに CI が赤になる | 達成（2026-12-20、Bolt 2 ステップ 0 で確認。PR 4 で `shipDate` を壊すと `postcondition` が INVALID になり、反例 `DeliveryDate(Day(0))` が CI のログに出て赤になった） |
| 承認ゲート（R-08） | 達成（2026-12-20、k2works が[レビュー記録](../review/bouquet/bolt_1_gate_review.md)の全項目を確認） |

## 仮説の答え

> Scala 3 + Stainless + sbt + CI の組み合わせが動き、AI の出力品質でゲート密度を決められる

- **組み合わせは動く。ただし条件付き**。Stainless 0.11.5 は LARA 版 Scala nightly 専用で、規約の Scala 3.6.4・sbt 1.10.11 は使えない（ADR 0001）。R-09 は現実になったが、`domain` に限定できた
- **AI の出力品質**: 事後条件と実装は 1 回で通った。つまずいたのは証明ではなく環境（版の組み合わせ、プラグインがテストを抽出する問題、Maven Central の 429）だった。ゲートは「証明の中身」より「環境・版の判断」に厚く置くのがよさそう

## 計画からの差分

| 計画 | 実際 | 理由 |
| :--- | :--- | :--- |
| sbt 1.10.11 | sbt 1.13.2 | 1.10.11 ではコンパイラブリッジを取得できなかった |
| テストは `domain` の中 | `domain-test` モジュール | プラグインがテストのコードも抽出して失敗する |
| `flake.nix` に scala シェルを足す | 既存の `ops/nix/environments/scala/shell.nix` に JDK 21・z3・cvc5 を追加 | 既にシェルがあった |
| CI で検証を壊して赤を確認 | Bolt 2 のステップ 0 で実施（赤を確認） | 時間を優先して持ち越した |

## ふりかえり

- **よかった**: 事後条件を先に書いて INVALID を見る流れ（TDD の Red）が、証明でも成り立った。ステップ計画の承認が環境の想定外に対する足場になった
- **困った**: 環境構築に時間を取られた（R-06 に近い）。nightly 版の Scala に依存するので、Stainless を上げるたびに全体の版が動く
- **次に変える**: 版の組み合わせを変えるときは、まず `apps/bouquet` の小さなスパイクで確かめてから計画に書く

## Bolt 2 への申し送り

- `domain` に依存するモジュールは、LARA 版以上の Scala が必要になる可能性がある。Bolt 3 で `application` を作る前に ADR を見直す
- 値オブジェクトから `require` と `Either`（エラーの ADT）を入れる。Stainless で扱える型（`stainless.lang.Either`）と、規約の `scala.util.Either` の違いを最初に確かめる
- 出荷日の休業日の扱い（仮定 A-1：前倒しは無い）は 2026-12-20 に k2works が了承済み。変わったら Bolt 3 の機能設計で見直す
- ゲートの密度（提案）: 環境・版の判断と、`require`・`ensuring` の意味はゲートで確認する。機械的な整形やテスト名の揃えは CI に任せる
