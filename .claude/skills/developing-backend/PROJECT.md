# developing-backend — getting-started-formal-methods 固有の設定

SKILL.md は言語非依存の手順です。本プロジェクトでの値はこのファイルを正とします。

## 対象

- アプリケーション: `apps/bouquet/`（sbt プロジェクト、Scala 3）
- 計画: `docs/development/bouquet/learning_development_plan.md`（Unit・Bolt・要求 ID）
- 業務ルールの正本: k2works/case-study-bouquet-ai-dlc の `docs/requirements/bouquet/requirements_definition.md`

## コーディング規約

- k2works/grokkingfp-excersice のガイド（`docs/article/scala/`、`app/scala/` の `build.sbt`・`.scalafmt.conf`）に準拠する。要点は計画の 2.1 節
- Scala 3.6.4、sbt 1.10.11、`scalacOptions ++= List("-unchecked", "-deprecation", "-explain")`
- `.scalafmt.conf` は grokkingfp-excersice と同じにする
- テストは ScalaTest + scalatestplus の ScalaCheck（MUnit は使わない）
- 例外・`null`・`var` を使わない。失敗は `Either` とエラーの ADT（`sealed trait`）で返す

## インサイドアウトの読み替え

- 最内層はドメイン層（`apps/bouquet/domain`）の純粋関数と Decider。ここは Stainless で検証できる型（`BigInt`、`stainless.collection.List` など）で書く
- 証明できる性質は `require`・`ensuring` を先に書き、検証が失敗することを確かめてから実装する（TDD の Red に当たる）
- 性質の名前には要求 ID（INV-xx・L-xx）を入れ、テスト名・TLA+ の不変式と揃える

## コマンド（Bolt 1 で確定して書き足す）

| 用途 | コマンド |
| :--- | :--- |
| 開発環境 | 未確定（`nix develop .#scala` 相当を flake.nix に足す） |
| テスト | 未確定（`sbt test`） |
| フォーマット確認 | 未確定（`sbt scalafmtCheckAll`） |
| Stainless 検証 | 未確定 |
| TLC | 未確定 |
| SPIN | 未確定 |

## 規律

形式手法の規律（未検証範囲の記録、`@extern` などの扱い、モデル検査の範囲の明記）は `aidlc/spaces/default/memory/project.md` を正とする。
