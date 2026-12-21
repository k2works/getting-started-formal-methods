# Project-Level Rules

> このプロジェクトだけの決まり。チーム共通の決まりは team.md に書く。
> テンプレートから作ったプロジェクトごとに書き足す。

## Way of Working

- 題材は花束問題（フレール・メモワール WEB ショップ）。業務ルールの正本は k2works/case-study-bouquet-ai-dlc の要件定義で、本リポジトリには写さず ID（BUC・BR）で参照する
- 計画の正本は `docs/development/bouquet/learning_development_plan.md`。Unit と依存 DAG もここにある
- 検証する性質には要求 ID（INV-xx・L-xx）を振り、コードの `ensuring`・TLA+ の不変式・テスト名に同じ ID を書く
- 要件の未確定事項に触れる設計は、選択肢を形式モデルで比べてから人が決め、ADR に残す

## Walking Skeleton

- Bolt 1 は出荷日算出（INV-02）だけを、Scala 3 + Stainless + ScalaTest + scalafmt + GitHub Actions の全段に通す。動いたらバージョンを ADR に固定する

## Testing Posture

- ドメイン層は純粋関数と不変データだけで書き、副作用は application 層より外に置く
- 証明できる性質は `require`・`ensuring` を先に書き、失敗（検証不能）を確かめてから実装する
- TLA+・SPIN で見つけた反例は、ScalaTest（ScalaCheck の性質を含む）のテストケースにして残す

## Guard Policy

## Deployment

- 本番運用・実決済・画面は対象外。デプロイは行わない

## Code Style

- Scala のコーディングは k2works/grokkingfp-excersice のガイド（docs/article/scala/、app/scala/ の build.sbt・.scalafmt.conf）に準拠する。計画の 2.1 節に要点がある
- scalafmt の設定は grokkingfp-excersice の `.scalafmt.conf` と同じにし、`scalafmtCheckAll` が通らないコードはマージしない
- テストは ScalaTest + scalatestplus の ScalaCheck で書く
- 例外・`null`・`var` を使わない。失敗は `Either` とエラーの ADT（`sealed trait`）で返す
- 検証対象のコードは Stainless が扱える型（`BigInt`、`stainless.collection.List` など）で書く

## Forbidden

- 検証が通らない関数に、検証報告書へ記録しないまま `@extern`・`@ignore`・`@opaque` を付けること
- モデル検査の結果を、探索した範囲（単品数・受注数・日数）を書かずに報告すること

## Mandated

- 各 Bolt の終わりに、`knowledge/documents/bouquet/` の 4 文書（ADR 要旨・仮定一覧・検証結果の要約・学び）を正本に合わせて更新する
- 各 Bolt の終わりに、検証報告書の該当行（対象・前提・ツールとバージョン・結果・証跡・未検証範囲）を更新する
- 承認ゲートでは、AI が書いた事前条件・事後条件・不変式を人が自分の言葉で説明できることを確かめる

## Corrections

- 失敗するテストを先に書く順は Bolt 3・4・5 で守れなかった。Red は事後条件の INVALID でもよいと読み、承認ゲートで先に書いたかを確かめる（Bolt 5 のふりかえり）
- 並行・購読のテストは「最初の出力を待ってから動かす」+ timeout にする。fs2 の `take(2)` は購読前に追記が済むと終わらない（Bolt 7、CI で 20 分止まった）
- 終わらない Stainless の証明は 5 分で打ち切り、小さな補題に分ける（Bolt 4）
- 要件定義への追記は決定内容と ADR へのリンクだけを、別 PR で出す（A-43）
- 知識の索引: `knowledge/aidlc-shared/booster-guides.md` の「花束問題の知識」。Bolt の終わりに ADR・仮定・検証結果・学びの 4 文書を更新する
