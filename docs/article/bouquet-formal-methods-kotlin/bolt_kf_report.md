# Bolt K-F 終了報告（Kotlin 版 application の補完）

## 結果

- 出荷（`CommandHandler.ship`）：受注の Decider が認めたときだけ、各単品の現在の引当を `Consume` で消費する。再送・出荷済・未受付を拒否する
- 現在日の検査（A-30）：`changeDeliveryDate(…, today)`。変更後の出荷日が現在日より前なら `ShipDateInPast`。同じ日は通る
- 読み取りモデル：同期の `ReadModel.build`（受注・在庫のビュー）。INV-13 の性質テスト（でたらめな操作の列のあと、復元した受注 = `replay`）
- 複数単品（単品 2 つ）の受付・出荷・届け日変更の例示テスト（全単品で all-or-nothing）
- 件数：Kotest 100、bmc4j 17 verified、concurrency 6、application 26（18 → 26）。第 9・10 章を更新。記事検査 OK

## 手順の確認

- Red：実装前に 8 件が落ちることを確認（`results/application_kf.txt`）
- 壊して確認：現在日の検査を外す・出荷の消費を飛ばす・境界を「以下」にする、のそれぞれで、対応するテストが落ちる

## 残した制限（第 9 章に記載）

- 解放が Decider を通らない／解放先が現在のカタログ依存（設計変更は別判断）
- 性質テストは単品 1 つ。複数単品は例示のみ
- 読み取りモデルは `build` のみ（購読して追いかける形は写していない）
- `ship` の `Placed` へのキャストは Decider が成功した後にだけ通る（Initial/Shipped は Decider が拒否）
