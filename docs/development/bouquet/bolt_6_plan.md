---
type: Plan
title: "Bolt 6 計画 - TLA+ と SPIN による受注・発注・届け日変更の検査"
description: "unit-shipment・unit-delivery-change を、TLA+ と SPIN で INV-08・09・10・11・15 と L-01・L-02 を検査し、反例を設計と Decider の修正につなげるまでのステップ計画。2026-12-21 に Plan Approval 済み（仮定 A-27〜A-32 は暫定どおり）。"
tags: [plan, bolt, formal-methods, ai-dlc, tla-plus, spin, shipment, delivery-change]
status: done
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T12:30:00Z }
sources:
  - resource: learning_development_plan.md
  - resource: bolt_4_report.md
  - resource: bolt_5_report.md
  - resource: ../../adr/bouquet/0003-decider-shape-in-stainless.md
  - resource: ../../adr/bouquet/0004-lot-inventory-in-stainless.md
  - resource: ../../adr/bouquet/0005-purchase-order-in-stainless.md
  - resource: https://github.com/k2works/case-study-bouquet-ai-dlc/blob/main/docs/requirements/bouquet/requirements_definition.md
  - resource: https://github.com/k2works/grokkingfp-excersice/tree/main/app/scala
---

# Bolt 6 計画 - TLA+ と SPIN による受注・発注・届け日変更の検査

## 1. Bolt ゴール

Bolt 1〜5 は Scala と Stainless で「1 つの Decider の中」を確かめてきました。Bolt 6 は視点を変え、**複数のプロセスが交互に動くときの性質**を、TLA+（TLC）と SPIN で確かめます。Stainless では書けない「いつか起きる（Liveness）」と「同時に動いたら壊れる（排他）」が主題です。次の 4 つを作ります。

1. **TLA+ モデル（受注 → 出荷・発注 → 入荷・届け日変更）**：状態は要件定義の状態モデルに合わせる。Safety として INV-08・09・11、Liveness として L-01・L-02 を検査する
2. **未確定事項 3・5・9 の選択肢の比較**：キャンセル・在庫不足の受注・分割入荷を、選択肢ごとにモデルを書いて、どの不変条件が壊れるかを表にする。決めるのは人（R-07）
3. **SPIN モデル（二重引当）**：新規受注と届け日変更が同じロットを同時に引き当てる状況を Promela で書き、INV-10 の反例（二重引当）を見つけ、排他の追加で直して再検査する。あわせて INV-15（デッドロックしない）を検査する
4. **反例の実装への反映**：見つけた反例を ScalaCheck のテストケースにし（R-05）、`unit-order` の Decider に `ChangeDeliveryDate`、`unit-shipment` に出荷対象の抽出と単品の消費を足して、モデルと実装を要求 ID でつなぐ

**確かめたい仮説**: 設計段階の反例が、実装の Decider の修正につながる。具体的には、(1) TLA+ の反例（状態の列）を読んで、どの前提が足りないかを自分の言葉で説明できるか、(2) 反例を ScalaCheck のテストケースに落とすと、Decider の修正前は落ち、修正後は通るか、(3) 小さなモデル（単品 2・ロット 3・受注 3・日数 4。R-04）で意味のある反例が出る大きさに収まるか。

| 項目 | 内容 |
| :--- | :--- |
| 含める Unit | `unit-shipment`（出荷対象の抽出、結束に使う単品の消費）、`unit-delivery-change`（届け日変更の可否判定と確定）。依存先は `unit-order`（Bolt 3）、`unit-inventory`（Bolt 4）、`unit-purchase`（Bolt 5） |
| 要求 ID | INV-08・09・10・11・15、L-01・L-02。Stainless 側は INV-08（出荷済は変更できない）を `OrderDecider` に追加して証明する。INV-14（再送）は Bolt 7 |
| 週 | 第 8・9 週（14h） |
| テスト戦略の水準 | Standard（モデル検査 + 例示テスト + 性質テスト + 証明） |
| 完了条件 | TLA+ で INV-08・09・11・L-01・L-02 を TLC が通り、SPIN で INV-10 の反例を見つけて直した版が通り、INV-15 を検査し、未確定事項 3・5・9 の比較表を作り、反例が ScalaCheck のテストになり、`ChangeDeliveryDate` が INV-08 を証明できる形で入り、CI が緑になる |

### スコープ外

- 未確定事項 3・5・9 の**決定**。比較して推奨を示すところまで。決定は人が行い、ADR に残す。決まるまでは、仮の選択（A-27・A-28・A-29）で進める
- 届け日変更の通知（未確定事項 4 の一部、システム外）、得意先が自分で確定するか受注スタッフの確認を通すか（未確定事項 4）。確定は 1 コマンドで表す
- INV-14（コマンド再送）、イベントストア・永続化・API・`application` モジュール（Bolt 7）
- 時刻が進むことの詳細なモデル（休業日、時間帯）。日は 1 日ずつ進む離散値とする（A-1 と同じ）
- Apalache・TLAPS（証明系）。TLC の有限モデル検査だけ

## 2. 設計の要点（3.1〜3.4 の簡略版）

ステップ 2 の機能設計の確認で、この表の案を確定します。

| 段階 | 決めること | 案 |
| :--- | :--- | :--- |
| 機能設計 | TLA+ の状態 | `orderState[o] ∈ {"受注済", "出荷済"}`（キャンセル比較では `"取消済"` を足す）、`deliveryDay[o]`（届け日）、`lotQty[l]`・`lotReserved[l]`（Bolt 4 の `available`・`reserved`）、`poState[p] ∈ {"発注済", "入荷済"}`、`today`（現在日）。Scala の型との対応表を `docs/design/bouquet/verification_models.md` に書く |
| 機能設計 | 動作（Next） | `PlaceOrder`・`ChangeDate`・`Ship`・`PlacePO`・`Arrive`・`Tick`（日を進める）。引当は `PlaceOrder` と `ChangeDate` の中で行う（Bolt 4 の `reserve` と同じ意味） |
| 機能設計 | 公平性の仮定 | `Tick` と `Ship`・`Arrive` に弱公平（WF）。L-01・L-02 はこの仮定のもとだけ成り立つことを検証一覧に書く（`Ship` が公平でないと L-01 は偽になるので、仮定が効いていることを、仮定を外した反例で確かめる） |
| 機能設計 | 状態爆発の抑え方 | 単品 2 種・ロット 3 つ・受注 3 件・日数 4 日（R-04）。対称性（`Permutations`）を使う。TLC の `-workers` と `-deadlock` を設定ファイルに書く |
| 機能設計 | SPIN の範囲 | プロセス：新規受注（P1）、届け日変更（P2）、出荷（P3）。共有：ロットの `available`・`reserved`。排他は `atomic` ブロックと、ロット単位のロック変数の 2 案を比べる（ステップ 7） |
| 機能設計 | Scala 側 | `OrderCommand.ChangeDeliveryDate(orderId, newDate)`・`OrderEvent.DeliveryDateChanged`（学習・開発計画 7.1 のスケッチどおり）。`OrderError.AlreadyShipped` は既存。足りるかの判定は `unit-inventory` の `projectedStock`（Bolt 4）を呼ぶ側で行い、`decide` には「足りる」という事実を渡す形にする（ADR 0006 で決める） |
| 機能設計 | `unit-shipment` | `shippableOn(orders, day): List[Order]`（出荷日が当日の受注済）と `consumption(order, product): List[(ItemId, Quantity)]`（結束に使う単品の消費。商品構成から）。在庫の状態は触らず、Bolt 4 の `reserved` を `available` から差し引く形の `Consume` イベントを使う。形は ステップ 9 で ADR に |
| NFR | モデル検査の時間 | TLC は 1 回 5 分以内（ローカル）、SPIN は 1 分以内。超えたら範囲（日数・受注数）を縮め、縮めた範囲を未検証範囲に書く |
| インフラ設計 | CI | `bouquet-scala.yml` とは別に、`bouquet-verification.yml` を新設する案（TLC と SPIN のジョブ。tla2tools.jar は GitHub リリースから、SPIN は apt またはソースから）。新設は確認ゲート（ステップ 2）。ジョブが重ければ main への push だけで動かし、PR では軽い設定だけにする |

境界の考え方：モデルは**業務ルールだけ**を書き、永続化・通信は書きません。モデルの名前・状態名は、要件定義の用語（受注済・出荷済・発注済・入荷済）と Scala の型に 1 対 1 で対応させます。

## 3. ステップ計画

人の確認が要るステップには **[確認]** を付けています。各ステップの完了時にチェックを付け、計画を変えるときは続ける前にもう一度承認を求めます。14h（第 8・9 週）に収めるため、Bolt 4・5 の反省（実装を先に書いてしまった）に合わせ、**TLA+・Promela では性質を先に書いて Red（反例）を確かめてから** モデルを直します。

### Unit A：TLA+ モデル（`unit-order`・`unit-purchase`・`unit-delivery-change`、第 8 週）

#### ステップ 1：スパイク — 環境と最小モデル

- [x] TLC（tla2tools.jar）と SPIN の入手方法を決める（このクラウド環境で GitHub リリースと apt が使えるかを先に確かめる）。バージョンと入手手順を記録する（R-02 と同じ型のリスク。Bolt 1 の Stainless 準備に時間を取られた反省から、先に見る）
- [x] 受注 1 件だけの最小モデル（`受注済 → 出荷済`）を TLA+ で書き、`TypeOK` と INV-09（同じ受注は 2 回出荷されない）が TLC で通ることを確かめる。実行時間を測る
- [x] ディレクトリ `apps/bouquet/verification/tla/`・`spin/` を作り、TLC の設定ファイルの書き方を決める
- [x] **[確認]** ツールのバージョンと配置を ADR `docs/adr/bouquet/0006-tla-and-spin-setup.md` に書き、承認を受ける

#### ステップ 2：機能設計 — モデルの範囲と仮定の確認

- [x] `docs/design/bouquet/verification_models.md` に、状態・動作・公平性・範囲（単品 2・ロット 3・受注 3・日数 4）と Scala の型との対応表を書く
- [x] 仮定 A-27〜A-32（5 章）を一覧にして、回答を受ける
- [x] **[確認]** 機能設計と仮定への回答、および CI の新設（`bouquet-verification.yml`）を承認してもらう（ここでモデルを書き始める）

#### ステップ 3：Red — 性質を先に書いて反例を見る（INV-08・09・11）

- [x] 受注・出荷・届け日変更のモデルを、**変更の可否の検査を入れない版**（`ChangeDate` が出荷済でも、在庫不足でも動く）で書き、Safety を先に書く：INV-08（出荷済は変更できない）、INV-11（変更後の出荷日に花材が足りる場合だけ確定する）
- [x] TLC が反例を返すことを確かめる（Red）。反例の状態列を `docs/design/bouquet/verification_models.md` に貼り、どの前提が足りないかを 1 文で書く（仮説 (1)）

#### ステップ 4：Green — 検査を入れて通す

- [x] `ChangeDate` に「受注済であること」（INV-08）と「変更後の出荷日の予定在庫が足りること」（INV-11）の前提を入れ、TLC で Safety が通ることを確かめる
- [x] 通ったことを疑う：前提を 1 つ外す変異で、対応する性質が落ちることを確かめる（空虚に通っていないことの確認）。探索した状態数と日数を記録する

#### ステップ 5：発注・入荷と Liveness（L-01・L-02）

- [x] 発注 → 入荷のモデル（`発注済 → 入荷済`）を足し、L-02（発注済はいずれ入荷済になる）を `<>` と弱公平で書く。公平性を外した版で TLC が反例（入荷されないまま止まる）を返すことを確かめ、仮定が効いていることを示す
- [x] L-01（受注済は、出荷日が来ればいずれ出荷済になる）を同様に書く。`Tick` が止まる実行や、`Ship` が選ばれ続けない実行が反例になるので、公平性の置き方を記録する
- [x] 発注の数量と入荷が `unit-inventory` の `Incoming` と `Lot` につながることを、モデルの変数の対応で確かめる（Bolt 5 の `incomingOf`・`lotOf`）

#### ステップ 6：未確定事項 3・5・9 の比較

- [x] 比較用に、モデルの差分を小さく保ってバリエーションを作る（設定のフラグまたは別 `.tla`）：
  - 未確定事項 3（キャンセル）：`取消済` 状態と `Cancel` を足し、「取消済は出荷しない」「取り消すと引当が戻る」が保たれるか（INV-09・10。採用なら INV-16 を追加）
  - 未確定事項 5（在庫不足の受注）：「受け付けない」と「受け付けて発注で補う」で、INV-06・11 と L-01 がどう変わるか
  - 未確定事項 9（分割入荷）：入荷を複数回にしたとき、発注の状態（`一部入荷`の要否）、INV-04（倍数が分割後も保たれるか）、L-02 がどうなるか（Bolt 5 の申し送り）
- [x] 結果を表にまとめる（選択肢 × 性質、成り立つ / 反例 / 追加の仮定）。推奨を 1 つ示すが、決めない
- [x] **[確認]** 比較表を見てもらい、仮の選択（A-27〜A-29）を確認する。決定は人が行い、結果を ADR 0007 に書く。case-study-bouquet-ai-dlc の要件定義への反映は、依頼のメモとしてまとめる

### Unit B：SPIN モデルと実装への反映（`unit-delivery-change`・`unit-shipment`、第 9 週）

#### ステップ 7：Red — 二重引当（INV-10）の反例を見つける

- [x] Promela で、新規受注（P1）と届け日変更（P2）が、同じロットの `available` を読んで引き当てるモデルを、**排他なし**で書く。INV-10（同じロットの同じ数量が 2 つの受注に二重に引き当てられない）を、`assert(reserved <= stock)` と LTL で書く
- [x] SPIN が反例（読んでから書くまでの間に割り込まれる実行）を返すことを確かめる（Red）。`spin -t` の出力を読み、割り込みの順序を図（PlantUML のシーケンス図）にして `docs/design/bouquet/verification_models.md` に書く
- [x] この反例が TLA+ のモデルでも再現できるか（`ChangeDate` と `PlaceOrder` を 2 ステップに分ける）を試し、どちらが読みやすいかを記録する（ツールの使い分けの学び）

#### ステップ 8：Green — 排他で直して再検査する（INV-10・15）

- [x] 排他の 2 案を比べる：(a) 「読んで書く」を `atomic` にまとめる、(b) ロット単位のロック変数を取る。(b) は INV-15（デッドロックしない）が問題になるので、ロットを複数取る順序をそろえる版とそろえない版を書く
- [x] (a)・(b) で INV-10 が通ることを確かめ、(b) のそろえない版で `spin` がデッドロック（`invalid end state`）を返すことを確かめる（INV-15 の Red）。そろえた版で通す（Green）
- [x] 出荷（P3）を足して 3 プロセスで再検査する。探索した状態数、`-DVECTORSZ`・メモリの設定を記録し、範囲（受注 3・ロット 3）を未検証範囲に書く
- [x] 実装への写し方を決める：Decider の `decide` は 1 回の判断が原子的（イベント列に楽観的排他をかける）。この前提を、Bolt 7 のイベントストア（バージョンによる排他）の要件として ADR 0008 に書く

#### ステップ 9：反例を ScalaCheck と Decider につなぐ（R-05）

- [x] ステップ 3・7 の反例を、**Scala の例示テストと性質テストに先に書く**（Red）：出荷済の受注に `ChangeDeliveryDate` は拒否（INV-08）、足りない出荷日への変更は拒否（INV-11）、同じロットに 2 つの引当を同じ状態から別々に決めたとき、片方を適用した後にもう片方を適用すると `Lot` の不変条件（INV-01）または楽観的排他の拒否で止まること
- [x] `OrderDecider` に `ChangeDeliveryDate`・`DeliveryDateChanged` を足して緑にする。INV-08 を事後条件にして Stainless で証明する（`evolve` は全域関数にする案を第一候補にする。ADR 0004・0005 の流れ）。終わらなければ補題に分け、5 分で打ち切って再挑戦は 1 回
- [x] `unit-shipment`：`shippableOn`・`consumption` を実装し、例示テストと ScalaCheck（出荷対象は出荷日が当日の受注済だけ、消費の合計は商品構成の和）で確かめる。単品の消費を Bolt 4 の在庫に反映する `Consume` の形は、INV-07（単品ごとの総量保存）が「出庫後に出庫分だけ減る」に変わる点を ADR 0008 に書く
- [x] 例示テスト・性質テストと実装の順は、**テストを先に書く**。守れなかった場合は終了報告に書く（Bolt 3・4・5 は 3 回続けて逸脱した）

#### ステップ 10：ドキュメントの同期

- [x] `docs/design/bouquet/verification_requirements.md`：INV-08・09（TLA+）・10・11・15・L-01・L-02 の行を追加する（検証対象・前提・結果・反例・未検証範囲。モデル検査の範囲は、探索した単品数・受注数・日数まで書く）
- [x] `docs/design/bouquet/unit_order_domain_model.md`（届け日変更）と、`unit_shipment_domain_model.md`・`unit_delivery_change_domain_model.md` の要否を決めて更新する（小さければ `unit_order_domain_model.md` に統合し、新規ファイルを増やさない）
- [x] 学習記録 `docs/journal/bouquet/` に第 8・9 週分を書く（TLA+ の状態列を読む、SPIN の反例をたどる、Liveness と公平性）
- [x] `docs/development/bouquet/index.md` の Bolt 6 の行、学習・開発計画の進捗チェックリスト「第 8・9 週」を更新する

#### ステップ 11：承認ゲートと終了報告

- [x] **[確認]** レビュー：INV-08・11 の TLA+ の反例が何を意味していたか、公平性の仮定が L-01・L-02 に何をもたらすか、SPIN の二重引当が起きる実行を、自分の言葉で説明できるか（R-08）。モデルの範囲（単品 2・ロット 3・受注 3・日数 4）で保証されることと、されないことを言えるか。記録は `docs/review/bouquet/bolt_6_gate_review.md`
- [ ] Bolt 6 の終了報告（ふりかえりを含む）を書き、仮説の答えと Bolt 7 への申し送り（楽観的排他の要件、INV-14、検証報告書に書く未検証範囲）を決める

遅れた場合の削り方：第 8 週の終わりに進み具合を確かめ、遅れていれば、(1) ステップ 6 の未確定事項 3（キャンセル）の比較を削る（R-01。他の 2 つは残す）、(2) ステップ 8 の (b) ロック変数案と、出荷（P3）を足した 3 プロセス版を削る、(3) ステップ 9 の `unit-shipment` の `consumption` の Stainless 証明を ScalaCheck のみにする。これらは再承認が要る計画変更には当たりません。INV-10 の反例と修正（ステップ 7・8 の (a)）、INV-08 の証明は削りません。

## 4. 新しく作るもの（Plan Approval の対象）

| 種類 | 対象 |
| :--- | :--- |
| 新規ファイル・ディレクトリ | `apps/bouquet/verification/tla/`（`.tla`・`.cfg`）、`apps/bouquet/verification/spin/`（`.pml`）、`apps/bouquet/domain/src/main/scala/bouquet/shipment/`（出荷対象・消費）、対応する `domain-test` のテスト、ADR 0006・0007・0008、`docs/design/bouquet/verification_models.md`、レビュー記録、終了報告。`unit_shipment_domain_model.md`・`unit_delivery_change_domain_model.md` は小さければ作らず既存に統合する |
| 外部ライブラリ・ツール（確認必須） | **TLC（tla2tools.jar。GitHub リリースから）と SPIN（apt またはソース）**。どちらも開発・CI でのみ使い、アプリケーションの依存には入れない。バージョンは ADR 0006 に固定する |
| 既存ファイルの変更 | `OrderDecider`・`Order.scala`（`ChangeDeliveryDate` の追加。既存の `PlaceOrder`・`Ship` の振る舞いは変えない）、`index.md`、`verification_requirements.md`、`unit_order_domain_model.md`、`learning_development_plan.md`（進捗チェックリスト）。`product`・`inventory`・`purchase` のコードは原則変更しない。在庫への `Consume` が要るときは、ステップ 9 で変更範囲を確認する |
| CI（確認必須） | `.github/workflows/bouquet-verification.yml` の新設（ステップ 2 で承認を受ける）。`bouquet-scala.yml` は変更しない |
| 作らないもの | `application` モジュール、キャンセルの本実装（比較の結果次第で Bolt 7 以降）、分割入荷の本実装、通知、API・DB |

## 5. 仮定と未確定事項

要件定義に根拠が無いものは、仮定で埋めずにここに挙げます。**ステップ 2 の確認で回答をお願いします。** 計画の承認の時点では、暫定の扱いで進めてよいかだけ確認させてください。

| # | 仮定・問い | 暫定の扱い | 確かめるステップ |
| :--- | :--- | :--- | :--- |
| A-27 | 未確定事項 3（キャンセル）：比較は行うが、基本モデルには含めない。基本は「キャンセルなし」（要件定義の状態モデルは受注済・出荷済の 2 状態） | キャンセルなし | ステップ 2・6 |
| A-28 | 未確定事項 5（在庫不足の受注）：基本モデルは「受け付けない」（Bolt 3 の `PlaceOrder` と、計画 5 章の方針どおり、境界で拒否する） | 受け付けない | ステップ 2・6 |
| A-29 | 未確定事項 9（分割入荷）：基本モデルは「発注の数量どおり 1 回」（Bolt 5 と同じ）。分割入荷は比較用のバリエーション | 1 回の入荷 | ステップ 2・6 |
| A-30 | 届け日変更を申し込める期間（未確定事項 4）：モデルでは「受注済であり、変更後の出荷日が現在日以降」であれば申し込める。出荷日の当日・前日の変更を許すかは、変更後の出荷日 ≥ 現在日で表す（過去の出荷日への変更は不可） | 変更後の出荷日 ≥ 今日 | ステップ 2・3 |
| A-31 | 届け日変更の可否は、変更後の出荷日の予定在庫（Bolt 4 の `projectedStock`）が、必要な単品の数量以上であること（INV-11）。他の受注の引当を奪うことはしない（INV-10 に反する） | 予定在庫で判定 | ステップ 2・4 |
| A-32 | 出荷による単品の消費は、出荷日当日に 1 回、引当済の数量を減らす。結束・出荷の失敗（花材の品質不良など）は扱わない | 消費は出荷時に 1 回 | ステップ 2・9 |
| A-33 | モデルでは「出荷日が来た受注済がある間は日を進めない」（運用で出荷日の当日に必ず出荷する）。外すと L-01 に反例（C-04）。実装では出荷日を過ぎた受注の扱いが Bolt 7 の論点 | ガードあり | ステップ 5（実施済） |
| A-34 | 入荷は入荷予定日以降ならいつでも登録でき、遅れの上限は持たない（L-02 は弱公平のもとで成り立つ） | 上限なし | ステップ 5（実施済） |
| A-35 | 届け日変更は受注 1 件あたり回数に上限がある（モデルでは 1 回）。上限が無いと L-01 に反例（C-05）。要件定義の未確定事項 4 に追記を依頼する | 上限あり（人の回答待ち） | ステップ 5（実施済） |

## 6. リスク

| リスク | 対応 |
| :--- | :--- |
| TLC・SPIN の入手・動作確認（クラウド環境のネットワーク制限。Bolt 5 の sbt・z3 の準備で時間を使った） | ステップ 1 で最初に確かめる。入手できなければ、手順を ADR 0006 に書き、確認できた範囲だけで進める。ローカルでの実行手順（`gulp` タスクまたは `ops/`）を整える。**ジョブを CI に載せられないときは、報告に書く** |
| 状態爆発で TLC・SPIN が終わらない（R-04） | 範囲を縮める（日数 4、受注 3、ロット 3）。対称性を使う。縮めた範囲は検証一覧の未検証範囲に必ず書く |
| モデルが実装とずれる（R-05） | 要求 ID と型の対応表（ステップ 2）、反例の ScalaCheck 化（ステップ 9）で照合する。Decider の仕様変更はモデルの変更とセットで行う |
| 公平性の置き方を誤り、L-01・L-02 が空虚に通る、または通らない | 公平性を外した版で反例が出ることを確かめる（ステップ 5）。変異で性質が落ちることを確かめる（ステップ 4） |
| 未確定事項で設計が止まる（R-07） | 暫定の扱い（A-27〜A-29）で進め、比較表と推奨を提示する。決まらなくても Bolt は進める |
| TLA+・Promela の記述を AI が書き、理解しないまま通す（R-08） | 反例を読んで意味を説明する、前提を外して落ちることを確かめる（ステップ 4）、ゲートで説明する（ステップ 11） |
| 14h の Bolt に対してステップが多い | 上の「遅れた場合の削り方」に従う |
| テスト・性質を先に書く順を守れない（Bolt 3〜5） | ステップ 3・7 は性質が先、ステップ 9 は Scala のテストが先。守れなかった場合は終了報告に書く |
