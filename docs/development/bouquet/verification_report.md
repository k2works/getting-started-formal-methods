---
type: Report
title: "検証報告書 - 花束問題 × 形式手法"
description: "全要求 ID（INV-01〜15・L-01・L-02）の対象・前提・ツール・結果・反例・未検証範囲。何が保証され、何が保証されないかを要求 ID ごとに書く。Bolt 7 時点。"
tags: [report, verification, formal-methods]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-21T04:10:00Z }
sources:
  - resource: learning_development_plan.md
  - resource: ../../design/bouquet/verification_requirements.md
  - resource: ../../design/bouquet/verification_models.md
  - resource: ../../adr/bouquet/0007-open-issues-3-5-9.md
---

# 検証報告書 - 花束問題 × 形式手法

形式検証は、**仕様と前提の範囲内での保証**です。システム全体の安全認証ではありません。この報告書は、各要求について「何が保証され、何が保証されないか」を 1 文ずつ書きます。行ごとの詳細（前提・反例・生成範囲）は [要求 ID 一覧と検証状況](../../design/bouquet/verification_requirements.md) にあります。

## 1. 使ったツールとバージョン

| ツール | バージョン | 何を確かめたか |
| :--- | :--- | :--- |
| Stainless | 0.11.5（nativez3、z3 4.8.12）。Scala は LARA 版 3.11.0-RC1 nightly（ADR 0001） | `domain` の純粋な関数の事後条件・補題（検証条件 428 件、無効 0、不明 0） |
| ScalaTest・ScalaCheck | 3.2.19・scalatestplus 3.2.14.0 | 例示テスト・性質テスト・並行テスト（domain-test 97 件、application 39 件） |
| TLC | 2026.12.16.022133 | `Bouquet.tla`・`BouquetResend.tla`（受注・発注・届け日変更・再送） |
| SPIN | 6.5.2 | `Reserve.pml`（二重引当・デッドロック） |
| cats-effect・fs2 | 3.6.0・3.11.0 | `application`（Event Store、Read Model、並行） |

## 2. 結果の一覧

<!-- article:begin results-table -->
| 要求 ID | 対象・前提 | 手段 | 結果 | 証跡・反例 | 保証されないこと（未検証範囲） |
| :--- | :--- | :--- | :--- | :--- | :--- |
| INV-01 ロットの数量が負にならない | `Lot` の型の不変条件。`evolve` は全域関数 | Stainless、ScalaCheck | 証明済 | Stainless Valid。仮実装で INVALID を確認。入荷日 ≦ 期限の条件は、条件を残したまま `Lot` を作る側の計算を誤ると Stainless が INVALID にする。条件そのものを消した場合は Stainless は気づかないので、`AllocateSpec` のテストで確かめる（条件を消すと 1 件失敗する） | 数量の上限は設けない。ScalaCheck は数量 1〜20 など限られた範囲 |
| INV-02 出荷日は届け日の前日 | 日数モデル（BigInt の日数）。休業日の前倒しなし（A-1） | Stainless、ScalaCheck | 証明済 | Stainless Valid。LocalDate との対応は 1900〜2200 年で性質テスト | 暦との一致は証明していない。休業日は扱わない |
| INV-03 1 受注 1 届け先 1 商品、数量は正 | 型（`Order`・`Quantity`） | 型、Stainless、ScalaCheck | 証明済 | Valid、性質テスト緑 | 商品・届け先の実在は検査しない（A-12） |
| INV-04 発注数量は購入単位の倍数 | 購入単位は発注時点の値（ADR 0005） | 型、Stainless、ScalaCheck | 証明済 | Valid。発注の検査を外すと、Stainless が INVALID を 2 つ報告する（連載の第 5 章） | 分割入荷・数量違いは扱わない（未確定事項 9 は現状維持） |
| INV-05 入荷予定日は発注日 + リードタイム以降 | 同上 | 型、Stainless、ScalaCheck | 証明済 | Valid。リードタイムの比較の `>=` を `>` に変えると、`domainTest` の 19 件中 10〜11 件が落ちる（連載の第 5 章。Stainless は Valid のまま。11 件のときは ScalaCheck の 1 件が加わる） | 入荷の遅れ・早まりは扱わない。境界の誤りは、Stainless ではなく例示テストが見つける |
| INV-06 期限切れ・入荷前のロットを引き当てない | 境界：出荷日 = 期限の日は使える（A-13） | Stainless、ScalaCheck | 証明済 | Valid、性質テスト緑 | 期限の昇順（FEFO）は証明の前提にせず ScalaCheck のみ（ADR 0004） |
| INV-07 引当の前後で総量が変わらない（出庫後は出庫分だけ減る） | 在庫は単品ごとのロットの列 | Stainless、ScalaCheck | 証明済（引当・解放・消費） | Valid（428 件）。アプリ全体で 総量 = 入荷合計 − 消費合計を性質テストで確認 | 消費・解放の対象ロットを履歴から求める部分は殻で、テストのみ |
| INV-08 出荷済は届け日を変更できない | 状態は受注済・出荷済の 2 つ（未確定事項 3：キャンセルなし） | Stainless、ScalaCheck、TLC、SPIN、結合テスト | 保証 | TLC 反例なし（15,567 状態）。反例 C-01 を設計の漏れとして修正 | TLA+：単品 1・受注 3・ロット 3・日数 4。SPIN：ロット 2・受注 2 |
| INV-09 受注済だけが出荷でき、2 回出荷されない | 同上 | Stainless（帰納）、ScalaCheck、TLC | 証明済 | Valid、TLC 反例なし | 並行する出荷は TLA+ の範囲のみ |
| INV-10 二重引当なし | 判断（読み取りと書き込み）が原子的であること | TLC、SPIN、並行テスト | 排他ありで保証 | SPIN：排他なしは違反、atomic・ロック（昇順）は通る。実装：2 並行で片方だけ成功、`NaiveStore` では二重 | SPIN はロット 2・受注 2・プロセス 3。実装の並行テストは、競合の起こり方を 1 通りに固めた例示（新規受注どうし、受注 × 届け日変更、届け日変更 × 出荷、出荷 × 出荷）のみ。起こり方のすべては調べていない。永続化ストアでの競合は未検証 |
| INV-11 変更後の出荷日に足りる場合だけ確定 | 足りるかは在庫の Decider の引当可否で導出（ADR 0008） | Stainless、ScalaCheck、TLC、結合テスト | 保証 | 反例 C-02 を修正。`stockEnough` を常に真にする変異で落ちた | 旧引当を解放して判定する（A-44 解消）。変更回数 1 回（A-35）は人の回答待ち |
| INV-12 予定在庫の恒等式 | 引当済は廃棄予定に含めない（A-20）。負になりうる（A-19） | Stainless、ScalaCheck | 証明済（漸化式） | Valid | 0 日目の値は ScalaCheck のみ。入荷予定・出庫予定は発注・出荷を Read Model につなぐまで空（A-46） |
| INV-13 同じイベント列から同じ状態と在庫推移を復元 | イベントは Decider が返したもの | ScalaCheck | 性質テストで確認 | domain の `replay` と一致、分割畳み込みが一致、何度でも同じ。畳み込みの順を逆にする変異で落ちた | インメモリのみ。DB からの復元は未実施。Stainless では未証明 |
| INV-14 再送で二重に処理されない | commandId の記録。拒否されたコマンドは記録しない | TLC、ScalaCheck、例示 | 確認 | TLC：記録ありは反例なし、変更上限 3・記録なし（Loose）は反例（上限 1 のときは、上限が再送を防ぐので反例なし。Guarded）。応答消失後の再送は Duplicate | 出荷は受注済のときだけ（Decider）という守りでも、出荷の再送は拒否される。変更の再送は、上限（3 回、A-35。`application` の `CommandHandler` が守る）では防げず、commandId の記録だけが守り（上限が 1 回だったときは、上限が防いでいた）。TLA+ は受注 2。保持期間は無期限 |
| INV-15 デッドロックしない | ロットを昇順に取る | SPIN | 保証 | 昇順は通る、逆順（MODE=3）は invalid end state | 2 ロット・3 プロセス。ロック以外の待ちは対象外 |
| L-01 受注済はいずれ出荷済 | 弱公平（Tick・Ship）、出荷日の当日に出荷、変更回数に上限（A-33・A-35） | TLC | 前提のもとで保証 | 反例 C-03・C-04・C-05 で、前提がなぜ要るかを確認 | 時間は離散日。単品 1 種。出荷日を過ぎた受注の扱いは未モデル |
| L-02 発注済はいずれ入荷済 | 弱公平（Tick・Arrive）、入荷は入荷予定日以降いつでも（A-34）、変更回数に上限（A-35） | TLC | 前提のもとで保証 | 反例 C-03（公平性）・C-05（変更回数の上限）。`WF_vars(Tick)` を外しても破られる | 入荷が遅れる上限（期限）は未モデル |
<!-- article:end results-table -->

## 3. 保証されることと、されないこと

**保証されること**

- `domain` の純粋な関数（Decider、引当・解放・消費、出荷日算出など）の事後条件は、Stainless が Valid にした範囲（事前条件を満たす入力）で、**どんな入力でも**成り立つ
- 設計の性質（受注の状態遷移、届け日変更、二重引当、デッドロック、Liveness）は、**モデルに書いた範囲（単品 1 種・受注 3・ロット 3・日数 4。SPIN はロット 2・受注 2）で**、TLC・SPIN が全状態を調べて確かめた
- 楽観的排他により、同じバージョンの在庫を読んだ 2 つの判断のうち、片方だけが追記できる（インメモリ、2 並行の例示）

**保証されないこと**

<!-- article:begin not-guaranteed -->
- モデルの範囲より大きい構成（単品 2 種以上、受注 4 件以上）での振る舞い
- 殻（`application`）の性質は、例示・性質・並行テストのみ。Stainless では証明していない。テストが調べた入力の範囲を超えると保証は無い
- 永続化（DB）、ネットワーク、複数プロセス間の競合。Bolt 7 の Event Store はインメモリ
- 要件定義の未確定事項 3・5・9 を現状維持にした前提（キャンセルなし、在庫不足は受け付けない、入荷は 1 回）。変えると L-01 などが成り立たなくなる（ADR 0007）
- TLA+ のモデルと Scala の実装の対応は、人が手で写したもの。モデルと実装には、次の差がある（モデルは品質維持期限を持たない。実装の `CommandHandler` は出荷・受注の日付を検査しない。モデルは未入荷のロットも予定日で引き当てるが、実装の在庫は入荷済のロットだけ。届け日変更の回数の上限と過去日の拒否は、Stainless の証明の外の `CommandHandler` が持つ）
- 並行テストで確かめたのは、新規受注どうしの競合だけ。受注と届け日変更、出荷と届け日変更、出荷どうしの並行は、テストがない
- 要件定義そのものの正しさ。モデルは要件を写したもので、要件が間違っていれば検証も間違った仕様を守る
<!-- article:end not-guaranteed -->

## 4. 反例の一覧

<!-- article:begin counterexamples -->
| 反例 | 構成 | 破れた性質 | どの前提が足りなかったか | どう直したか |
| :--- | :--- | :--- | :--- | :--- |
| C-01 | `Bouquet_NoStateCheck` | INV-08 | 届け日変更が受注済かを見ていない | `ChangeDate` の事前条件に受注済を足す |
| C-02 | `Bouquet_NoStockCheck` | INV-11 | 変更後の出荷日に足りるかを見ていない | 引当の可否を条件にする（`stockEnough`） |
| C-03 | `Bouquet_L_NoFair` | L-01・L-02 | 弱公平の仮定 | 仮定として記録（A-33） |
| C-04 | `Bouquet_L_NoTickGuard` | L-01 | 出荷日の当日に出荷する運用の前提 | 出荷日が来た受注済がある間は日を進めない |
| C-05 | `Bouquet_L_Unlimited` | L-01・L-02 | **届け日変更の回数の上限**（設計の漏れ） | 上限を持つ（A-35。要件定義に追記を依頼する） |
| C-06 | 実装の `NaiveStore` | INV-10 | 期待バージョンの検査（楽観的排他） | `InMemoryEventStore` が複数ストリームをまとめて検査する（ADR 0009） |
| C-07 | `Resend_Loose` | INV-14 | commandId の記録（変更上限を緩めたとき） | 処理済の commandId を記録し、再送を判断し直さない |
<!-- article:end counterexamples -->

## 5. 未確定事項への決定

| 未確定事項 | 決定 | 根拠 |
| :--- | :--- | :--- |
| 3 受注のキャンセル | 扱わない | ADR 0007。比較で L-01 が成り立たなくなる |
| 5 在庫が足りない注文 | 受け付けない | ADR 0007。受け付けると L-01 が成り立たない |
| 9 分割入荷・数量違い | 発注の数量どおり 1 回 | ADR 0007 |
| 4（追記）届け日変更の回数 | 3 回（2026-12-23 に k2works が暫定の 1 回から変更）。現在日以降（A-30・A-35） | 値は人が決めた。要件定義への反映は別リポジトリの PR |

## 6. 再現手順

- Stainless と ScalaCheck・並行テスト：`npx gulp bouquet:ci`（`sbt scalafmtCheckAll compile test`）
- TLC：`apps/bouquet/verification/run-tla.sh`（全構成で約 10〜25 分。反例が出る構成は、破れる性質の名前まで照合する）
- SPIN：`apps/bouquet/verification/run-spin.sh`（反例が出る構成は、最初の違反の行まで照合する）
