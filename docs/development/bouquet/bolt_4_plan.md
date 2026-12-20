---
type: Plan
title: "Bolt 4 計画 - ロット単位の在庫と引当"
description: "unit-inventory のロット単位の在庫・引当・在庫推移を Decider と純粋関数で実装し、INV-01・06・07・12 を Stainless と ScalaCheck で確かめるまでのステップ計画。2026-12-20 に Plan Approval 済み（仮定 A-13〜A-19 は暫定のとおり）。"
tags: [plan, bolt, formal-methods, ai-dlc, inventory]
status: active
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T08:40:00Z }
sources:
  - resource: learning_development_plan.md
  - resource: bolt_2_report.md
  - resource: bolt_3_report.md
  - resource: ../../adr/bouquet/0001-scala-and-stainless-versions.md
  - resource: ../../adr/bouquet/0002-value-objects-and-either-in-stainless.md
  - resource: ../../adr/bouquet/0003-decider-shape-in-stainless.md
  - resource: https://github.com/k2works/case-study-bouquet-ai-dlc/blob/main/docs/requirements/bouquet/requirements_definition.md
  - resource: https://github.com/k2works/grokkingfp-excersice/tree/main/app/scala
---

# Bolt 4 計画 - ロット単位の在庫と引当

## 1. Bolt ゴール

`unit-inventory`（単品ごとのロット単位の在庫）を実装します。ロットは「入荷日と品質維持期限をもつ数量のまとまり」です。次の 3 つを作ります。

1. **ロットと在庫の型**：数量が負にならないロット（INV-01）
2. **引当**：出荷日に使えるロット（期限内）だけから、必要数量を引き当てる Decider（`decide`・`evolve`）。期限切れを使わない（INV-06）、引当の前後で総量が変わらない（INV-07）
3. **在庫推移の導出**：現在の在庫・入荷予定・出庫予定・廃棄予定から、任意の日の予定在庫を求める純粋関数（INV-12）。あわせて、同じ初期状態とイベント列から同じ状態を復元できること（INV-13 の在庫側の予行）

**確かめたい仮説**: ロット単位の在庫を、Stainless で扱える大きさに保てる。具体的には、(1) `List[Lot]` を再帰で走査する引当（`allocate`）の事後条件（総量保存・期限切れ不使用・非負）が、補題なし、または少数の補題で Valid になるか、(2) 「ロットが期限の昇順に並んでいる」を前提にするか、順序を仮定しない書き方にするかで、証明の重さがどう変わるか、(3) INV-12 のような「日付をまたぐ総和」の恒等式のうち、Stainless で証明できる範囲と、ScalaCheck に回す範囲の境目はどこか。

| 項目 | 内容 |
| :--- | :--- |
| 含める Unit | `unit-inventory`。依存先 `unit-product`（Bolt 2）は完了済み。`unit-order`（Bolt 3）は `Order` を直接参照せず、必要な値（単品・数量・出荷日）だけを受ける |
| 要求 ID | INV-01（ロットの在庫数量が負にならない）、INV-06（出荷日に品質維持期限を過ぎているロットを引き当てない）、INV-07（引当の前後で、単品ごとの在庫総量が変わらない）、INV-12（予定在庫の恒等式）。INV-13 は在庫側の予行だけ。出典は BR-06、情報モデル「在庫」、在庫推移の構成要素、BUC-06 |
| 週 | 第 5〜6 週（14h） |
| テスト戦略の水準 | Standard（例示テスト + 性質ベーステスト + 証明） |
| 完了条件 | 入荷（ロットの追加）と引当の `decide`・`evolve` が動き、INV-01・06・07 が Stainless で Valid になり、INV-12 が ScalaCheck で確かめられ（証明できた範囲は補題として記録し）、CI が緑になる |

### スコープ外

- 同じロットの二重引当（INV-10）。並行する受注と届け日変更の競合は Bolt 6 の SPIN・TLA+ で扱う。この Bolt の引当は、1 つの状態に対する順次の操作だけ
- 引当の取り消し・付け替え（届け日変更に伴う、INV-11）。Bolt 6（`unit-delivery-change`）
- 出荷による消費（在庫の状態「利用可能 → 使用済」、BUC-09）。Bolt 6（`unit-shipment`）。この Bolt の「引当済」は、消費の前の状態まで
- 発注・入荷の登録そのもの（`unit-purchase`、Bolt 5）。この Bolt では、入荷済のロットを在庫に加える `ReceiveLot` と、入荷予定を値として受ける在庫推移の入力だけを持つ。発注の状態や INV-04・05 は扱わない
- 受注の受付時に在庫が足りない場合の扱い（未確定事項 5）。`decide` は在庫不足を `Left(InsufficientStock)` で返すところまで。受け付けるか・発注で補うかの選択は、Bolt 6 の TLA+ で比べる
- 廃棄を実績として記録すること（未確定事項 10）、品質維持期限のアラート（未確定事項 1）。廃棄予定は期限から導出するだけ
- イベントストア・永続化・API（Bolt 7）。この Bolt の「履歴の再生」はテストと証明のための `foldLeft` だけ
- `application` モジュールと、`scala.util.Either`・標準 `List` との境界変換（Bolt 7 まで必要が出なければ作らない。必要かどうかはステップ 1 で決める）

## 2. 設計の要点（3.1〜3.4 の簡略版）

ステップ 2 の機能設計の確認で、この表の案を確定します。

| 段階 | 決めること | 案 |
| :--- | :--- | :--- |
| 機能設計 | 値と識別子 | `LotId`（`BigInt` の識別子）。`ItemId`・`Quantity` は Bolt 2、`Day` は Bolt 1 のものを使う。「品質維持期限」は `Day`（入荷日 + 品質維持日数。計算は `Lot` を作る側が行い、`ShelfLifeDays` は `ReceiveLot` を作るときに使う） |
| 機能設計 | ロット | `Lot(id, item, available, reserved, arrivedOn, expiresOn)`。`available`・`reserved` は 0 以上の `BigInt`（`Quantity` は正なので使えない）。`require(available >= 0 && reserved >= 0 && arrivedOn <= expiresOn)` で INV-01 を型の不変条件にする。ロットの総量は `available + reserved`（INV-07 の対象） |
| 機能設計 | 引当済の持ち方 | **案 A（本命）**: ロットに `available` と `reserved` を持たせ、引当は `available` から `reserved` への移動にする（INV-07 が自然に書ける）。**案 B**: ロットから差し引き、引当は別の引当イベントの集合として持つ。ステップ 1 のスパイクで比べる |
| 機能設計 | 使えるロット | `usableOn(lot, shipDate) = lot.arrivedOn <= shipDate && shipDate <= lot.expiresOn`（INV-06。境界は A-13）。入荷予定のロットは含めない（A-17） |
| 機能設計 | 在庫（状態） | `Stock(lots: List[Lot])`。単品ごとに 1 つの `Stock` を持つ（`ItemId` 単位の集約）。複数の単品をまたぐ引当は、商品構成の行ごとに `Stock` を引く（ステップ 9） |
| 機能設計 | コマンド | `ReceiveLot(lot)`、`Allocate(orderId, shipDate, quantity)` |
| 機能設計 | イベント | `LotReceived(lot)`、`StockAllocated(orderId, shipDate, picks)`。`picks` は `List[Pick(lotId, quantity)]`（どのロットから何個引き当てたか） |
| 機能設計 | エラー | `sealed trait InventoryError`：`DuplicateLot(lotId)`、`InsufficientStock(orderId, shipDate, short)`（`short` は不足数量） |
| 機能設計 | Decider | 具象の `object InventoryDecider`（ADR 0003 のとおり、trait にしない）。`decide(stock, command): Either[InventoryError, List[InventoryEvent]]`、`evolve(stock, event): Stock`。`evolve` の適用条件（`canApply`）を事後条件の `applicable` に置く（Bolt 3 の形を継続） |
| 機能設計 | 引当の方針 | 期限の近い（昇順で早い）ロットから使う（FEFO。A-15）。全量を引けないときは何も引かない（全か無か、A-16） |
| 機能設計 | 在庫推移 | `projectedStock(stock, incoming, outgoing, day): BigInt`。`incoming`（入荷予定：日と数量の列）と `outgoing`（出庫予定：出荷日と数量の列）は値として受ける。廃棄予定は `Stock` の期限から導出する。部品ごとに関数に分け（`currentStock`・`plannedIn`・`plannedOut`・`plannedExpiry`）、恒等式は部品の定義から導く |
| 機能設計 | 履歴の再生 | `replay(stock, events): Stock`（`evolve` の左畳み込み）。証明とテストのためだけに置く |
| NFR | 検証の時間 | CI 全体で 5 分以内を継続。`List[Lot]` の再帰と総和の補題で `--timeout=30` を超えたら補題に分ける |
| インフラ設計 | CI | 既存の `bouquet-scala.yml` をそのまま使う。変更しない |

境界の考え方（Bolt 2・3 の継続）: 外部入力は `from` で値オブジェクトにしてから `ReceiveLot`・`Allocate` に入れる。`decide` の中では、値はすでに正しい前提とし、状態に対するコマンドの可否（重複・不足）だけを `Either` で返す。

## 3. ステップ計画（`unit-inventory`）

人の確認が要るステップには **[確認]** を付けています。各ステップの完了時にチェックを付け、計画を変えるときは続ける前にもう一度承認を求めます。第 5 週はステップ 1〜6、第 6 週はステップ 7〜13 を目安にします。順序は Bolt 3 の反省（実装より先に事後条件・補題を書く）に合わせ、Red を型・事後条件で先に作ります。

### ステップ 1：スパイク — ロット在庫を Stainless でどう書くか

- [x] `Lot` の `require`（INV-01）と、`List[Lot]` を再帰で走査する最小の `allocate` を書き、`sbt compile` で Stainless が通るか確かめる
- [x] 引当済の持ち方（案 A：ロットに `available`・`reserved`、案 B：差し引き + 引当イベント）を、INV-07 の事後条件の書きやすさと証明の重さで比べる
- [x] ロットの並びの扱いを比べる：(a) 期限の昇順を前提条件にする、(b) 順序を仮定せず、引当の中で期限の早いものを選ぶ。証明が通るか、補題がいくつ要るかを記録する
- [x] 総量の関数（`totalOf(lots)`、`usableTotal(lots, day)`）の再帰が `decreases` なしで通るか確かめる
- [x] `application` モジュールが Bolt 4 で必要か判断する（Bolt 3 の申し送り：Bolt 7 まで必要が出なければ作らない）
- [ ] **[確認]** 結果を ADR `docs/adr/bouquet/0004-lot-inventory-in-stainless.md` に書き、承認を受ける

### ステップ 2：機能設計 — ドメインモデルと仮定の確認

- [x] `docs/design/bouquet/unit_inventory_domain_model.md` に、要件定義の用語（在庫・ロット・入荷日・品質維持期限・引当・在庫推移）と型の対応表、在庫の状態遷移（ここでは「利用可能 → 引当済」まで。使用済・廃棄対象との対応）、Decider の型を書く
- [x] 仮定 A-13〜A-19（5 章）を一覧にして、回答を受ける
- [ ] **[確認]** 機能設計と仮定への回答を承認してもらう（ここでコードを書き始める）

### ステップ 3：Red — INV-01・06・07 の事後条件を先に書く

- [x] `allocate` の事後条件を先に書く（実装は仮実装でよい）：
  - 引当後のすべてのロットで `available >= 0`・`reserved >= 0`（INV-01）
  - 引当後の総量（`available + reserved` の総和）が引当前と等しい（INV-07）
  - 期限切れ・入荷前のロットの `reserved` が増えていない（INV-06）
  - 引き当てた合計が、要求した数量に等しい（引当の正しさ）
- [x] 仮実装（引当済を増やさない）で、Stainless が INVALID と反例を返すことを確かめた（Red）。反例は検証一覧に記録した

### ステップ 4：Green — 引当の実装と証明

- [x] `allocate` を実装し、ステップ 3 の事後条件を Valid にする。通らないときは補題（`totalOf` の保存、`usableTotal` の単調性など）に分ける
- [x] 型で守れる性質（`Lot` の `require`）を事後条件に重ねて書かない（Bolt 2 の「次に変える」を継続）

### ステップ 5：Red — 例示テスト（引当と入荷）

- [x] `AllocateSpec`（入荷も含む）：Given/When/Then の形で書いた（実装を先に書いたので、コンパイルが通らない Red は確かめていない。変異（FEFO の並びを逆にする）でテストが落ちることを確かめた）
  - 引当：期限内の 2 つのロットから、期限の早い方を先に使う（FEFO）
  - 引当：期限切れのロットは使わない。出荷日が期限と同じ日のロットは使える（A-13 の境界）
  - 引当：不足するときは `Left(InsufficientStock)` で、何も引かない（A-16）
  - 引当：入荷日が出荷日より後のロットは使わない（A-17）
  - 入荷：`ReceiveLot` で `LotReceived`。同じ `LotId` を 2 回入荷すると `Left(DuplicateLot)`
  - `evolve`：`LotReceived` でロットが増え、`StockAllocated` で `available` が `reserved` に移る
- [x] テスト名に INV-01・06・07 を入れる

### ステップ 6：Green — Decider の実装

- [x] `InventoryDecider.decide`・`evolve` を実装し、ステップ 5 のテストを緑にする
- [x] `decide` の事後条件（`Right` なら `StockAllocated` 1 つで、`picks` の合計が要求数量に等しい）を `allocateDecision` として証明した。`evolve` の事前条件は置かず、全域関数にした（ADR 0004 の「実装での変更」）
- [x] 第 5 週の区切り：学習記録の下書き（ScalaCheck の入門と、ロットの設計）を書き、進み具合を確かめる。遅れていればステップ 9（複数単品の引当）を削る

### ステップ 7：Red — 在庫推移の性質テスト（INV-12）

- [x] ScalaCheck の `Gen` を、`Lot` の `require` を満たす値だけから作る（不正な値を直接生成しない）。`Lot` の列・入荷予定の列・出庫予定の列・日付の `Gen` と、`Shrink` の方針を決める
- [x] 性質（INV-12）：任意の日 d について `projectedStock(d) == currentStock + plannedIn(d) - plannedOut(d) - plannedExpiry(d)`。右辺の部品は別の実装（日ごとの畳み込み）で求め、同じ関数を二重に呼ぶだけの恒等式にしない
- [x] `projectedStock` が未実装で、性質テストが失敗する（Red）ことを確かめる。シュリンクで最小の反例が見えるか確認する

### ステップ 8：Green — 在庫推移の導出と恒等式

- [x] `projectedStock` と部品の関数を実装し、ステップ 7 の性質を緑にする
- [x] 総和が日をまたいで保存される性質（廃棄予定は期限の翌日に減る、入荷予定は入荷日に増える）を、小さな補題として Stainless で証明を試みる。通れば Valid を、通らなければ範囲を記録し ScalaCheck に回す（仮説 3 の答えの材料）
- [x] 予定在庫が負になりうる場合の扱いを決める（A-19。負になった日は在庫不足の知らせとして使うので、事後条件で非負を要求しない）

### ステップ 9：複数単品の引当（任意。**削った**）

> 実施しなかった。受注との連携を Bolt 6 で決めるまで、複数単品をまたぐ引当の形は決められない。`Composition.requiredItems` の各行を単品ごとの `Stock` に引く関数は、Bolt 6 で扱う。

- [-] 商品構成の行ごと（`Composition.requiredItems` の結果）に `Stock` を引き当てる関数 `allocateAll` を書く。1 行でも不足なら全体を拒否する（全か無か、A-16 を受注の単位に広げる）
- [-] Stainless で「成功したとき、すべての行の引当が満たされ、各 `Stock` が INV-07 を保つ」ことを試す。重ければ ScalaCheck に回す
- [-] 受注との連携（`OrderPlaced` → `Allocate` の呼び出し）は **ここでは作らない**。Bolt 3 の申し送りどおり、連携は Bolt 6 で決める。この Bolt では、受け取る値（単品・数量・出荷日）の型だけを確定する

### ステップ 10：履歴全体の性質 — 再生と総量保存

- [x] `replay` を書き、引当だけの履歴の総量保存（INV-07）を Stainless で証明した。`decide` の結果を `evolve` した状態が `allocate` の返すロットと一致する補題は、終わらず打ち切り、ステップ 11 の性質テストに回した
- [x] 時間を取りすぎたら、証明は 1 手分にとどめ、履歴全体はテストに回す（打ち切ったのは上の一致の補題だけで、再承認が要る計画変更には当たらない）

### ステップ 11：性質ベーステスト

- [x] 性質（INV-01）：任意のコマンド列（`ReceiveLot`・`Allocate` の組合せ）を順に適用したとき、すべてのロットで `available >= 0`・`reserved >= 0`
- [x] 性質（INV-06）：`StockAllocated` の `picks` が指すロットは、すべて出荷日に使えるロット
- [x] 性質（INV-07）：任意のコマンド列の適用後、総量 = 入荷した数量の合計（`ReceiveLot` した分だけが増え、引当では増減しない）
- [x] 性質（INV-13 の予行）：同じ初期状態とイベント列から `replay` した状態は、何度やっても同じ
- [x] 生成するコマンド列の長さ（例：0〜10 個）・ロット数・数量の範囲を未検証範囲として記録する。ここで見つけた反例があれば、テストケースとして残す（R-05）

### ステップ 12：Refactor とフォーマット

- [x] ADT・`decide`・`evolve`・引当の重複を整理する。型の区別（`LotId` と `ItemId` の取り違えの防止）を優先し、共通化は型の区別が保てる場合だけにする
- [x] `sbt scalafmtAll` を当て、`scalafmtCheckAll` が通ることを確かめる（構造変更として別コミット）

### ステップ 13：ドキュメントの同期

- [x] `docs/design/bouquet/verification_requirements.md`：INV-01・06・07・12・13（在庫側の予行）の行を追加する（検証対象・前提・結果・反例・未検証範囲）
- [x] `docs/design/bouquet/unit_inventory_domain_model.md` を、実装に合わせて確定する
- [x] 学習記録 `docs/journal/bouquet/` に第 5・6 週分を書く（ScalaCheck の Generator・Shrinking、Stainless の補題と再帰）
- [x] `docs/development/bouquet/index.md` の Bolt 4 の行を更新する
- [x] 学習・開発計画の 7 章（最初の実装：ロットの引当）を、実装との差（`reserved` を持つ、`expiresOn` の境界、Decider の形）に合わせて更新する

### ステップ 14：承認ゲートと終了報告

- [ ] **[確認]** レビュー：`allocate` の事後条件が何を保証するか（総量保存・期限切れ不使用・非負）と、型の不変条件との分担、INV-12 のうち Stainless が保証する範囲と ScalaCheck の生成範囲、並行する引当（INV-10、Bolt 6 に残す）を、自分の言葉で説明できるか（R-08）。記録は `docs/review/bouquet/bolt_4_gate_review.md`
- [x] Bolt 4 の終了報告（下書き。ゲート承認後に確定）（ふりかえりを含む）を書き、仮説の答えと Bolt 5 への申し送り（入荷予定の受け渡し、`ReceiveLot` との接続）を決める
- [ ] 学習・開発計画の進捗チェックリスト「第 5 週」「第 6 週」にチェックを付ける（ゲート承認後）

## 4. 新しく作るもの（Plan Approval の対象）

| 種類 | 対象 |
| :--- | :--- |
| 新規ファイル・ディレクトリ | `apps/bouquet/domain/src/main/scala/bouquet/inventory/` にロット・在庫・Decider・在庫推移、`domain-test` の対応するテスト（例示と性質）、ADR 0004、`unit_inventory_domain_model.md`、レビュー記録、終了報告 |
| 外部ライブラリ・ツール | なし（ScalaCheck は Bolt 2 から `scalatestplus-scalacheck` で導入済み。新しい依存は入れない） |
| 既存ファイルの変更 | `index.md`、`verification_requirements.md`、`learning_development_plan.md`（7 章とチェックリスト）。`product`・`order` のコードは原則変更しない |
| 作らないもの | `application` モジュール、`unit-order` との連携コード、発注・入荷の登録（Bolt 5・6・7） |

## 5. 仮定と未確定事項

要件定義に根拠が無いものは、仮定で埋めずにここに挙げます。**ステップ 2 の確認で回答をお願いします。** 計画の承認の時点では、暫定の扱いで進めてよいかだけ確認させてください。

| # | 仮定・問い | 暫定の扱い | 確かめるステップ |
| :--- | :--- | :--- | :--- |
| A-13 | 品質維持期限の境界。BR-06「入荷から品質維持日数を超えると廃棄対象」は、入荷日 + 品質維持日数 の日まで使える（含む）と読む | `expiresOn = arrivedOn + shelfLife`。`shipDate <= expiresOn` なら使える。出荷日が期限と同じ日は使える | ステップ 2・5 |
| A-14 | 在庫は単品ごと・ロットごとに持つ。同じ単品の別入荷は別ロット（情報モデル「在庫」の属性は 単品・入荷日・品質維持期限・数量）。ロットに識別子（`LotId`）を持たせる（要件定義の情報モデルには無い） | `LotId` を持たせる。要件定義への反映を依頼する候補 | ステップ 2 |
| A-15 | 引当の順序。要件定義に引当の方針は無い。廃棄ロスを減らす目的（ビジネス目標 1）から、期限の早いロットを先に使う（FEFO） | FEFO。決めなくても INV-06・07 は成り立つので、方針は設計の選択として ADR に書く | ステップ 1・2 |
| A-16 | 在庫不足のとき、一部だけ引き当てない（全か無か）。要件定義に根拠なし。未確定事項 5 は「受付時に足りない場合」の扱いなので、`decide` は `Left(InsufficientStock)` を返すだけにして、受付の可否は決めない | 全か無か。不足数量を返す | ステップ 2・5 |
| A-17 | 入荷予定（まだ入荷していない発注）は引き当てない。引当に使えるのは入荷済のロット（`arrivedOn <= shipDate`）だけ。入荷予定は在庫推移の表示にだけ使う | 引き当てない | ステップ 2・5 |
| A-18 | 廃棄を実績として記録しない（未確定事項 10）。「廃棄予定」は期限から導出する値で、在庫の状態として持たない | 状態に「廃棄対象」を持たない。期限切れのロットは `Stock` に残り、使えないだけ | ステップ 2 |
| A-19 | 予定在庫が負になりうる（受注が入荷予定を超えて出庫予定になる）。仕入スタッフが負の日を見て発注するので、非負は要求しない。INV-01 は現在の在庫（ロット）にだけ課す | 予定在庫は非負を要求しない | ステップ 8 |
| A-20 | 在庫推移の出庫予定には、引当済の受注も含める（引当済は物理的な在庫に残っているので、出荷までは出庫予定として引く）。廃棄予定は `available` だけで、引当済は含めない（出荷で使うため）。要件定義に根拠が無く、実装（ステップ 7）で置いた暫定 | 上のとおり | ステップ 7 |

## 6. リスク

| リスク | 対応 |
| :--- | :--- |
| `List[Lot]` の再帰と総和の補題が重く、Stainless が Unknown・タイムアウトになる（R-03） | ステップ 1 のスパイクで先に確かめる。補題に分ける、ロットを少数に限る抽象に切り替える、が最後の手段。結果は ADR 0004 と検証一覧に記録する |
| 「期限の昇順」を前提にすると、引当・入荷のたびに順序の保存を証明する必要が出て重くなる | ステップ 1 で (a) と (b) を比べる。(b)（順序を仮定しない）を本命にし、FEFO は事後条件ではなく設計の方針（テストで確かめる性質）にとどめる案も持つ |
| INV-12 の恒等式が、実装と同じ式を書くだけで意味のない確認になる | 部品を別の実装（日ごとの畳み込み）で求めて突き合わせる。ステップ 7 の Red で、わざと壊した実装で失敗することを確かめる |
| ScalaCheck の `Gen` が偏り、期限や入荷日の境界を踏まない | 境界値（出荷日 = 期限、期限 = 入荷日）を `Gen` に明示的に混ぜる。生成範囲を未検証範囲に記録する（R-05） |
| 要件定義に無い仮定（A-13〜A-19）で設計が止まる、または後で覆る | 暫定の扱いで進め、覆ったときの影響範囲を ADR または終了報告に書く（R-07） |
| 14h の Bolt に対してステップが多い | 第 5 週の終わり（ステップ 6）で進み具合を確かめる。遅れたらステップ 9（複数単品の引当）を削り、ステップ 10 は 1 手分にとどめる |
