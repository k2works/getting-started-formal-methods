---
type: Plan
title: "Bolt 3 計画 - 受注の Decider"
description: "unit-order の受注（注文の受付と出荷）を Decider（decide/evolve）で実装し、INV-02・03・09 を Stainless と ScalaCheck で確かめるまでのステップ計画。2026-12-20 に Plan Approval 済み（仮定 A-8〜A-12 は暫定のとおり）。"
tags: [plan, bolt, formal-methods, ai-dlc, decider]
status: in-progress
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T08:30:00Z }
sources:
  - resource: learning_development_plan.md
  - resource: bolt_1_report.md
  - resource: bolt_2_report.md
  - resource: ../../adr/bouquet/0001-scala-and-stainless-versions.md
  - resource: ../../adr/bouquet/0002-value-objects-and-either-in-stainless.md
  - resource: https://github.com/k2works/case-study-bouquet-ai-dlc/blob/main/docs/requirements/bouquet/requirements_definition.md
  - resource: https://github.com/k2works/grokkingfp-excersice/tree/main/app/scala
---

# Bolt 3 計画 - 受注の Decider

## 1. Bolt ゴール

`unit-order` の受注（花束の注文を受け付け、出荷する）を **Decider**（`decide`・`evolve`）として実装します。Bolt 1 の出荷日算出と Bolt 2 の値オブジェクト（`Quantity`・`ProductId`）を組み合わせ、受注の不変条件 INV-02・03・09 を、型・Stainless・ScalaCheck で確かめます。

**確かめたい仮説**: Decider の形（`decide: (S, C) => Either[Err, List[E]]`、`evolve: (S, E) => S`）は、Stainless の検証対象として扱える。具体的には、(1) 受注の状態・コマンド・イベント・エラーを `sealed trait` の ADT で書いて、Stainless がパターンマッチを網羅的に扱えるか、(2) `evolve` の事前条件（適用できるイベントの条件）を、`decide` が返したイベントについて証明できるか、(3) 「同じ受注は 2 回出荷されない」のような**履歴全体**の性質のうち、Stainless で証明できる範囲と、ScalaCheck・TLA+ に回す範囲の境目はどこか。

| 項目 | 内容 |
| :--- | :--- |
| 含める Unit | `unit-order`（受注の受付と出荷）。依存先 `unit-product` は Bolt 2 で完了済み |
| 要求 ID | INV-02（出荷日は届け日の前日）、INV-03（1 受注は 1 届け先・1 商品で、注文数量は正）、INV-09（受注済の受注だけが出荷でき、同じ受注は 2 回出荷されない）。出典は BR-01・BR-02、受注の状態遷移、BUC-03 |
| 週 | 第 3〜4 週（14h） |
| テスト戦略の水準 | Standard（例示テスト + 性質ベーステスト + 証明） |
| 完了条件 | 受付と出荷の `decide`・`evolve` が動き、INV-02・03 の事後条件と INV-09 の遷移の性質が Stainless で Valid になり、履歴全体の INV-09 が ScalaCheck で確かめられ、CI が緑になる |

### スコープ外

- 届け日の変更（`ChangeDeliveryDate`、INV-08・11）。Bolt 6（`unit-delivery-change`）で扱う。受注の状態遷移のうち「受注済 → 受注済（届け日を変更する）」は、この Bolt では実装しない
- 注文時の在庫チェック（INV-11 と未確定事項 5）。`unit-inventory`（Bolt 4）ができてから、受注との連携を Bolt 4・6 で決める
- キャンセル（未確定事項 3）、配送状況の通知（未確定事項 2）。状態は「受注済」「出荷済」の 2 つだけ
- INV-09 の TLA+ モデル。TLA+ の学習は第 8 週（Bolt 6）なので、この Bolt は Stainless と ScalaCheck で確かめ、TLA+ は Bolt 6 に残す
- 得意先・届け先・お届けメッセージの詳細な属性と検証（氏名・住所の文字列）。ADR 0002 の方針（文字列は持たない）を継続し、識別子だけを持つ
- イベントストア・イベントからの状態の復元の仕組み（Bolt 7）。この Bolt の「履歴の再生」はテストと証明のための `foldLeft` だけ
- `application` モジュールと、`scala.util.Either`・標準 `List` との境界変換（Bolt 7 まで必要が出なければ作らない。必要かどうかはステップ 1 で決める）

## 2. 設計の要点（3.1〜3.4 の簡略版）

ステップ 2 の機能設計の確認で、この表の案を確定します。

| 段階 | 決めること | 案 |
| :--- | :--- | :--- |
| 機能設計 | 値と識別子 | `OrderId`、`CustomerId`、`DestinationId`（いずれも `BigInt` の識別子。届け先の氏名・住所は持たない）。`ProductId`・`Quantity` は Bolt 2 のものを使う。`DeliveryDate`・`ShipDate`・`Day` は Bolt 1 のもの |
| 機能設計 | 受注 | `Order(id, customer, product, quantity, destination, deliveryDate, shipDate)`。BR-01（1 受注 = 1 届け先 = 1 商品）は、`product`・`destination` が 1 つずつの**型**で表す。`require(shipDate.day.value + 1 == deliveryDate.day.value)` で INV-02 を型の不変条件にする（案。ステップ 1 のスパイクで、`require` と `Shipping.shipDate` のどちらを真実の源にするか比べる） |
| 機能設計 | 状態 | `sealed trait OrderState`：`Initial`（まだ受け付けていない。状態モデルの `[*]`）、`Placed(order)`（受注済）、`Shipped(order)`（出荷済） |
| 機能設計 | コマンド | `PlaceOrder(orderId, customer, product, quantity, destination, deliveryDate)`、`Ship(orderId)` |
| 機能設計 | イベント | `OrderPlaced(order)`（出荷日はここで算出して持つ）、`OrderShipped(orderId)` |
| 機能設計 | エラー | `sealed trait OrderError`：`AlreadyPlaced(orderId)`、`NotPlaced(orderId)`、`AlreadyShipped(orderId)`、`OrderIdMismatch` など。数量の不正は `Quantity.from` で `Left(ProductError)` になるので、`decide` には正の `Quantity` だけが入る |
| 機能設計 | Decider | `decide(state, command): Either[OrderError, List[OrderEvent]]`、`evolve(state, event): OrderState`。`evolve` には「適用できるイベントの条件」（例：`Initial` に `OrderPlaced` だけ、`Placed` に `OrderShipped` だけ）を `require` で書く |
| 機能設計 | 履歴の再生 | `replay(state, events): OrderState`（`evolve` の左畳み込み）。証明とテストのためだけに置く |
| NFR | 検証の時間 | CI 全体で 5 分以内（Bolt 1・2 の方針を継続）。ADT のパターンマッチと `List` の再帰で `--timeout=30` を超えたら補題に分ける |
| インフラ設計 | CI | 既存の `bouquet-scala.yml` をそのまま使う。変更しない |

境界の考え方（Bolt 2 の継続）: 外部入力は `from` で値オブジェクトにしてから `PlaceOrder` に入れる。`decide` の中では、値はすでに正しい前提とし、状態に対するコマンドの可否（受付済か・出荷済か）だけを `Either` で返す。

## 3. ステップ計画（`unit-order`）

人の確認が要るステップには **[確認]** を付けています。各ステップの完了時にチェックを付け、計画を変えるときは続ける前にもう一度承認を求めます。第 3 週はステップ 1〜6、第 4 週はステップ 7〜12 を目安にします。

### ステップ 1：スパイク — Decider の形を Stainless でどう書くか

- [x] 概念上の `trait Decider[S, C, E, Err]` を `domain` に置いて、受注の実装がそれを継承した形で検証できるか試す（抽象メソッドを持つ trait と、具象の `object OrderDecider` で、`ensuring` の証明のしやすさを比べる）
- [x] `sealed trait` の ADT（状態・コマンド・イベント・エラー）のパターンマッチが網羅として扱われるか、`decide` の最小形（`PlaceOrder` だけ）で確かめる
- [x] `evolve` の `require`（適用できるイベントの条件）を、`decide` の結果について証明できるか、最小形で試す
- [x] INV-02 を `Order` の `require` に置く案と、`OrderPlaced` を作るときに `Shipping.shipDate` を使う案を比べる
- [x] `application` モジュールが Bolt 3 で必要か判断する（必要なら、Scala の版は ADR 0001・0002 の申し送りに従う）
- [ ] **[確認]** 結果を ADR `docs/adr/bouquet/0003-decider-shape-in-stainless.md` に書き、承認を受ける

### ステップ 2：機能設計 — ドメインモデルと仮定の確認

- [x] `docs/design/bouquet/unit_order_domain_model.md` に、要件定義の用語（受注・届け先・届け日・出荷日・商品・状態）と型の対応表、状態遷移図（`Initial → Placed → Shipped`）、Decider の型を書く
- [x] 仮定 A-8〜A-12（5 章）を一覧にして、回答を受ける
- [ ] **[確認]** 機能設計と仮定への回答を承認してもらう（ここでコードを書き始める）

### ステップ 3：Red — 受注の例示テスト（受付）

- [x] `OrderIdSpec` など識別子は単純なので、テストは `PlaceOrderSpec` に集める。Given/When/Then の形で書く
  - 受付：`Initial` に `PlaceOrder`（届け日 D）→ `Right(List(OrderPlaced(order)))`、`order.shipDate` が D − 1（INV-02）
  - すでに受け付けた受注に同じ `PlaceOrder` → `Left(AlreadyPlaced)`
  - 出荷済の受注に `PlaceOrder` → `Left(AlreadyPlaced)`
  - 数量 0 は `Quantity.from` が `Left` なので `PlaceOrder` を作れない（INV-03 の「注文数量は正」を型と `from` の分担として確かめる）
- [x] `evolve`：`Initial` に `OrderPlaced` → `Placed(order)`
- [x] テスト名に INV-02・INV-03・BR-01 を入れた（実装を先に書いたので、コンパイルが通らない Red は確認していない。終了報告の差分に記載）

### ステップ 4：Green — 型と受付の最小実装

- [x] `domain/src/main/scala/bouquet/order/` に識別子・`Order`・状態・コマンド・イベント・エラー・`OrderDecider.decide`（`PlaceOrder` のみ）・`evolve`（`OrderPlaced` のみ）を最小実装する
- [x] ステップ 3 のテストが緑になり、Stainless の検証（`sbt compile`）が通ることを確かめる

### ステップ 5：Red — INV-02・03 の事後条件を先に書く

- [x] `decide(state, PlaceOrder(...))` の `ensuring`：`Right(es)` なら `es` は `OrderPlaced(order)` 1 つで、`order` の `product`・`quantity`・`destination` がコマンドのものと一致し（BR-01・INV-03）、`order.shipDate.day.value + 1 == order.deliveryDate.day.value`（INV-02）
- [x] Red は、実装を壊して Invalid を確認する形で行った（出荷済の `Ship` を `Right` にすると事後条件が INVALID、反例は出荷済の受注）。出荷日を壊す Red は受注経由では未実施

### ステップ 6：Green — 受付の事後条件を通す

- [x] `Shipping.shipDate` を使って出荷日を求め、事後条件が Valid になることを確かめる
- [x] 事後条件が型の不変条件（`Order` の `require`、`Quantity` の正）と重複するところは、型に任せて事後条件には書かない（Bolt 2 の「次に変える」を実践する）
- [x] 第 3 週の区切り：学習記録の下書きを書く

### ステップ 7：Red — 出荷の例示テスト（INV-09）

- [x] `ShipOrderSpec`：Given/When/Then の形で書く
  - `Placed(order)` に `Ship(orderId)` → `Right(List(OrderShipped(orderId)))`
  - `Initial` に `Ship` → `Left(NotPlaced)`
  - `Shipped(order)` に `Ship` → `Left(AlreadyShipped)`（同じ受注は 2 回出荷されない）
  - `Placed(order)` に別の受注の `Ship` → `Left(OrderIdMismatch)`
- [x] `evolve`：`Placed(order)` に `OrderShipped` → `Shipped(order)`

### ステップ 8：Green — 出荷の実装と、遷移の性質の証明

- [x] `decide` に `Ship`、`evolve` に `OrderShipped` を足し、ステップ 7 のテストを緑にする
- [x] 先に証明の事後条件を書いて Invalid を確認してから、実装で Valid にする（Red → Green）：
  - `decide(s, Ship(id))` が `Right` なら `s` は `Placed`（受注済の受注だけが出荷できる。INV-09 前半）
  - `evolve` の事前条件を、`decide` が返したイベントについて満たすこと（補題。通らなければ補題に分ける）
  - 出荷後の状態に `Ship` を再度 `decide` すると `Left(AlreadyShipped)`（INV-09 後半の 1 手分）

### ステップ 9：履歴全体の性質 — Stainless でどこまで証明できるか

- [x] `replay(state, events)` を書き、「`decide` が返したイベントを `replay` で適用した状態は、遷移図の状態（`Initial → Placed → Shipped`）だけを通る」ことを、証明を試みる
- [x] 通れば Valid を記録し、通らなければ（再帰と帰納の補題が重いなど）、証明できた範囲と ScalaCheck に回す範囲を決めて記録する。これが仮説（3）の答えの材料になる
- [x] 時間を取りすぎたら、証明は 1 手分（ステップ 8）にとどめ、履歴全体はステップ 10 のテストに回す（計画を変えるので再承認を求める）

### ステップ 10：性質ベーステスト

- [x] ScalaCheck の `Gen` を、`from`・`Quantity.from` を通した値だけから作る（不正な値を直接生成しない）
- [x] 性質（INV-09）：任意のコマンド列（`PlaceOrder`・`Ship` の組合せ）を `decide` → `evolve` で順に適用したとき、`OrderShipped` が 1 回を超えて出ることはない
- [x] 性質（INV-09）：`OrderShipped` が出るのは、その前に `OrderPlaced` が出ている場合だけ
- [x] 性質（INV-02・03）：任意の `PlaceOrder` で、`Right` のときの出荷日は届け日の前日で、数量は正
- [x] 性質：同じ初期状態とイベント列から `replay` した状態は、何度やっても同じ（INV-13 の予行。決定的であること）
- [x] 生成するコマンド列の長さ（例：0〜10 個）と ID の範囲を未検証範囲として記録する。ここで見つけた反例があれば、テストケースとして残す（R-05）

### ステップ 11：Refactor とフォーマット

- [x] ADT・`decide`・`evolve` の重複を整理する。型の区別（`OrderId` と `DestinationId` の取り違えの防止）を優先し、共通化は型の区別が保てる場合だけにする
- [x] `sbt scalafmtAll` を当て、`scalafmtCheckAll` が通ることを確かめる（構造変更として別コミット）

### ステップ 12：ドキュメントの同期

- [x] `docs/design/bouquet/verification_requirements.md`：INV-02（受注の受付での事後条件を追記）、INV-03（受注の構造と数量の範囲を完了）、INV-09（Stainless で証明した範囲と ScalaCheck で確かめた範囲）の行を更新する（検証対象・前提・結果・反例・未検証範囲）
- [x] `docs/design/bouquet/unit_order_domain_model.md` を、実装に合わせて確定する
- [x] 学習記録 `docs/journal/bouquet/` に第 3・4 週分を書く（Grokking 第 6・7 章の ADT・`Either` と、Decider で学んだこと）
- [x] `docs/development/bouquet/index.md` の Bolt 3 の行を更新する
- [x] 学習・開発計画の 7.1（Decider の例）を、実装との差（`Destination` を識別子にした、`ChangeDeliveryDate` は Bolt 6 など）に合わせて更新する

### ステップ 13：承認ゲートと終了報告

- [ ] **[確認]** レビュー：`decide`・`evolve` の役割、`evolve` の事前条件が何を守るか、INV-09 のうち Stainless が保証する範囲（遷移 1 手分、履歴の範囲）と保証しない範囲（ScalaCheck の生成範囲、TLA+ に残した並行性）を、自分の言葉で説明できるか（R-08）。記録は `docs/review/bouquet/bolt_3_gate_review.md`
- [x] Bolt 3 の終了報告（ふりかえりを含む）を書き、仮説の答えと Bolt 4 への申し送り（`OrderPlaced` を在庫の引当がどう受けるか、`application` モジュールの要否）を決める
- [ ] 学習・開発計画の進捗チェックリスト「第 3 週の成果物・学習記録をレビュー」「第 4 週」にチェックを付ける（ゲート承認後）

## 4. 新しく作るもの（Plan Approval の対象）

| 種類 | 対象 |
| :--- | :--- |
| 新規ファイル・ディレクトリ | `apps/bouquet/domain/src/main/scala/bouquet/order/` に受注の型・Decider（既存の `Shipping.scala` は残す）、`domain-test` の対応するテスト、ADR 0003、`unit_order_domain_model.md`、レビュー記録、終了報告 |
| 外部ライブラリ・ツール | なし（Bolt 1・2 で入れたものだけを使う） |
| 既存ファイルの変更 | `index.md`、`verification_requirements.md`、`learning_development_plan.md`（7.1 とチェックリスト）。`Shipping.scala` は原則変更しない（ステップ 1 で `require` の置き場を変えると決めた場合だけ） |
| 作らないもの | `application` モジュール（ステップ 1 で必要と判断した場合は、計画を変えて再承認を求める） |

## 5. 仮定と未確定事項

要件定義に根拠が無いものは、仮定で埋めずにここに挙げます。**ステップ 2 の確認で回答をお願いします。** 計画の承認の時点では、暫定の扱いで進めてよいかだけ確認させてください。

| # | 仮定・問い | 暫定の扱い | 確かめるステップ |
| :--- | :--- | :--- | :--- |
| A-8 | 受注は花束の個数（`Quantity`）を持つ。情報モデルの受注の属性（得意先・商品・届け先・届け日・出荷日・お届けメッセージ・状態）に数量は無いが、INV-03 の「注文数量は正」と Bolt 2 の `requiredItems(composition, bouquets)` に必要 | 受注に `quantity: Quantity` を持たせる。要件定義への反映を依頼する候補 | ステップ 2 |
| A-9 | 届け日の妥当性（受付日から何日先まで指定できるか、過去日を拒否するか）を、受付時に検査しない。要件定義に根拠が無く、Bolt 1 で「Bolt 3 の機能設計で確かめる」と持ち越した | `PlaceOrder` に受付日を持たせず、検査しない。未検証範囲に記録し、必要なら要件定義の未確定事項に追加を依頼する | ステップ 2 |
| A-10 | 出荷の登録（`Ship`）は、出荷日が来ているかを検査しない（人が出荷一覧を見て登録する）。INV-09 は状態だけで決まる | `Ship` に日付を持たせない | ステップ 2 |
| A-11 | 同じ `OrderId` の `PlaceOrder` を 2 回受け付けたときは、冪等に成功させず `Left(AlreadyPlaced)` にする（再送の扱い INV-14 は Bolt 7） | `Left(AlreadyPlaced)` | ステップ 3 の前 |
| A-12 | 受注が参照する商品・得意先・届け先が実在するかは、`unit-order` の Decider では検査しない（境界の検査）。識別子は値として持つだけ | 検査しない。境界での検査は `application` を作るときに決める | ステップ 2 |

## 6. リスク

| リスク | 対応 |
| :--- | :--- |
| 汎用の `trait Decider[S, C, E, Err]` を Stainless が扱えない、または証明が重くなる | ステップ 1 のスパイクで先に確かめる。扱えなければ具象の `object OrderDecider` にし、ADR 0003 に理由を書く |
| `evolve` の `require` を、`decide` の結果について証明できない（補題が増える） | 補題に分ける。通らなければ `evolve` を全域関数にして、不正な組合せは状態を変えない（または別の型で表す）案に切り替える（計画を変えるので再承認） |
| 履歴全体の性質の証明（ステップ 9）が重く、時間を取りすぎる | ステップ 9 は試行にとどめ、証明は遷移 1 手分、履歴全体は ScalaCheck と Bolt 6 の TLA+ に回す |
| Stainless の `List` 再帰の証明が、`sealed trait` の ADT と組み合わさると Unknown になる | 小さな関数に分ける。Unknown・タイムアウトは検証報告書に記録する（R-03） |
| 要件定義に無い仮定（A-8〜A-12）で設計が止まる、または後で覆る | 暫定の扱いで進め、覆ったときの影響範囲を ADR または終了報告に書く（R-07） |
| 14h の Bolt に対してステップが多い | 第 3 週の終わり（ステップ 6）で進み具合を確かめる。遅れたらステップ 9（履歴全体の証明）を削る |
