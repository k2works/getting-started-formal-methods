---
type: Design
title: "要求 ID 一覧と検証状況"
description: "業務不変条件（INV・L）ごとの検証対象・前提・結果・反例・未検証範囲。Bolt ごとに行を埋める。"
tags: [design, formal-methods, verification]
status: draft
generated: { by: claude-code/claude-opus-5-5, at: 2026-12-20T07:10:00Z }
sources:
  - resource: ../../development/bouquet/learning_development_plan.md
---

# 要求 ID 一覧と検証状況

要求の定義は [学習・開発計画](../../development/bouquet/learning_development_plan.md) の 6 章を正とします。この一覧は検証の結果だけを持ちます。

| ID | 検証対象 | 手段 | 前提 | 結果 | 反例 | 未検証範囲 | Bolt |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| INV-02 | `bouquet.order.Shipping.shipDate`（`apps/bouquet/domain`） | Stainless 0.11.5（事後条件 `res.day.value + 1 == delivery.day.value`） | 日付は 1970-01-01 からの日数（`BigInt`）。休業日による前倒しは無い | Valid（nativez3） | 仮実装で 1 件（`DeliveryDate(Day(0))`）。実装後は無し | 日数モデルと暦（`LocalDate`）の一致は証明ではなく性質ベーステスト（1900〜2200 年）でだけ確かめた | 1 |
| INV-03（数量が正である範囲） | `bouquet.product.Quantity`、`Composition.requiredItems`（`apps/bouquet/domain`） | 型（`require` と `from` の `Either`）、Stainless 0.11.5（事後条件：行数・単品の並び・数量の総和 = 構成の総和 × 花束数）、ScalaCheck | 数量は `BigInt`。構成は空でなく単品の重複が無い（仮定 A-4・A-5）。数値の上限は設けない（A-6） | Valid（nativez3）。例示テスト・性質テスト緑 | 仮実装（構成をそのまま返す）で 1 件（花束 2 個・数量 1 の 1 行） | 「1 受注 = 1 届け先 = 1 商品」は受注の構造なので Bolt 3。性質テストは数量 1〜1000・行数 1〜8・花束数 1〜100 の範囲だけ | 2 |
| INV-02（受注の受付経由） | `OrderDecider.decide`（`PlaceOrder`）、`OrderProperties.placeOrderKeepsInvariants` | `Order` の `require`、Stainless 0.11.5 の補題、ScalaCheck | 日数モデル（Bolt 1）。受付日の検査なし（A-9） | Valid（nativez3）。性質テスト緑 | — （`shipDate` 単体の Red は Bolt 1 で確認。受注経由で壊す確認は未実施） | 届け日の妥当性（A-9）。性質テストは届け日 1900〜2200 年ごろ | 3 |
| INV-03（受注の構造と数量） | `Order`（商品・届け先が 1 つずつ）、`PlaceOrder`、`placeOrderKeepsInvariants` | 型、`Quantity.from`、Stainless 0.11.5、ScalaCheck | 受注は `Quantity` を持つ（A-8）。商品・届け先の実在は検査しない（A-12） | Valid（nativez3）。性質テスト緑 | — | 数量 1〜1000 の範囲だけ性質テスト | 3 |
| INV-09（受注済だけが出荷でき、2 回出荷されない） | `OrderDecider.decide`・`evolve`、`OrderProperties`（`onlyPlacedCanShip`・`noReshipRightAfterShip`・`shippedAtMostOnce`） | Stainless 0.11.5（遷移と、適用できるイベント列の帰納）、ScalaCheck（拒否を含むコマンド列） | `Ship` に日付の検査なし（A-10）。再送は `AlreadyPlaced`（A-11） | Valid（nativez3、補題なし）。性質テスト緑 | `Shipped` で `Ship` が通る実装にすると `decide` の事後条件が INVALID（反例：出荷済の受注） | コマンド列の長さ 0〜10・受注 ID 1〜3。並行する操作は TLA+・SPIN（Bolt 6）に残す | 3 |
| INV-01（ロットの数量が負にならない） | `Lot`（`require`）、`InventoryProperties.allocationKeepsTotal`、`InventoryPropertySpec` | 型の不変条件（`require`）、Stainless 0.11.5（`reserve`・`allocate` の `Lot` 生成の検証条件）、ScalaCheck | 数量は `BigInt`。`evolve` は全域関数で、どんなイベントでも `Lot` の `require` を破らない（ADR 0004） | Valid（nativez3）。性質テスト緑 | 仮実装（引当済を増やさない）で `allocate` の事後条件が INVALID（反例：利用可能 15092・引当済 31111・要求 14212 のロット 1 つ）。INV-01 そのものの Red は型で防ぐので無し | 数量の上限は設けない。性質テストは数量 1〜20・ロット ID 1〜5・コマンド列 0〜12 件 | 4 |
| INV-06（期限切れ・入荷前のロットを引き当てない） | `Allocation.allocate`・`reserve`（`unusable` の列が変わらない）、`InventoryPropertySpec` | Stainless 0.11.5（`unusable(res, d) == unusable(lots, d)`）、ScalaCheck（選ばれたロットが使える） | 境界は A-13（出荷日 = 期限の日は使える）、入荷前（入荷日 > 出荷日）は使わない（A-17） | Valid（nativez3）。性質テスト緑 | — | 日数の暦との対応は Bolt 1 の範囲。出荷日 80〜140・期限 90〜130・入荷日 0〜90 の範囲だけ性質テスト | 4 |
| INV-07（引当の前後で総量が変わらない） | `allocate`・`evolve`（`StockAllocated`）、`InventoryProperties.allocationKeepsTotal`・`replayAllocationsKeepsTotal` | Stainless 0.11.5（1 手分と、引当だけの履歴全体）、ScalaCheck（入荷を含む履歴：総量 = 受け入れた入荷の合計） | LotId は一意（`decide` が `DuplicateLot` で守る。`evolve` は重複を無視する） | Valid（nativez3、補題なし）。性質テスト緑 | 同上（仮実装で INVALID） | 入荷を含む履歴の総量は ScalaCheck のみ。`decide` の結果を `evolve` した状態が `allocate` の返すロットと一致することは Stainless で未証明（補題を試して打ち切り）、ScalaCheck で確認 | 4 |
| INV-12（予定在庫の恒等式） | `Projection.projectedStock`・`projectionStep`、`ProjectionPropertySpec` | Stainless 0.11.5（定義と、1 日進めたときの漸化式）、ScalaCheck（日ごとの畳み込みとの一致） | 0 日目の予定在庫 = 総量（入荷予定・出庫予定は 1 日目以降）。引当済は廃棄予定に含めない（A-20）。予定在庫は負になりうる（A-19） | Valid（nativez3）。性質テスト緑 | — | 0 日目の値と畳み込みの一致は ScalaCheck のみ（ロット 0〜6 個、日 1〜60、数量 1〜20）。入荷予定は値として受けるだけ（発注は Bolt 5） | 4 |
| INV-13（予行：在庫） | `InventoryDecider.replay`、`InventoryPropertySpec` | ScalaCheck | 履歴は `decide` が返したイベントの列 | 性質テスト緑（`replay` の結果が実際の状態と一致し、何度やっても同じ） | — | イベントストア・永続化は Bolt 7。Decider の外 | 4 |

その他の ID は未着手です。
| INV-04（発注数量は購入単位の倍数） | `PurchaseOrder`（`require`）、`PurchaseDecider.placeOrder`、`PurchasePropertySpec` | 型の不変条件、Stainless 0.11.5（`placeOrder` の事後条件：受理 ⇔ 倍数かつリードタイム以降）、ScalaCheck | 数量は `Quantity`（正）。購入単位は発注時点の値を持つ（ADR 0005）。数値の上限は設けない | Valid（nativez3、補題なし。剰余は軽い）。例示テスト 15 件・性質テスト 4 件緑 | 仮実装（検査なし）で `PurchaseOrder` の class invariant が INVALID（反例：購入単位 8366・数量 1）。`>=` を `>` にする変異で例示・性質テスト 4 件が落ちた | 性質テストは購入単位 1〜12・数量の倍率 1〜8・端数 0/1/単位−1 の範囲だけ。分割入荷・数量違いは Bolt 6（未確定事項 9） | 5 |
| INV-05（入荷予定日は発注日 + リードタイム以降） | `PurchaseOrder`（`require`）、`placeOrder`、`Bridge.incomingOf`、`PurchasePropertySpec` | 型の不変条件、Stainless 0.11.5（同上と、`incomingOf` の数量合計 = 発注済の合計）、ScalaCheck | 日数モデル（Bolt 1）。休業日は考えない（A-22）。入荷日は発注日以降なら入荷予定日と違っても受理（A-23） | Valid（nativez3）。性質テスト緑 | 同上 | リードタイム 0〜10・発注日 0〜60・入荷予定日のずれ −3〜+5 の範囲だけ性質テスト。入荷の遅れ・早まりの扱いは Bolt 6 | 5 |
| INV-08（出荷済は届け日を変更できない） | `OrderDecider.decide`（`ChangeDeliveryDate`）、`OrderProperties.shippedOrderRejectsDateChange`、`Bouquet.tla`（`ShippedDateFixed`）、`Reserve.pml`（`assert(stA == 0)`） | Stainless 0.11.5、ScalaCheck、TLC、SPIN 6.5.2 | 変更後の出荷日が現在日以上かは `decide` の外（A-30）。`stockEnough` は呼び出し側が渡す | Valid・性質テスト緑・TLC 反例なし（15,567 状態）。SPIN は atomic・ロックで違反なし | TLA+ の `CheckState=FALSE`：出荷後に届け日が変わる（受付 → 出荷 → 変更の 3 ステップ）。SPIN の排他なし：確認と書き込みの間に出荷が割り込む | TLA+：単品 1 種・受注 3・ロット 3・日数 4。SPIN：ロット 2・受注 2 | 6 |
| INV-09（TLA+） | `Bouquet.tla`（`ShippedAtMostOnce`） | TLC | 同上 | 反例なし（15,567 状態。Stainless の証明と合わせて確認） | — | 同上 | 6 |
| INV-10（二重引当なし） | `Bouquet.tla`（`NoDoubleAllocation`）、`Reserve.pml`（`conserved`） | TLC、SPIN 6.5.2 | TLA+ では引当と更新が 1 ステップ。SPIN は 1 回の判断を atomic にするか、ロットを昇順にロックする | TLA+：反例なし。SPIN：排他なしは違反、atomic・ロック（昇順）は違反なし | SPIN の排他なし：新規受注と届け日変更が同じ読み取りを使って書き込み、数量が合わなくなる | SPIN はロット 2・受注 2・プロセス 3。ロットの数量は各 1 | 6 |
| INV-11（変更後の出荷日に足りる場合だけ確定） | `OrderDecider.decide`、`OrderProperties.changeDateOnlyWhenStockEnough`、`Bouquet.tla`（`ReservedEnough`） | Stainless、ScalaCheck、TLC | `stockEnough` の正しさは在庫側（Bolt 7 で結合） | Valid・性質テスト緑・TLC 反例なし | TLA+ の `CheckStock=FALSE`：入荷予定日 2 のロットで引き当てた受注の届け日を、在庫を見ずに前倒しできる | 同上 | 6 |
| INV-15（デッドロックなし） | `Reserve.pml`（`MODE=2`・`3`） | SPIN 6.5.2（invalid end state） | ロットを昇順に取る | 昇順は違反なし、逆順（MODE=3）は invalid end state | ロットを逆順に取る届け日変更と、昇順の新規受注が互いのロックを待つ | 2 ロット・3 プロセスのみ。ロック以外の待ち（I/O）は対象外 | 6 |
| L-01（受注済はいずれ出荷済になる） | `Bouquet.tla`（`OrderEventuallyShipped`、`Bouquet_L.cfg`） | TLC（弱公平：`Tick`・`Ship`・`Arrive`） | 出荷日の当日に出荷する運用（`GuardTick`、A-33）、届け日変更は 1 件あたり 1 回まで（A-35） | 反例なし（105,387 状態） | 公平性なし、`GuardTick` なし、変更回数の上限なしのそれぞれで反例（C-03〜05） | 同上。時間は離散日 | 6 |
| L-02（発注済はいずれ入荷済になる） | `Bouquet.tla`（`PurchaseEventuallyArrives`） | TLC（弱公平） | 入荷は入荷予定日以降にいつでもできる | 反例なし（105,387 状態）。分割入荷は残りの入荷が公平なとき | 公平性なしで反例。変更回数の上限なしでも、日が進まず反例 | 入荷が遅れる上限（期限）は未モデル | 6 |
| 出荷対象・消費（BR-03・A-32） | `Shipment.shippableOn`・`consumption` | Stainless（`allShipOn`、数量の総和）、ScalaCheck | 受注済の受注だけを渡す。在庫への反映は Bolt 7 | Valid・テスト緑 | — | 在庫の消費の反映は未実装 | 6 |
