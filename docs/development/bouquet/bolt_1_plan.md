---
type: Plan
title: "Bolt 1 計画 - 出荷日算出のウォーキングスケルトン"
description: "unit-order の出荷日算出（INV-02：出荷日は届け日の前日）を Stainless で証明し、ScalaTest・ScalaCheck・scalafmt と一緒に GitHub Actions で回すまでのステップ計画。2026-12-20 に Plan Approval 済み。"
tags: [plan, bolt, formal-methods, ai-dlc, walking-skeleton]
status: done
generated: { by: claude-code/claude-opus-5-5, at: 2026-12-20T07:00:00Z }
sources:
  - resource: learning_development_plan.md
  - resource: https://github.com/k2works/case-study-bouquet-ai-dlc/blob/main/docs/requirements/bouquet/requirements_definition.md
  - resource: https://epfl-lara.github.io/stainless/installation.html
  - resource: https://github.com/k2works/grokkingfp-excersice/tree/main/app/scala
---

# Bolt 1 計画 - 出荷日算出のウォーキングスケルトン

## 1. Bolt ゴール

`unit-order` のうち「出荷日（届け日の前日）を求める」だけを、sbt プロジェクトの作成から Stainless の証明、ScalaTest・ScalaCheck・scalafmt、GitHub Actions まで一本通します。

**確かめたい仮説**: この Bolt が終われば、Scala 3 + Stainless + sbt + GitHub Actions の組み合わせが動くか（R-02・R-09）と、AI が書く `require`・`ensuring` とテストの品質がどの程度かが分かり、Bolt 2 以降の承認ゲートの密度を決められる。

| 項目 | 内容 |
| :--- | :--- |
| 含める Unit | `unit-order`（出荷日算出だけ） |
| 要求 ID | INV-02（出荷日は届け日の前日である、出典 BR-02・BUC-03 の業務フロー「出荷日（届け日の前日）を求める」） |
| 週 | 第 1 週（7h） |
| テスト戦略の水準 | Standard（例示テスト + 性質ベーステスト + 証明） |
| 完了条件 | `shipDate` の事後条件が Stainless で Valid になり、`sbt scalafmtCheckAll test` と Stainless の検証が GitHub Actions で緑になる |

### スコープ外

- 受注の集約・Decider・状態遷移（Bolt 3）
- 届け日の妥当性（受付日から何日先まで指定できるか、休業日など）。業務ルールに根拠が無いので Bolt 1 では入れず、Bolt 3 の機能設計で要件を確かめる
- 失敗を返す処理。Bolt 1 の `shipDate` は全域関数なので `Either` は使わない。エラーの ADT は失敗がある最初の Bolt（Bolt 2 の値オブジェクト）から入れる
- TLA+・SPIN のジョブ（Bolt 6）

## 2. 設計の要点（3.1〜3.4 の簡略版）

ウォーキングスケルトンなので、機能設計・NFR・インフラ設計は次の表にまとめ、この計画の承認で兼ねます。

| 段階 | 決めること | 案 |
| :--- | :--- | :--- |
| 機能設計 | 日付の表し方 | ドメイン層では日付を「1970-01-01 からの日数」の `BigInt` で持つ値（`case class Day(value: BigInt)`）にする。Stainless は `java.time` を扱えないため。`java.time.LocalDate` との変換は Stainless を有効にしない場所に置く（Bolt 1 ではテスト側のヘルパー、`application` モジュールを作ったらそちらへ移す） |
| 機能設計 | 関数 | `def shipDate(delivery: DeliveryDate): ShipDate`、事後条件は `ensuring(res => res.day.value + 1 == delivery.day.value)` |
| NFR | 検証の時間 | Stainless の検証は CI で 5 分以内。タイムアウトは `--timeout=30` を初期値にする |
| インフラ設計 | CI | 既存の `mkdocs.yml`・`docker-publish.yml` とは別の `bouquet-scala.yml` を足す。`apps/bouquet/**` の変更時だけ動かす |

モデル（日数）と実装（`LocalDate.minusDays(1)`）のずれは、ScalaCheck で「変換してから引く」と「引いてから変換する」が一致する性質を確かめて埋めます（R-05）。証明が保証するのは日数モデルの上での INV-02 で、`LocalDate` との変換は性質ベーステストの保証になります。この範囲の違いは Bolt 1 の終了報告に書きます。

## 3. ステップ計画（`unit-order`：出荷日算出）

人の確認が要るステップには **[確認]** を付けています。各ステップの完了時にチェックを付け、計画を変えるときは続ける前にもう一度承認を求めます。

### ステップ 1：スパイク — Stainless と Scala 3 の版を決める

- [x] Stainless の最新版（調査時点の公式ドキュメントでは 0.11.5、Java 21 以上、sbt 1.7.0 以上）が同梱する Scala 3 のバージョンを、リリースノートと stainless の examples リポジトリで確かめる
- [x] Scala 3.6.4 で `sbt-stainless` が動くか、小さな `ensuring` 1 つで試す。動かなければ `domain` モジュールだけ Stainless の版に合わせる（R-09）
- [x] z3 と cvc5 の版を決める（入手できなければ同梱の Princess で動くかを確かめる）
- [x] **[確認]** 結果を ADR `docs/adr/bouquet/0001-scala-and-stainless-versions.md` に書き、承認を受ける

### ステップ 2：構造 — sbt プロジェクトの骨組み（構造変更のコミット）

- [x] `apps/bouquet/` に `build.sbt`・`project/build.properties`（sbt 1.10.11）。→ 実際は sbt 1.13.2（ADR 0001）。テストは `domain-test` モジュールに分けた・`project/plugins.sbt`（sbt-scalafmt）を作る。最初のモジュールは `domain` だけにする
- [x] `.scalafmt.conf` を grokkingfp-excersice の `app/scala/.scalafmt.conf` から写す
- [x] `scalacOptions ++= List("-unchecked", "-deprecation", "-explain")`、ScalaTest 3.2.19 と scalatestplus の ScalaCheck を入れる
- [x] `sbt-stainless` の jar（`project/lib/sbt-stainless.jar`）はコミットせず、取得スクリプト（`ops/scripts/` の Gulp タスク）で取ってくる。`.gitignore` に足す
- [x] `flake.nix` に `scala` シェル（JDK 21、sbt、z3、cvc5、Metals）を足す。→ 既存の `ops/nix/environments/scala/shell.nix` に JDK 21・z3・cvc5 を足した
- [x] 空のテストで `sbt test` が通ることを確かめてコミットする
- [x] **[確認]** ディレクトリ構成（計画 8 章の `apps/bouquet/domain/order/` を sbt の `domain/src/main/scala/bouquet/order/` に読み替える）を確認する

### ステップ 3：Red — 例示テスト

- [x] `ShipDateSpec`（ScalaTest の `AnyFunSuite`）に次を書き、コンパイルが通らない・失敗することを確かめる
  - INV-02：届け日 2026-12-25 の出荷日は 2026-12-24
  - INV-02：月をまたぐ（2027-01-01 → 2026-12-31）
  - INV-02：うるう年（2028-03-01 → 2028-02-29）
- [x] テスト名に要求 ID（INV-02）を入れる

### ステップ 4：Red — 証明の事後条件を先に書く

- [x] `shipDate` の `ensuring` を先に書き、本体を仮の値（`ShipDate(delivery.day)`）にして、Stainless が Invalid（反例あり）を返すことを確かめる
- [x] 反例の出力を学習記録に残す

### ステップ 5：Green — 最小の実装

- [x] 本体を `ShipDate(Day(delivery.day.value - 1))` にし、Stainless が Valid、ステップ 3 のテストが緑になることを確かめる
- [x] `LocalDate` との変換（`fromLocalDate`・`toLocalDate`）をテスト側のヘルパーに置く（`domain` に置くと Stainless の抽出で失敗するため）

### ステップ 6：性質ベーステスト

- [x] `ScalaCheckPropertyChecks` で次を書く
  - INV-02：任意の届け日で `shipDate(d).day.value == d.day.value - 1`
  - INV-02（モデルと実装の一致）：任意の `LocalDate` について、日数に変換して出荷日を求めた結果が `minusDays(1)` と一致する
- [x] 生成する日付の範囲（例：1900〜2200 年）をテストに書き、未検証範囲として記録する

### ステップ 7：Refactor とフォーマット

- [x] 名前（`DeliveryDate`・`ShipDate`・`Day`）をユビキタス言語と照らし、必要なら直す
- [x] `sbt scalafmtAll` を当て、`scalafmtCheckAll` が通ることを確かめる（構造変更として別コミット）

### ステップ 8：CI

- [x] `.github/workflows/bouquet-scala.yml` を足す：JDK 21、sbt、z3 の用意、`sbt-stainless` の取得、`sbt scalafmtCheckAll test`、Stainless の検証
- [ ] 検証を壊したブランチで CI が赤になることを 1 回確かめる（反例が CI で見える）。→ ローカルでは `sbt compile` が INVALID で失敗することを確かめた。CI 上での確認は未実施（Bolt 2 の最初に持ち越し）
- [x] **[確認]** 新しいワークフローの追加と、外部からの jar・ソルバーの取得先を確認する

### ステップ 9：ドキュメントの同期

- [x] `.claude/skills/developing-backend/PROJECT.md` のコマンド表（開発環境・テスト・フォーマット確認・Stainless 検証）を確定した値で埋める
- [x] `docs/design/bouquet/` に要求 ID 一覧の INV-02 の行（検証対象・前提・結果・未検証範囲）を書く
- [x] 学習記録 `docs/journal/bouquet/` に第 1 週分を書く
- [x] `docs/development/bouquet/index.md` の Bolt 1 の状態を更新する

### ステップ 10：承認ゲートと終了報告

- [x] **[確認]** レビュー：`require`・`ensuring` と日数モデルの前提を、自分の言葉で説明できるか（R-08）。記録は `docs/review/bouquet/`
- [x] Bolt 1 の終了報告（ふりかえりを含む）を書き、仮説の答えと Bolt 2 以降の承認ゲートの密度を決める
- [x] 学習・開発計画の進捗チェックリスト「第 1 週の成果物・学習記録をレビュー」にチェックを付ける

## 4. 新しく作るもの（Plan Approval の対象）

CLAUDE.md の「確認必須」に当たるものを、この計画の承認でまとめて確認します。

| 種類 | 対象 |
| :--- | :--- |
| 新規ファイル・ディレクトリ | `apps/bouquet/` の sbt プロジェクト、ADR 0001、`bouquet-scala.yml`、要求 ID 一覧、学習記録、レビュー記録、終了報告 |
| 外部ライブラリ・ツール | Stainless（sbt-stainless）、z3・cvc5、ScalaTest、scalatestplus-scalacheck、sbt-scalafmt |
| 既存ファイルの変更 | `flake.nix`、`.gitignore`、`gulpfile.js`（jar 取得タスク）、`PROJECT.md`、`index.md` |

## 5. 仮定と未確定事項

| # | 仮定 | 確かめるステップ |
| :--- | :--- | :--- |
| A-1 | 出荷日は届け日の暦日の前日で、休業日による前倒しは無い（BR-02 をそのまま読む） | ステップ 3 の前に要件定義で確かめる。休業日があれば Bolt 3 に回す → 2026-12-20 に k2works が了承 |
| A-2 | Stainless の sbt プラグインは Maven から取れず、GitHub のリリースから jar を取る | ステップ 1 |
| A-3 | GitHub Actions の Ubuntu ランナーで z3 を apt で入れられる | ステップ 8 |

## 6. リスク

| リスク | 対応 |
| :--- | :--- |
| R-02・R-09：Scala 3.6.4 と Stainless の版が合わない | ステップ 1 で決め、`domain` だけ版を変える |
| CI の時間が長い（ソルバーの取得と検証） | sbt と jar をキャッシュする。5 分を超えたら Bolt 1 のふりかえりで見直す |
| 証明が自明すぎて学びにならない | ウォーキングスケルトンの目的は統合なので受け入れる。Bolt 2 以降で `require` を使う性質に進む |
