---
type: Plan
title: "Bolt 2 計画 - 単品・商品構成の値オブジェクト"
description: "unit-product の単品マスタと商品構成を、不正な値を作れない値オブジェクトとして実装し、花束 1 つ（N 個）に必要な単品数量の計算を Stainless で証明するまでのステップ計画。2026-12-20 に Plan Approval 済み（仮定 A-4〜A-7 は暫定のとおり）。"
tags: [plan, bolt, formal-methods, ai-dlc, value-object]
status: approved
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-20T07:40:00Z }
sources:
  - resource: learning_development_plan.md
  - resource: bolt_1_report.md
  - resource: ../../adr/bouquet/0001-scala-and-stainless-versions.md
  - resource: https://github.com/k2works/case-study-bouquet-ai-dlc/blob/main/docs/requirements/bouquet/requirements_definition.md
  - resource: https://github.com/k2works/grokkingfp-excersice/tree/main/app/scala
---

# Bolt 2 計画 - 単品・商品構成の値オブジェクト

## 1. Bolt ゴール

`unit-product` の単品マスタ（品質維持日数・購入単位・リードタイム・仕入先）と商品構成（単品と数量の組合せ）を、**不正な値を作れない値オブジェクト**として実装します。あわせて、受注数量から「必要な単品ごとの数量」を求める計算を Stainless で証明します。

**確かめたい仮説**: 型で不正な状態を減らせる範囲がわかる。具体的には、(1) 型・スマートコンストラクタ（`Either`）で防げる不正と、証明（`require`・`ensuring`）でしか防げない不正の境目はどこか、(2) Stainless の `List`・`Either` と規約の `scala.util.Either`・標準コレクションの違いをどう扱うか。

| 項目 | 内容 |
| :--- | :--- |
| 含める Unit | `unit-product` |
| 要求 ID | INV-03 のうち「注文数量は正である」と、商品構成が参照する数量の正（出典 BR-01・BR-04・BR-05）。単品・商品の登録は BUC-01・02 |
| 週 | 第 2 週（7h） |
| テスト戦略の水準 | Standard（例示テスト + 性質ベーステスト + 証明） |
| 完了条件 | 値オブジェクトの不正な入力が `Left` になり、必要数量の計算の事後条件が Stainless で Valid になり、CI が緑になる。CI が検証失敗で赤になることも確認済み |

### スコープ外

- 受注の集約・Decider（Bolt 3）。INV-03 の「1 届け先・1 商品」は受注の構造なので Bolt 3 で扱う
- 在庫・ロット・発注数量の検証（INV-01・04・05、Bolt 4・5）。`PurchaseUnit` は値として持つだけで、倍数の判定は Bolt 5
- 永続化・画面・登録ユースケースの入出力（UC-01・02 の画面）。Bolt 2 は純粋なドメイン層だけ
- 仕入先マスタの属性（仕入先名・連絡先）。`unit-product` では `SupplierId` だけを持つ

## 2. 設計の要点（3.1〜3.4 の簡略版）

| 段階 | 決めること | 案 |
| :--- | :--- | :--- |
| 機能設計 | 値オブジェクト | `ItemId`・`ProductId`・`SupplierId`（識別子）、`Quantity`（> 0）、`ShelfLifeDays`（> 0）、`PurchaseUnit`（> 0）、`LeadTimeDays`（≥ 0）。数値は `BigInt`（Bolt 1 の `Day` と同じ理由） |
| 機能設計 | 集約的なまとまり | `Item`（単品：`ItemId`・名前・`ShelfLifeDays`・`PurchaseUnit`・`LeadTimeDays`・`SupplierId`）、`Composition`（商品構成：`ProductId` と `ItemId`・`Quantity` の組の非空リスト）。BR-05 は `Item` が `SupplierId` を 1 つだけ持つ型で表す |
| 機能設計 | 不正な入力の扱い | 各値オブジェクトに `from(...): Either[ProductError, T]` を置く。`ProductError` は `sealed trait` の ADT（`NonPositiveQuantity`、`EmptyComposition`、`DuplicateItem` など）。コンストラクタ自体は `require` を持ち、Stainless では「`from` を通らない不正な生成」が証明できないことを確かめる |
| 機能設計 | 必要数量の計算 | `requiredItems(composition, bouquets: Quantity): List[(ItemId, Quantity)]`。事後条件は、結果の長さが構成の長さと等しいこと、各数量が `構成の数量 × 花束数` であること、各数量が正であること |
| NFR | 検証の時間 | CI 全体で 5 分以内を目標にする（Bolt 1 の方針を継続）。`List` の再帰を証明するので、`--timeout=30` で足りなければ補題に分ける |
| インフラ設計 | CI | 既存の `bouquet-scala.yml` をそのまま使う。変更しない |

境界の考え方: 外部入力（画面・API の値）は `from` で `Either` にして受け、`Right` の値だけがドメインの内側に入ります。内側の関数は事前条件（`require`）で正しさを前提にし、事後条件を証明します。この分担が実際に成り立つかが、仮説（1）の確かめどころです。

## 3. ステップ計画（`unit-product`）

人の確認が要るステップには **[確認]** を付けています。各ステップの完了時にチェックを付け、計画を変えるときは続ける前にもう一度承認を求めます。

### ステップ 0：持ち越し — CI が検証失敗で赤になることの確認

- [x] shipDate を意図的に壊したコミットを PR 4 に積み、`bouquet-scala` のチェックが赤になることと、反例が CI のログに出ることを確かめた（`postcondition` が INVALID、反例 `DeliveryDate(Day(0))`）
- [x] 壊したコミットを `git revert` で戻した（チェックが緑に戻ることは PR 4 の最新のチェックで確かめる）
- [x] Bolt 1 終了報告の「検証を壊したときに CI が赤になる」を更新した

### ステップ 1：スパイク — Stainless で `Either`・`List`・文字列をどう扱うか

- [x] `stainless.lang.Either`（`Left`・`Right`）と `stainless.collection.List` で、`from` と `requiredItems` の最小形が検証できるか、`domain` の中で試す
- [x] 規約の `scala.util.Either`・標準 `List` は Stainless の検証対象に使えるか（使えなければ、境界（`application`）で変換する方針にする）
- [x] 識別子と名前に `String` を使えるか。使いにくければ `ItemId(value: BigInt)` にして、名前は `Item` に持たせない（Bolt 2 では名前を省く）案を比べる
- [ ] **[確認]** 結果を ADR `docs/adr/bouquet/0002-value-objects-and-either-in-stainless.md` に書き、承認を受ける。規約との違いは ADR 0001 の例外として扱う

### ステップ 2：Red — 値オブジェクトの例示テスト

- [x] `QuantitySpec`・`ShelfLifeDaysSpec`・`PurchaseUnitSpec`・`LeadTimeDaysSpec`：正の値は `Right`、0 と負の値は `Left`（`LeadTimeDays` は 0 が `Right`）。境界値（0・1・-1）を入れる
- [x] `ItemSpec`：すべての属性が正しければ `Right(Item)`、どれか 1 つが不正なら `Left`。BR-05 は型（`SupplierId` が 1 つ）で満たされるので、テストは「仕入先を 1 つ指定した Item が作れる」ことだけ確かめる
- [x] `CompositionSpec`：空の構成は `Left(EmptyComposition)`、同じ単品が 2 回出る構成は `Left(DuplicateItem)`、数量 0 は `Left(NonPositiveQuantity)`（仮定 A-4・A-5 に従う）
- [x] テスト名に要求 ID（INV-03・BR-04・BR-05）を入れ、コンパイルが通らない・失敗することを確かめる

### ステップ 3：Green — 値オブジェクトとエラーの ADT

- [x] `domain/src/main/scala/bouquet/product/` に値オブジェクト・`ProductError`・`Item`・`Composition` を最小実装する（ステップ 1 で決めた型を使う）
- [x] ステップ 2 のテストが緑になり、Stainless の検証（`sbt compile`）が通ることを確かめる

### ステップ 4：Red — 必要数量の事後条件を先に書く

- [x] `requiredItems` の `ensuring`（長さ・各数量の積・各数量が正）を先に書き、本体を仮の値（構成をそのまま返す）にして、Stainless が Invalid（反例あり）を返すことを確かめる
- [x] 反例の出力を学習記録に残す

### ステップ 5：Green — 必要数量の計算

- [x] 再帰（または `map`）で実装し、Stainless が Valid になることを確かめる。再帰なら `decreases` を書く
- [x] 例示テスト：構成が（薔薇 3、かすみ草 1）で花束 2 個なら（6、2）。花束 1 個なら構成と同じ
- [x] 規約の `scala.util.Either`・標準 `List` との変換が必要なら、テスト側のヘルパーに置く（`domain` に置くと抽出で失敗するため）

### ステップ 6：性質ベーステスト

- [x] ScalaCheck の `Gen` を、ステップ 2 の `from` を通した値だけから作る（不正な値を直接生成しない）
- [x] 性質：任意の構成と花束数で、`requiredItems` の数量の総和が「構成の数量の総和 × 花束数」になる
- [x] 性質：`from` が `Right` を返す入力の集合と、`require` を満たす入力の集合が一致する（`from` と `require` の食い違いを検出する。仮説（1）の確認）
- [x] 生成する数量の範囲（例：1〜1000）を未検証範囲として記録する

### ステップ 7：Refactor とフォーマット

- [x] 値オブジェクトの重複（正の `BigInt` を包む型が 3 つ）を、ユビキタス言語を保ったまま整理できるか検討する。型を分ける価値（取り違えの防止）を優先し、共通化は型の区別が保てる場合だけにする
- [x] `sbt scalafmtAll` を当て、`scalafmtCheckAll` が通ることを確かめる（構造変更として別コミット）

### ステップ 8：ドキュメントの同期

- [x] `docs/design/bouquet/verification_requirements.md` に INV-03（Bolt 2 の範囲）の行を足す（検証対象・前提・結果・未検証範囲）
- [x] `docs/design/bouquet/unit_product_domain_model.md` に `unit-product` のドメインモデル（用語・型の対応表）を書く。要件定義の用語（単品・商品構成・品質維持日数・購入単位・リードタイム・仕入先）との対応を示す
- [x] 学習記録 `docs/journal/bouquet/` に第 2 週分を書く
- [x] `docs/development/bouquet/index.md` の Bolt 2 の行を更新する

### ステップ 9：承認ゲートと終了報告

- [ ] **[確認]** レビュー：`from` と `require` の役割分担、事後条件の意味、Stainless が保証する範囲と保証しない範囲を、自分の言葉で説明できるか（R-08）。記録は `docs/review/bouquet/bolt_2_gate_review.md`
- [ ] Bolt 2 の終了報告（ふりかえりを含む）を書き、仮説の答えと Bolt 3 への申し送り（Decider の型に値オブジェクトをどう使うか、`application` モジュールの版）を決める
- [ ] 学習・開発計画の進捗チェックリスト「第 2 週の成果物・学習記録をレビュー」にチェックを付ける

## 4. 新しく作るもの（Plan Approval の対象）

| 種類 | 対象 |
| :--- | :--- |
| 新規ファイル・ディレクトリ | `apps/bouquet/domain/src/main/scala/bouquet/product/`、`domain-test` の対応するテスト、ADR 0002、`unit-product` のドメインモデル文書、レビュー記録、終了報告 |
| 外部ライブラリ・ツール | なし（Bolt 1 で入れたものだけを使う） |
| 既存ファイルの変更 | `index.md`、`verification_requirements.md`、`learning_development_plan.md`（チェックリスト）、`bolt_1_report.md`（ステップ 0 の結果） |
| 一時的な変更 | ステップ 0 で `Shipping.scala` を壊すコミットを PR 4 に積み、同じ PR で戻す（最終的な差分は残らない） |

## 5. 仮定と未確定事項

要件定義に根拠が無いものは、仮定で埋めずにここに挙げます。**承認時に回答をお願いします。**

| # | 仮定・問い | 暫定の扱い | 確かめるステップ |
| :--- | :--- | :--- | :--- |
| A-4 | 1 つの商品構成に、同じ単品は 1 回だけ出る（数量は 1 行にまとめる） | `DuplicateItem` を `Left` にする。BR-04 は「単品と数量の組合せ」とだけ書き、重複の可否は未記載 | ステップ 2 の前 |
| A-5 | 商品構成の単品の数量は正の整数で、構成は空にできない（単品が 1 つ以上） | 0 と空を `Left` にする | ステップ 2 の前 |
| A-6 | 品質維持日数・購入単位は 1 以上、リードタイムは 0 以上の整数日・個数（当日入荷を許す）。上限は設けない | 上限は要件に無いので置かない（未検証範囲として記録） | ステップ 2 の前 |
| A-7 | 単品名・商品名の検証（空文字・長さ）は Bolt 2 のスコープ外 | ステップ 1 の結果次第で、名前を持たない案も検討 | ステップ 1 |

## 6. リスク

| リスク | 対応 |
| :--- | :--- |
| Stainless の `List`・`Either` と規約の標準ライブラリのずれ（R-09 の延長） | ステップ 1 のスパイクと ADR 0002 で先に決める。ずれは境界の変換で吸収する |
| 値オブジェクトの `require` が、`from` を通らない生成でも検証対象になり、呼び出し側すべてに証明が要る | 仮説（1）そのもの。ステップ 1 と 6 で、どこまで型で守れるかを記録する |
| 値オブジェクトが多く、証明より型の定義が中心になって学びが薄い | 必要数量の事後条件（ステップ 4・5）を Bolt の中心に置く |
| Stainless のリスト再帰の証明が通らない | 補題に分ける。時間を取りすぎたら、事後条件を弱めて Bolt 3 に持ち越す（その場合は計画を変えて再承認） |
