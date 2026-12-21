---
type: Plan
title: "Bolt 7 計画 - Event Sourcing・楽観的排他・検証報告書"
description: "application モジュール（インメモリ Event Store・Read Model・楽観的排他・コマンド再送の冪等性）を作り、INV-13・14 を確かめ、CI と検証報告書で全要求 ID の結果と未検証範囲を整理するまでのステップ計画。2026-12-21 に Plan Approval 済み（外部ライブラリ・仮定 A-36〜A-43 は暫定のとおり）。"
tags: [plan, bolt, formal-methods, ai-dlc, event-sourcing, cqrs, verification-report]
status: done
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-21T03:00:00Z }
sources:
  - resource: learning_development_plan.md
  - resource: bolt_6_report.md
  - resource: ../../adr/bouquet/0003-decider-shape-in-stainless.md
  - resource: ../../adr/bouquet/0007-open-issues-3-5-9.md
  - resource: ../../adr/bouquet/0008-delivery-change-and-exclusion.md
  - resource: ../../design/bouquet/verification_requirements.md
  - resource: https://github.com/k2works/case-study-bouquet-ai-dlc/blob/main/docs/requirements/bouquet/requirements_definition.md
  - resource: https://github.com/k2works/grokkingfp-excersice/tree/main/app/scala
---

# Bolt 7 計画 - Event Sourcing・楽観的排他・検証報告書

## 1. Bolt ゴール

Bolt 1〜6 で、純粋な Decider（`decide`・`evolve`）と、TLA+・SPIN によるモデルができました。Bolt 7 は、それらを**イベントの列として保存し、復元し、並行して使う殻（Imperative Shell）**を作り、12 週間の成果を検証報告書にまとめます。次の 4 つを作ります。

1. **インメモリ Event Store と楽観的排他**：集約ごとのイベントストリームにバージョンを持たせ、「読んだバージョンのまま書く」ときだけ追記できるようにする。ADR 0008 の要件（1 回の判断＝在庫の読み取りと書き込みを原子的にする）を実装し、SPIN の二重引当（INV-10）が実装でも起きないことを並行テストで確かめる
2. **Read Model（CQRS）**：イベント列から受注の状態と在庫推移（`projectedStock`）を復元する。INV-13（同じ初期状態とイベント列から同じ状態と在庫推移を復元できる）を ScalaCheck で確かめる
3. **コマンドの再送（INV-14）**：同じコマンドを再送しても二重に処理されないことを、`commandId` による冪等性で実現し、TLA+ の小さなモデルと ScalaCheck で確かめる
4. **CI と検証報告書**：全要求 ID（INV-01〜15・L-01・L-02）の対象・前提・ツール・結果・反例・未検証範囲を一覧にする。Bolt 6 の持ち越し（出荷による在庫の消費、変更回数の上限 A-35 など）を片づける

**確かめたい仮説**: 純粋な Decider を殻から呼ぶ形にしても、Stainless・TLA+・SPIN で確かめた性質が、結合した実装でも保たれる。具体的には、(1) 在庫の判定と届け日変更の確定を同じバージョンのもとで行うと、SPIN の二重引当の実行を再現しても片方が楽観的排他で拒否されるか、(2) 殻のテストが「Decider の性質を再証明する」のではなく「結合の誤り（バージョンの扱い、判定結果の渡し忘れ）」だけを見つけられる粒度に収まるか、(3) 未検証範囲を、読み手が「何が保証され、何が保証されないか」を言える形で書けるか。

| 項目 | 内容 |
| :--- | :--- |
| 含める Unit | 横断（`application`）。依存先は `unit-order`・`unit-inventory`・`unit-purchase`・`unit-shipment`（Bolt 1〜6）。Unit としては新しい `unit-event-store`（Event Store と Read Model）を足す案（A-36） |
| 要求 ID | INV-13・14（主）、INV-10 の実装側の確認、INV-07 の言い換え（出庫後）、全件の報告 |
| 週 | 第 10〜12 週（21h）。第 11 週は計画どおり拡張（Ref・Fiber・Resource・API・DB の試作）で、API・DB は削れる（R-01・R-06） |
| テスト戦略の水準 | Standard（例示テスト + 性質テスト + 並行テスト。殻では Stainless を使わない） |
| 完了条件 | `application` モジュールが入り、Event Store の追記・読み出し・楽観的排他が例示テストと性質テストで確かめられ、INV-13・14 が ScalaCheck で通り、並行に同じロットを引き当てるテストで二重引当が起きず、CI が緑で、検証報告書に全件の結果と未検証範囲が書かれ、承認ゲート（R-08）を通る |

### スコープ外

- 本番相当の永続化（PostgreSQL の運用、マイグレーションの管理）。DB は試作（拡張目標）で、第 11 週の最後に必要と判断したときだけ
- 認証・認可、通知（要件定義でシステム外）
- Stainless による殻の証明（`IO` と `Ref` は Stainless で扱えない。検証は ScalaCheck・並行テスト・モデル検査）
- 未確定事項 3・5・9 の本実装（ADR 0007 で現状維持を決定済み）
- スナップショット・イベントのバージョン移行（アップキャスト）。長い履歴の最適化は扱わない

## 2. 設計の要点（3.1〜3.4 の簡略版）

ステップ 2 の機能設計の確認で、この表の案を確定します。

| 段階 | 決めること | 案 |
| :--- | :--- | :--- |
| 機能設計 | ストリーム | 集約ごとに 1 ストリーム：受注（`order-<id>`）、在庫（`stock`、全ロットで 1 本）、発注（`purchase`）。バージョンは 0 から始まるイベント数（追記後の長さ） |
| 機能設計 | Event Store | `trait EventStore[E]`：`load(stream): IO[(Version, List[E])]`、`append(stream, expected: Version, events, commandId): IO[Either[AppendError, Version]]`。`AppendError` は `VersionConflict(expected, actual)` と `DuplicateCommand`。実装は `Ref[IO, Map[...]]` のインメモリ（Part V の `Ref`）。永続化は将来 `DoobieEventStore` に差し替えられる形にする（Part VI の `DataAccess` と同じ考え方） |
| 機能設計 | コマンドハンドラ | 殻の 1 関数：読む（`load`）→ `decide` → `append(expected = 読んだバージョン)`。`VersionConflict` のときは再読み込みして再試行（上限つき）。純粋な `decide`・`evolve` は呼ぶだけで、殻に業務ルールを書かない |
| 機能設計 | 届け日変更の結合 | `stockEnough` を、在庫ストリームの読み取り（`projectedStock`）から導出して `decide` に渡す。**受注ストリームと在庫ストリームを跨ぐので、1 回の判断を原子的にする方法が要る**。案：(a) 在庫ストリームに引当イベントを同じバージョンで追記し、受注側への追記を後にする（失敗したら補償）、(b) 受注と在庫を 1 つの「注文処理」ストリームにまとめる、(c) 2 つのストリームのバージョンをまとめて検査する追記を `EventStore` に持たせる。推奨は (c)（SPIN の `MODE=1` に最も近い）。ADR 0009 で決める |
| 機能設計 | Read Model | `OrderView`（受注 ID → 状態）と `StockView`（ロットと予定在庫）。イベント列からの `fold`（純粋）と、ストリームを購読して更新する `fs2.Stream`（殻）に分ける。復元は `replay` と同じ結果になること（INV-13） |
| 機能設計 | 冪等性（INV-14） | `commandId` を持つコマンドの結果をストアに記録し、再送は同じ結果を返して二重に追記しない。TLA+ では「再送を加えた `Bouquet`」の小さな構成で `Ship`・`ChangeDate` の二重処理が起きないことを検査する |
| 機能設計 | 出庫と INV-07 | 出荷による消費（`Shipment.consumption`）を在庫に反映する `StockConsumed` を Bolt 4 の `Stock` に足す。INV-07 は「出庫後は総量が出庫分だけ減る」に言い換える（ADR 0008 の持ち越し）。`domain` の変更は Stainless を再実行する |
| NFR | 並行 | 同じロットを引き当てる 2 つのコマンドを `parSequence` で同時に流す性質テスト（ScalaCheck ではなく、繰り返し回数を決めた例示の並行テスト）。拒否される側が `VersionConflict` を受け取り、再試行後に足りなければ `InsufficientStock` になること |
| NFR | 失敗の注入 | `EventStore` のスタブで、追記の失敗・遅延・競合を注入して、殻が二重にイベントを作らないことを確かめる（Part VI のスタブとプロパティベーステスト） |
| インフラ設計 | ビルド | `application` を新設（cats-effect 3.6.0・fs2 3.11.0。grokkingfp-excersice と同じ版）。`domain` は Stainless を有効にした LARA 版 Scala 3 でコンパイルされるので、`application` も `domainTest` と同じ設定（`scalaOrganization := "ch.epfl.lara"`、`-experimental`、scala3-library の除外）を使う。cats-effect と fs2 が LARA 版でコンパイル・実行できるかをステップ 1 で最初に確かめる（R-10） |
| インフラ設計 | CI | `bouquet-scala.yml` に `application` のテストを足す。全構成の TLC は main への push だけ（Bolt 6 から変更なし）。検証報告書の要求 ID の行が `verification_requirements.md` と一致することを確かめる軽いチェックを足す案（任意） |

境界の考え方：`domain` は純粋なまま（`IO`・`Ref` を入れない）。`application` が `domain` に依存し、逆は無し。殻の関数は小さく、判断（業務ルール）は Decider にだけある状態を保ちます。

## 3. ステップ計画

人の確認が要るステップには **[確認]** を付けています。各ステップの完了時にチェックを付け、計画を変えるときは続ける前にもう一度承認を求めます。Bolt 3〜5 でテストより実装を先に書いた反省から、**テスト（性質）を先に書いて Red を確かめてから実装する**順を守ります。守れなかった場合は終了報告に書きます。

### Unit A：Event Store と楽観的排他（`application`、第 10 週）

#### ステップ 1：スパイク — LARA 版 Scala 上の cats-effect・fs2

- [x] `apps/bouquet/application`（新規モジュール）を `domainTest` と同じ設定で作り、cats-effect 3.6.0・fs2 3.11.0 で `IO` と `Ref` の最小例がコンパイル・実行できることを確かめる。依存の取得（このクラウド環境の Maven ミラー）も確かめる
- [x] 動かなければ代替（動いたので不要。ADR 0010）を ADR に書く（例：`application` だけ Scala 3.6.4 とし、`domain` の TASTy を読めるかを試す。読めないときは、`domain` の出力をソースとして共有する案）
- [x] **[確認]** ビルド構成（モジュール新設、cats-effect・fs2 の追加）を承認してもらう（外部ライブラリの導入は確認必須）

#### ステップ 2：機能設計 — ストリーム・結合方法・冪等性の確認

- [x] `docs/design/bouquet/event_sourcing.md` に、ストリームの切り方、バージョン、`EventStore` の trait、コマンドハンドラの流れ（PlantUML のシーケンス図）、冪等性、Read Model の対応表を書く
- [x] 届け日変更の結合方法 (a)(b)(c) を比べる（SPIN の `MODE=1` との対応、失敗時の補償の要否、テストのしやすさ）。ADR 0009 に推奨を書く
- [x] 仮定 A-36〜A-42（5 章）を一覧にして、回答を受ける（計画の承認時に暫定どおりで了承。2026-12-21）
- [x] **[確認]** 機能設計・ADR 0009・仮定への回答を承認してもらう

#### ステップ 3：Red — 楽観的排他の性質を先に書く（INV-10 の実装側）

- [x] `EventStore` の仕様を、実装より先にテストで書く：(1) 追記すると読み出しで同じ列が返る、(2) 期待バージョンが違えば `VersionConflict` で何も書かれない、(3) 同じ `commandId` の再送は `DuplicateCommand` で何も書かれない、(4) 異なるストリームは互いに影響しない
- [x] 並行の例示テスト：同じロットを `parSequence` で 2 つのコマンドが引き当てるとき、`InMemory` 実装で片方だけ成功する。**排他のない仮実装（読んで書くだけ）で二重引当が起きることを確かめる（Red）**。SPIN の反例（MODE=0）と同じ実行であることを、テストのコメントに書く
- [x] コンパイルエラー（まだ `EventStore` が無い）と、仮実装での失敗を区別して記録する（Red 1：`StoredEvent` が無いコンパイルエラー、Red 2：期待バージョンを見ない `NaiveStore` で 2 つの受注がどちらも成功し、StockAllocated が 2 つ決まった）

#### ステップ 4：Green — 楽観的排他つきの Event Store

- [x] `InMemoryEventStore`（`Ref` の `modify` で、検査と追記を 1 回の更新にする）を実装し、ステップ 3 のテストを通す
- [x] コマンドハンドラ（読む → `decide` → 追記 → 競合なら再試行）を実装する。再試行の上限と、上限を超えたときのエラーを決める（A-40）
- [x] 通ったことを疑う：検査を外す変異（`expected` を無視）でステップ 3 のテストが落ちることを確かめる（6 件落ちた。`stockEnough` を常に `true` にする変異は INV-11 の結合テストが落ちた）

#### ステップ 5：Read Model と復元（INV-13）

- [x] 性質テストを先に書く（Red）：任意の有効なコマンド列から作ったイベント列を、(a) 状態に畳み込む、(b) ストアに追記して読み出して畳み込む、(c) 途中で分けて 2 回畳み込む、の結果が同じ。在庫推移（`projectedStock`）も同じ
- [x] `OrderView`・`StockView` の純粋な畳み込みを実装し、`fs2.Stream` で購読して更新する殻を足す（Part IV・V の `Stream`）
- [x] **[確認]** 第 10 週の成果物（ストア、排他のテスト、Read Model、INV-13）をレビューしてもらう（進捗チェックリストの第 10 週）

### Unit B：結合・並行・拡張（第 11 週）

#### ステップ 6：届け日変更の結合と出庫の反映

- [x] **先に結合テストを書く（Red）**：出荷済の受注の届け日変更は `AlreadyShipped`、変更後の出荷日に足りなければ `InsufficientStock`、足りるなら `DeliveryDateChanged`（INV-08・11）。判定と確定の間に別の引当が入ったら `VersionConflict` になること（ステップ 3 の再現）
- [x] ADR 0009 で決めた方法で、在庫の判定から `stockEnough` を導出して `decide` に渡す結合を実装する
- [x] `domain` に `StockConsumed`（出庫）を足し、INV-07 を「出庫後は総量が出庫分だけ減る」に言い換えて Stainless で証明する。終わらなければ補題に分け、5 分で打ち切って再挑戦は 1 回（ADR 0004 の流れ）。`domain` の変更が `application` に及ぼす影響を CI で確かめる
- [x] 届け日変更の回数の上限（A-35）と、変更後の出荷日が現在日以降（A-30）を `application` の入力検査として入れる。上限の回数は暫定 1 回（TLA+ の構成と同じ）。回答を A-35 の確認にまとめる

#### ステップ 7：コマンドの再送（INV-14）と TLA+ の小構成

- [x] TLA+：`Bouquet.tla` に `Resend`（直前のコマンドを再送する）を足した構成で、`Ship`・`ChangeDate` の二重処理が起きないことを、まず**冪等性の仕組みを外した版で反例を出して（Red）**から、`commandId` の記録を入れて通す（Green）。範囲（単品 1・受注 2・日数 4）を記録する
- [x] Scala：同じ `commandId` のコマンドを任意の回数・順序で再送しても、イベント列が 1 回分だけであることを ScalaCheck で確かめる
- [x] 範囲外（再送の間に別のコマンドが入る順序の全探索は TLA+ の範囲のみ）を未検証範囲に書く

#### ステップ 8：並行・Resource・失敗の注入（第 11 週の拡張）

- [x] `Resource` で Event Store とバックグラウンドの購読（Read Model の更新）を管理し、終了時に確実に止まることをテストする（Part VI）
- [x] `EventStore` のスタブ（追記の失敗・遅延・競合を注入）で、殻が二重にイベントを作らない・失敗を握りつぶさないことを確かめる
- [x] `parSequence` で多数のコマンドを同時に流す負荷の小さい例示（受注 10・ロット 3）で、INV-01（負にならない）と総量の保存（INV-07 の言い換え）が崩れないこと
- [x] **見送り**：API・DB の試作（http4s・Doobie・PostgreSQL）は、**ステップ 5 のレビュー時点の進み具合で着手を決める**（拡張目標、R-01・R-06）。着手するなら、`DoobieEventStore` を `EventStore` の別実装として足し、Docker Compose の PostgreSQL に対して同じ仕様テスト（ステップ 3）を流す。確認ゲートは外部ライブラリ（http4s・Doobie・PostgreSQL の JDBC ドライバ）の導入と、DB スキーマ（イベントテーブル）の承認
- [x] **[確認]** 第 11 週の成果物をレビューしてもらう（進捗チェックリストの第 11 週）。API・DB に着手するかを、ここで決める

### Unit C：CI・検証報告書・ふりかえり（第 12 週）

#### ステップ 9：CI の整備

- [x] `bouquet-scala.yml` に `application` のテストを足す。並行テストが CI で不安定にならないか（繰り返し 20 回）を確かめる
- [x] `bouquet-verification.yml`（TLC・SPIN）と合わせ、PR と main でどのジョブが動くかを `docs/design/bouquet/verification_models.md` に書く。実行時間（TLC 全構成 約 9.5 分）を踏まえ、構成ごとの並列実行を試す（Bolt 6 のふりかえりの宿題）
- [x] **[確認]** CI の変更（`.github/workflows`）を承認してもらう

#### ステップ 10：検証報告書

- [x] `docs/development/bouquet/verification_report.md`（新規）を、計画 12 章のテンプレートで書く。要求 ID（INV-01〜15・L-01・L-02）ごとに、対象・前提・ツールとバージョン・結果・証跡または反例・未検証範囲を書く。`verification_requirements.md` の行と一致させる
- [x] 「保証されること」と「保証されないこと」を分けて書く：Stainless は `domain` の純粋な関数の範囲、TLA+ は単品 1・受注 3・ロット 3・日数 4、SPIN はロット 2・受注 2、ScalaCheck は生成した範囲、殻（`application`）は例示と並行テストのみ。未確定事項 3・5・9 の決定と、それが前提の性質（L-01 など）を書く
- [x] 反例の一覧（C-01〜C-05 など）を、「どの前提が足りなかったか」と「どう直したか」の表にする
- [x] 学習記録 `docs/journal/bouquet/` に第 10〜12 週分を書く（Event Sourcing、楽観的排他と SPIN の対応、Ref・Fiber、検証の範囲を言葉にすること）

#### ステップ 11：持ち越しの片づけと同期

- [x] **要件定義への反映（Bolt 6 からの持ち越し）**：case-study-bouquet-ai-dlc の `docs/requirements/bouquet/requirements_definition.md`（未確定事項）に、未確定事項 3・5・9 の決定（ADR 0007）と、未確定事項 4 への追記（A-35：届け日変更の回数の上限、A-30：変更後の出荷日は現在日以降）を反映する。5 章の A-43 のとおり、**別リポジトリへの変更なので、このステップで改めて承認を受けて**から、別の PR として出す
- [x] `docs/design/bouquet/unit_*_domain_model.md`・`verification_requirements.md`・`index.md`・学習・開発計画（進捗チェックリスト・完了条件・12 章）を更新する
- [x] 計画 11 章の完了条件（`aidlc/` の知識の同期を含む）を 1 つずつ確かめ、満たせないものは理由と残りを終了報告に書く（`aidlc/` の知識の同期は持ち越し。終了報告に記載）

#### ステップ 12：承認ゲートと終了報告

- [x] **[確認]** レビュー：(1) 楽観的排他が SPIN の二重引当をどう防ぐか、バージョン競合のときに何が起きるかを自分の言葉で説明できるか、(2) 冪等性がないと再送で何が壊れるか（TLA+ の反例）、(3) 検証報告書を見て、何が保証され、何が保証されないかを言えるか（R-08）。記録は `docs/review/bouquet/bolt_7_gate_review.md`
- [x] Bolt 7 の終了報告（ふりかえりを含む）と、12 週間全体のふりかえり（仮説の答えを Bolt 1〜7 通して）を書く

遅れた場合の削り方：第 10 週の終わりに進み具合を確かめ、遅れていれば、(1) ステップ 8 の API・DB の試作を削る（拡張目標。R-01・R-06）、(2) ステップ 6 の `StockConsumed` の Stainless 証明を ScalaCheck のみにする、(3) ステップ 7 の TLA+ の小構成を削り、ScalaCheck のみにして未検証範囲に書く、(4) ステップ 8 の `Resource`・購読の管理を最小にする。これらは再承認が要る計画変更には当たりません。楽観的排他（ステップ 3〜4）、INV-13、検証報告書は削りません。

## 4. 新しく作るもの（Plan Approval の対象）

| 種類 | 対象 |
| :--- | :--- |
| 新規ファイル・ディレクトリ | `apps/bouquet/application/`（`EventStore`・`InMemoryEventStore`・コマンドハンドラ・Read Model。対応する `src/test`）、ADR 0009（結合方法）・ADR 0010（`application` のビルド構成。ステップ 1 の結果次第）、`docs/design/bouquet/event_sourcing.md`、`docs/development/bouquet/verification_report.md`、レビュー記録、終了報告、`apps/bouquet/verification/tla/` の再送構成 |
| 外部ライブラリ・ツール（確認必須） | **cats-effect 3.6.0・fs2 3.11.0**（`application` のみ。grokkingfp-excersice と同じ版）。拡張目標に進むとき：http4s・Doobie・PostgreSQL の JDBC ドライバ（別途承認） |
| 既存ファイルの変更 | `apps/bouquet/build.sbt`（`application` モジュールの追加）、`Stock`・`InventoryDecider`（`StockConsumed`）、`verification_requirements.md`、`unit_*_domain_model.md`、`index.md`、`learning_development_plan.md`（進捗・完了条件・12 章）、`.github/workflows/bouquet-scala.yml` |
| CI・環境（確認必須） | ワークフローの変更（ステップ 9 で承認）。拡張目標に進むときは Docker Compose の PostgreSQL |
| データベース（確認必須） | 拡張目標に進むときだけ、イベントテーブルのスキーマ |
| 別リポジトリへの変更（確認必須） | case-study-bouquet-ai-dlc の要件定義への追記（ステップ 11 で承認を受けてから別 PR で出す） |
| 作らないもの | 認証・認可、通知、スナップショット、イベントのバージョン移行、本番相当の永続化の運用 |

## 5. 仮定と未確定事項

要件定義に根拠が無いものは、仮定で埋めずにここに挙げます。**ステップ 2 の確認で回答をお願いします。** 計画の承認の時点では、暫定の扱いで進めてよいかだけ確認させてください。

| # | 仮定・問い | 暫定の扱い | 確かめるステップ |
| :--- | :--- | :--- | :--- |
| A-36 | 新しい Unit `unit-event-store`（Event Store と Read Model）を足し、`application` に置く。依存 DAG は `unit-event-store` → 各 Unit。`learning_development_plan.md` の Unit 分解を更新する | 足す | ステップ 2 |
| A-37 | ストリームの切り方：受注は 1 受注 1 ストリーム、在庫は全ロットで 1 ストリーム、発注は 1 本。在庫が 1 本なので、同じ在庫を触るコマンドはすべて競合しうる（粒度は粗いが、SPIN のモデルと同じ） | 在庫 1 本 | ステップ 2・4 |
| A-38 | 届け日変更の結合方法は (c)「2 つのストリームのバージョンをまとめて検査する追記」を推奨。(a)・(b) を比べて ADR 0009 で決める | (c) | ステップ 2・6 |
| A-39 | `commandId` はコマンドを送る側が付ける（UUID 相当）。再送されたコマンドは、最初の結果（成功なら同じイベント、拒否なら同じエラー）を返す。記録の保持期間は設けない | 付与は呼び出し側、期間なし | ステップ 7 |
| A-40 | 競合時の再試行は最大 3 回。超えたら `VersionConflict` を呼び出し側に返す（人や上位の仕組みが判断する） | 3 回 | ステップ 4 |
| A-41 | 時刻（現在日）は `Clock` の抽象として殻が持ち、`decide` には日付を値として渡す。`domain` は時刻を読まない（Bolt 1 から変わらない） | 値で渡す | ステップ 6 |
| A-42 | 第 11 週の API・DB は拡張目標。ステップ 5 のレビュー時点で、遅れていれば着手しない。着手する場合は DB スキーマと外部ライブラリを改めて承認してもらう | 着手は第 10 週末に判断 | ステップ 5・8 |
| A-43 | 要件定義（case-study-bouquet-ai-dlc）への追記は、決定の内容と ADR へのリンクだけを、未確定事項 3・5・9 の「決定」欄と未確定事項 4 の「追記」欄に書く。要件の本文（状態モデルなど）は変えない。変更は別 PR で出し、承認を受ける | ステップ 11 で承認後 | ステップ 11 |
| A-35・A-30（引き継ぎ） | 届け日変更の回数の上限（暫定 1 回）と、変更後の出荷日 ≥ 現在日。要件定義の未確定事項 4 への追記を A-43 の手順で依頼する。上限の値を人が決める | 暫定 1 回・現在日以降 | ステップ 6・11 |

## 6. リスク

| # | リスク | 対応 |
| :--- | :--- | :--- |
| R-10 | cats-effect・fs2 が LARA 版 Scala 3（Stainless 用）でコンパイル・実行できない | ステップ 1 で最初に確かめる。できなければ ADR 0010 に代替（`application` を別の Scala 版にする、`domain` をソース共有にする）を書き、承認を受ける |
| R-11 | 並行テストが不安定（実行順に依存して落ちる・通る） | 競合を起こす実行を、スタブで順序を固定して再現するテストと、`parSequence` の繰り返しテストに分ける。後者は CI で 20 回繰り返し、落ちたら原因を調べる前に再現手順を記録する |
| R-12 | 殻のテストが Decider の性質の再確認になり、結合の誤りを見つけない | 殻のテストは「バージョンの扱い」「判定結果の受け渡し」「再試行」だけを対象にし、業務ルールは Decider のテストに任せる。変異（`expected` を無視、`stockEnough` を常に `true`）で落ちることを確かめる |
| R-13 | 検証報告書が結果の羅列になり、未検証範囲が読み手に伝わらない | 「保証されること・されないこと」を要求 ID ごとに 1 文で書き、ゲートで自分の言葉で説明する（R-08） |
| R-01 | 学習範囲が広すぎる（Event Sourcing・CQRS・fs2・Ref・Resource・http4s・Doobie） | 優先順は楽観的排他 > INV-13 > INV-14 > 報告書 > Resource > API・DB。遅れの削り方に従う |
| R-08 | AI が書いた殻のコードやモデルを理解しないまま通す | ステップ 12 のゲートで、排他・冪等性・未検証範囲を説明できるまでマージしない |
| テスト・性質を先に書く順を守れない（Bolt 3〜5） | ステップ 3・5・6・7 は性質が先。守れなかった場合は終了報告に書く |

## 7. 追加の仮定（実装中に増えたもの）

| # | 仮定・問い | 暫定の扱い |
| :--- | :--- | :--- |
| A-44 | 届け日変更で、旧引当の解放を扱わない（domain に解放のイベントが無い）。変更後の引当を足すだけなので、在庫が足りない方向に倒れる。TLA+ の `ChangeDate`（旧引当を戻す）との差は、検証報告書の未検証範囲に書く | 解放しない |
| A-45 | 商品構成（`Composition`）は、呼び出し側が値として渡す（カタログの永続化は扱わない） | 値で渡す |
