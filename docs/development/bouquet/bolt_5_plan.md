---
type: Plan
title: "Bolt 5 計画 - 発注と入荷"
description: "unit-purchase の発注・入荷を Decider で実装し、INV-04（購入単位の倍数）・INV-05（入荷予定日 ≥ 発注日 + リードタイム）を Stainless で証明するまでのステップ計画。2026-12-20 に Plan Approval 済み（仮定 A-21〜A-26 は暫定のとおり）。"
tags: [plan, bolt, formal-methods, ai-dlc, purchase]
status: done
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T10:30:00Z }
sources:
  - resource: learning_development_plan.md
  - resource: bolt_4_report.md
  - resource: ../../adr/bouquet/0003-decider-shape-in-stainless.md
  - resource: ../../adr/bouquet/0004-lot-inventory-in-stainless.md
  - resource: https://github.com/k2works/case-study-bouquet-ai-dlc/blob/main/docs/requirements/bouquet/requirements_definition.md
  - resource: https://github.com/k2works/grokkingfp-excersice/tree/main/app/scala
---

# Bolt 5 計画 - 発注と入荷

## 1. Bolt ゴール

`unit-purchase`（仕入スタッフが単品を発注し、入荷を記録する）を実装します。次の 3 つを作ります。

1. **発注**：単品・数量・入荷予定日を受けて `PurchaseOrder` を作る Decider。数量は購入単位の正の倍数（INV-04）、入荷予定日は発注日 + リードタイム以降（INV-05）。判断は人が行い、システムは自動発注しない（BR-08）
2. **入荷**：発注に対する入荷の登録。発注の状態を「発注済 → 入荷済」に遷移させ、`unit-inventory` の `ReceiveLot` に渡す値（ロット）を作る
3. **在庫推移への接続**：発注済の発注から `Incoming`（入荷予定）を導出する純粋関数。Bolt 4 の `projectedStock` が受け取る入力の出どころになる

**確かめたい仮説**: 日付と倍数の制約は SMT で自動証明できる。具体的には、(1) 倍数（`quantity % unit == 0`）と日付の不等式は、補題なしで Valid になるか。`BigInt` の剰余・除算でソルバーが重くならないか、(2) 発注の状態遷移（発注済 → 入荷済）で INV-04・05 が `evolve` により保存されることを、Bolt 3・4 の形（事後条件）で示せるか、(3) Bolt 4 の申し送りにある Decider の形の選択（`evolve` を全域関数にする案 / `canApply` の案）を、この Unit ではどちらにするか。

| 項目 | 内容 |
| :--- | :--- |
| 含める Unit | `unit-purchase`。依存先は `unit-product`（Bolt 2。購入単位・リードタイム・品質維持日数・仕入先）。`unit-inventory`（Bolt 4）の `Incoming`・`Lot` を使う（値の変換だけで、在庫の状態は触らない） |
| 要求 ID | INV-04（発注数量は購入単位の正の倍数）、INV-05（入荷予定日は発注日 + リードタイム以降）。出典は BR-07・BR-08、BUC-07・08、UC-09・10、発注の状態遷移 |
| 週 | 第 7 週（7h） |
| テスト戦略の水準 | Standard（例示テスト + 性質ベーステスト + 証明） |
| 完了条件 | 発注・入荷の `decide`・`evolve` が動き、INV-04・05 が Stainless で Valid になり、発注から `Incoming` と `Lot` が導出でき（ScalaCheck で確かめ）、CI が緑になる |

### スコープ外

- 分割入荷・入荷数量が発注と違う場合（未確定事項 9）。入荷は「発注の数量どおり 1 回」に限る。選択肢の比較は Bolt 6 の TLA+（INV-04・L-02）
- 発注の取り消し・変更（要件定義の状態遷移に無い）
- 仕入先への発注連絡の手段（未確定事項 8）。ドメインの外。必要なら発注済イベントを購読する側で扱う（Bolt 7）
- 発注の自動化・推薦（BR-08）。システムは発注を提案しない
- 受注と在庫不足の連携（未確定事項 5）、公平性を伴う L-02「発注済はいずれ入荷済になる」の検査（Bolt 6 の TLA+）
- イベントストア・永続化・API・`application` モジュール（Bolt 7）

## 2. 設計の要点（3.1〜3.4 の簡略版）

ステップ 2 の機能設計の確認で、この表の案を確定します。

| 段階 | 決めること | 案 |
| :--- | :--- | :--- |
| 機能設計 | 値と識別子 | `PurchaseOrderId`（`BigInt`）。`ItemId`・`SupplierId`・`Quantity`・`PurchaseUnit`・`LeadTimeDays` は Bolt 2、`Day` は Bolt 1 のものを使う |
| 機能設計 | 発注 | `PurchaseOrder(id, item, supplier, quantity, orderedOn, expectedOn, status)`。`status` は `Ordered` / `Received(arrivedOn)`（要件定義の状態遷移どおり、2 状態） |
| 機能設計 | 不変条件の置き場所 | INV-04・05 は `Item`（購入単位・リードタイム）に依存するので、`PurchaseOrder` の `require` には入れず、`Item` を受ける `canOrder(item, quantity, orderedOn, expectedOn)` の述語と、`decide` の事後条件で表す。案: `PurchaseOrder` に `unit` と `leadTime` を持たせて `require` に入れる（ステップ 1 のスパイクで比べる） |
| 機能設計 | コマンド | `PlaceOrder(id, item, quantity, orderedOn, expectedOn)`（`Item` は呼び出し側が引いて渡す）、`RegisterArrival(orderId, arrivedOn)` |
| 機能設計 | イベント | `OrderPlaced(order)`、`ArrivalRegistered(orderId, arrivedOn, quantity)` |
| 機能設計 | エラー | `sealed trait PurchaseError`：`QuantityNotMultipleOfUnit(unit, quantity)`、`ExpectedBeforeLeadTime(earliest)`、`UnknownOrder(orderId)`、`AlreadyReceived(orderId)`、`DuplicateOrder(orderId)` |
| 機能設計 | Decider | 具象の `object PurchaseDecider`（ADR 0003）。`decide(state, command, item?)` と `evolve(state, event)`。`state` は `Map` ではなく `List[PurchaseOrder]`（Stainless の都合。Bolt 4 と同じ）。形は仮説 (3) のとおりステップ 1 で決める |
| 機能設計 | 入荷予定の導出 | `incomingOf(orders): List[Incoming]`（状態が `Ordered` の発注だけ。入荷済は在庫のロットになるので二重に数えない） |
| 機能設計 | ロットの導出 | `lotOf(order, arrivedOn, lotId, shelfLife): Lot`（`expiresOn = arrivedOn + shelfLife`、A-13。`available = quantity`、`reserved = 0`）。`LotId` の採番はドメインの外（呼び出し側が渡す） |
| NFR | 検証の時間 | CI 全体で 5 分以内を継続。剰余を含む検証条件が `--timeout=30` を超えたら、倍数を `quantity = unit * k` の形（`k` を持ち回る）に変える |
| インフラ設計 | CI | 既存の `bouquet-scala.yml` をそのまま使う。変更しない |

境界の考え方（Bolt 2〜4 の継続）: 外部入力は `from` で値オブジェクトにしてから `PlaceOrder` に入れる。`decide` の中では、値は正しい前提とし、業務ルール違反（倍数・リードタイム・状態）だけを `Either` で返す。

## 3. ステップ計画（`unit-purchase`）

人の確認が要るステップには **[確認]** を付けています。各ステップの完了時にチェックを付け、計画を変えるときは続ける前にもう一度承認を求めます。7h（第 7 週）に収めるため、ステップは Bolt 4 より絞り、Bolt 3・4 の反省に合わせて **事後条件・テストを実装より先に書きます**。

### ステップ 1：スパイク — 倍数と日付を Stainless でどう書くか

- [x] `quantity % unit == 0` と `expectedOn >= orderedOn + leadTime` を事後条件にした最小の `placeOrder` を書き、`sbt compile` で Stainless が通る時間を測る
- [x] 倍数の表し方を比べる：(a) `quantity % unit == 0`、(b) `quantity = unit * k`（`k` を持つ）。証明の重さと、外部入力からの `from` の書きやすさを記録する
- [x] 不変条件の置き場所を比べる：(a) `Item` を受ける述語 + `decide` の事後条件、(b) `PurchaseOrder` に `unit`・`leadTime` を持たせて `require`。`evolve` で保存されることの証明の書きやすさを記録する
- [x] Decider の形を決める：`evolve` を全域関数にする案（ADR 0004）と `canApply` の案（ADR 0003）を、状態遷移が 2 状態だけの Unit で比べる
- [x] **[確認]** 結果を ADR `docs/adr/bouquet/0005-purchase-order-in-stainless.md` に書き、承認を受ける

### ステップ 2：機能設計 — ドメインモデルと仮定の確認

- [x] `docs/design/bouquet/unit_purchase_domain_model.md` に、要件定義の用語（発注・入荷・購入単位・リードタイム・入荷予定日・仕入先）と型の対応表、発注の状態遷移、Decider の型、Bolt 4 との受け渡し（`Incoming`・`ReceiveLot`）を書く
- [x] 仮定 A-21〜A-26（5 章）を一覧にして、回答を受ける
- [x] **[確認]** 機能設計と仮定への回答を承認してもらう（ここでコードを書き始める）

### ステップ 3：Red — INV-04・05 の事後条件を先に書く

- [x] `placeOrder` の事後条件を先に書く（実装は仮実装でよい）：成功した発注は、数量が購入単位の正の倍数（INV-04）、入荷予定日が発注日 + リードタイム以降（INV-05）、状態が `Ordered`
- [x] 仮実装（検査をしない）で、Stainless が INVALID と反例を返すことを確かめる（Red）。反例は検証一覧に記録する

### ステップ 4：Green — 発注の実装と証明

- [x] `placeOrder` を実装し、事後条件を Valid にする。剰余で重いときは、ステップ 1 で選んだ (b) の形に切り替える
- [x] 失敗側も確かめる：購入単位の倍数でない数量は `Left(QuantityNotMultipleOfUnit)`、リードタイム未満の入荷予定日は `Left(ExpectedBeforeLeadTime)`。「`Left` を返すのは違反のときだけ」（過剰に拒否しない）を事後条件に入れるか、例示テストに回すかを決める

### ステップ 5：Red — 例示テスト（発注と入荷）

- [x] `PurchaseOrderSpec`：Given/When/Then の形で書く。実装を先に書いたので、コンパイルが通らない Red は確かめていない。変異（`>=` を `>` にする）でテストが落ちることを確かめた
  - 発注：購入単位 10 の単品に 30 を発注すると `OrderPlaced`、25 は `Left(QuantityNotMultipleOfUnit)`、0 は購入単位の倍数でも拒否（INV-04 の「正」）
  - 発注：リードタイム 2 日で、入荷予定日が発注日 + 2 なら受理（境界）、+ 1 なら `Left(ExpectedBeforeLeadTime)`。リードタイム 0 は当日入荷を許す
  - 発注：同じ `PurchaseOrderId` の二重登録は `Left(DuplicateOrder)`
  - 入荷：`Ordered` の発注に `RegisterArrival` で `ArrivalRegistered`。存在しない発注は `Left(UnknownOrder)`、入荷済に再度は `Left(AlreadyReceived)`
  - `evolve`：`OrderPlaced` で発注が増え、`ArrivalRegistered` で状態が `Received` になる
- [x] テスト名に INV-04・05 を入れる

### ステップ 6：Green — Decider の実装

- [x] `PurchaseDecider.decide`・`evolve` を実装し、ステップ 5 のテストを緑にする
- [x] `decide` の事後条件（`Right` なら `OrderPlaced` 1 つで、INV-04・05 を満たす）と、`evolve` が INV-04・05 を保存することを Stainless で証明する（仮説 (2)）。終わらなければ補題に分ける。5 分で打ち切り、再挑戦は 1 回（Bolt 4 の基準）

### ステップ 7：在庫への接続 — `Incoming` と `Lot` の導出

- [x] `incomingOf`・`lotOf` を実装し、例示テストで確かめた（テストは実装の後）。入荷済の発注は `Incoming` に含めない（二重計上しない）、`lotOf` の `expiresOn = arrivedOn + shelfLife`（A-13）、`Lot` の `require`（`arrivedOn <= expiresOn`）を満たす
- [x] Stainless で `lotOf` が `Lot` の不変条件を満たす（`require` を呼び出し側で満たす）ことと、`incomingOf` の合計が `Ordered` の数量の和に等しいことを試す。通らなければ ScalaCheck に回し、範囲を記録する
- [x] 発注を `Incoming` にして Bolt 4 の `projectedStock` に渡し、入荷予定日に予定在庫が発注数量だけ増える例を 1 つ、結合テストとして書く（`unit-inventory` のコードは変更しない）

### ステップ 8：性質ベーステストと Refactor

- [x] ScalaCheck の `Gen` を、`Item`（購入単位・リードタイム）に合わせて作る（不正な値を直接生成せず、購入単位の倍数と、発注日 + リードタイム以降の日を構成して作る。境界の日を混ぜる）
- [x] 性質（INV-04・05）：任意の `Item`・数量・日付を `decide` に与え、`Right` なら INV-04・05 を満たし、`Left` なら違反のどれかが成り立つ（拒否の理由が正しい）
- [x] 性質（状態の保存）：任意のコマンド列を適用したとき、すべての発注が INV-04・05 を満たし、入荷済の発注は `Incoming` に現れない
- [x] 生成するコマンド列の長さ・数量・日付の範囲を未検証範囲として記録する（R-05）
- [x] 重複を整理し、`sbt scalafmtAll` を当てて `scalafmtCheckAll` を通す（最初のコミットの前に当てたので、別コミットにはしていない）

### ステップ 9：ドキュメントの同期

- [x] `docs/design/bouquet/verification_requirements.md`：INV-04・05 の行を追加する（検証対象・前提・結果・反例・未検証範囲）
- [x] `docs/design/bouquet/unit_purchase_domain_model.md` を実装に合わせて確定する
- [x] 学習記録 `docs/journal/bouquet/` に第 7 週分を書く（Stainless での剰余・日付の不等式、状態遷移での不変条件の保存）
- [x] `docs/development/bouquet/index.md` の Bolt 5 の行、学習・開発計画の進捗チェックリスト「第 7 週」を更新する

### ステップ 10：承認ゲートと終了報告

- [x] **[確認]** レビュー：`placeOrder` の事後条件が何を保証するか（倍数・リードタイム・過剰に拒否しないこと）、型・`require`・事後条件の分担、`evolve` が不変条件を保存する理由、分割入荷（未確定事項 9、Bolt 6）を自分の言葉で説明できるか（R-08）。記録は `docs/review/bouquet/bolt_5_gate_review.md`
- [x] Bolt 5 の終了報告（ふりかえりを含む）を書き、仮説の答えと Bolt 6 への申し送り（発注・入荷の状態遷移を TLA+ に渡す、L-02、分割入荷）を決める

遅れた場合の削り方：第 7 週の終わりに進み具合を確かめ、遅れていればステップ 7 の結合テストと Stainless での導出関数の証明を削り（ScalaCheck のみ）、ステップ 6 の `evolve` の保存の証明は 1 手分にとどめる。これらは再承認が要る計画変更には当たりません。

## 4. 新しく作るもの（Plan Approval の対象）

| 種類 | 対象 |
| :--- | :--- |
| 新規ファイル・ディレクトリ | `apps/bouquet/domain/src/main/scala/bouquet/purchase/`（発注・Decider・導出関数・性質）、`domain-test` の対応するテスト（例示と性質）、ADR 0005、`unit_purchase_domain_model.md`、レビュー記録、終了報告 |
| 外部ライブラリ・ツール | なし（既存の Stainless・ScalaTest・ScalaCheck のみ） |
| 既存ファイルの変更 | `index.md`、`verification_requirements.md`、`learning_development_plan.md`（進捗チェックリスト）。`product`・`order`・`inventory` のコードは変更しない |
| 作らないもの | `application` モジュール、発注連絡の手段、分割入荷、受注・在庫との連携コード（Bolt 6・7） |

## 5. 仮定と未確定事項

要件定義に根拠が無いものは、仮定で埋めずにここに挙げます。**ステップ 2 の確認で回答をお願いします。** 計画の承認の時点では、暫定の扱いで進めてよいかだけ確認させてください。

| # | 仮定・問い | 暫定の扱い | 確かめるステップ |
| :--- | :--- | :--- | :--- |
| A-21 | 発注数量は「購入単位の正の倍数」。BR-07 の「倍数」に 0 を含めるか。INV-03（数量は正）と合わせ、`Quantity` を使って 0 は含めない | 0 は拒否 | ステップ 2・5 |
| A-22 | 入荷予定日の境界。「発注からリードタイム後に入荷する」を、入荷予定日 ≥ 発注日 + リードタイム（INV-05）とする。リードタイム 0 は当日入荷を許す（Bolt 2 の `LeadTimeDays` の定義どおり）。祝日・休業日は考えない（Bolt 1 の A-1 と同じ） | 暦日の加算だけ | ステップ 2・5 |
| A-23 | 入荷は発注の数量どおり 1 回で、入荷日は発注日以降。入荷予定日より前・後のどちらでも受け付け、入荷日が入荷予定日と違っても発注は「入荷済」になる（未確定事項 9 は Bolt 6）。入荷日が発注日より前は拒否するか | 入荷日 ≥ 発注日なら受理。それ未満は `Left` を追加するかをステップ 2 で決める | ステップ 2 |
| A-24 | `Item` は `PlaceOrder` を扱う側（呼び出し側）が引いて渡す。`unit-product` には単品の集まり（リポジトリ）をまだ持たない。同じ単品の発注の `SupplierId` は `Item` から取る（BR-05） | `decide` の引数に `Item` を渡す | ステップ 1・2 |
| A-25 | 発注の状態は要件定義のとおり 2 状態（発注済・入荷済）。取り消し・変更は持たない | 持たない | ステップ 2 |
| A-26 | 在庫のロットの識別子（`LotId`）は、入荷の登録時に呼び出し側が採番して渡す（A-14 の続き）。品質維持日数は入荷時点の `Item` から取る | 呼び出し側が渡す | ステップ 7 |

## 6. リスク

| リスク | 対応 |
| :--- | :--- |
| `BigInt` の剰余で SMT が重くなる、または Unknown になる（R-03） | ステップ 1 のスパイクで先に確かめる。`quantity = unit * k` の形（乗算の係数が定数でない非線形）が重ければ、剰余の形を試す。どちらも重ければ、最後の手段として小さな範囲に抽象化し、ScalaCheck に回す。結果は ADR 0005 と検証一覧に記録する |
| `Item` に依存する不変条件を `require` に入れられず、型で守れる範囲が狭くなる | ステップ 1 で (b)（`PurchaseOrder` に `unit`・`leadTime` を持たせる）を比べる。型で守る方が安全だが、`Item` のマスタが変わったとき過去の発注がどうなるか（発注時点の値を持つのは妥当）を ADR に書く |
| 性質テストが、実装と同じ式を書くだけの確認になる | 期待値は購入単位・リードタイムから構成した値（倍数 `k * unit`、日 `orderedOn + leadTime + d`）から作り、`decide` の結果と突き合わせる。わざと壊した実装（`>` を `>=` にする）で落ちることをステップ 5 で確かめる |
| 要件定義に無い仮定（A-21〜A-26）で設計が止まる、または後で覆る | 暫定の扱いで進め、覆ったときの影響範囲を ADR または終了報告に書く（R-07） |
| 7h の Bolt に対してステップが多い | 上の「遅れた場合の削り方」に従う |
| 実装を先に書いてしまい、Red を確かめられない（Bolt 3・4 で 2 回続けて逸脱した） | ステップ 3・5 は実装より前に完了させる。守れなかった場合は、ゲートで評価してもらうために終了報告に書く |
