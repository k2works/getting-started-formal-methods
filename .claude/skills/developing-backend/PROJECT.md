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

## コマンド（Bolt 1 で確定、ADR 0001）

| 用途 | コマンド |
| :--- | :--- |
| 開発環境 | `nix develop .#scala`（JDK 21、sbt、z3、cvc5、Metals） |
| sbt-stainless の取得 | `npx gulp stainless:setup`（初回とバージョン変更時。`FORCE=1` で取り直す） |
| Stainless 検証 | `npx gulp bouquet:verify`（`apps/bouquet` で `sbt compile`。検証が通らないとコンパイルが失敗する） |
| テスト | `npx gulp bouquet:test`（`sbt test`） |
| フォーマット確認 | `npx gulp bouquet:fmt-check`（`sbt scalafmtCheckAll scalafmtSbtCheck`） |
| CI と同じ一式 | `npx gulp bouquet:ci` |
| TLC | 未確定（Bolt 6） |
| SPIN | 未確定（Bolt 6） |

## モジュールと Scala の版（ADR 0001）

- `domain`: Stainless を有効にする。Scala は LARA 版 `3.11.0-RC1-bin-20261213-84c455a-NIGHTLY`
- `domain-test`: `domain` のテスト。プラグインはテストのコードを抽出できないので分けている。同じ LARA 版の Scala と `-experimental`
- sbt はビルド全体で 1.13.2
- 日付はドメイン層で `Day(value: BigInt)`（1970-01-01 からの日数）にし、`java.time.LocalDate` との変換は Stainless の外に置く

## 規律

形式手法の規律（未検証範囲の記録、`@extern` などの扱い、モデル検査の範囲の明記）は `aidlc/spaces/default/memory/project.md` を正とする。
