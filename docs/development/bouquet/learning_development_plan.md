---
type: Plan
title: "学習・開発計画 - 花束問題で学ぶ Scala × 形式手法（AI-DLC 版）"
description: "フレール・メモワール WEB ショップ（花束問題）の受注・在庫・発注・出荷を題材に、Scala・Stainless・TLA+・SPIN を 12 週間で学ぶ計画。AI-DLC の Unit・Bolt に沿って進める。"
tags: [plan, formal-methods, ai-dlc]
status: draft
generated: { by: claude-code/claude-opus-5-5, at: 2026-12-20T06:40:00Z }
sources:
  - resource: "Verified Commerce — Scala × 形式手法 学習プロジェクト計画書（元の学習計画、プロジェクトの共有ファイル）"
  - resource: https://github.com/k2works/case-study-bouquet-ai-dlc/blob/main/docs/requirements/bouquet/requirements_definition.md
  - resource: https://github.com/k2works/case-study-bouquet-ai-dlc/blob/main/docs/strategy/inception_deck.md
  - resource: https://github.com/k2works/grokkingfp-excersice/tree/main/docs/article/scala
---

# 学習・開発計画 - 花束問題で学ぶ Scala × 形式手法（AI-DLC 版）

## 1. プロジェクト概要

セーフティクリティカル開発で培われた形式手法を業務システムに応用し、花束 WEB ショップの受注・在庫・発注・出荷の正しさを、根拠とともに説明できるプロトタイプを作ります。

元の学習計画（Verified Commerce、題材は田中製麺）の技術スタック・12 週間の流れ・検証の考え方はそのまま残し、題材を [花束問題のケーススタディ](https://github.com/k2works/case-study-bouquet-ai-dlc) に差し替えます。プロジェクトの基本構造は claude-code-booster（`npx boost`）で作り、進め方は booster の AI-DLC 運用と AI-DLC テンプレート（`aidlc/`）に合わせて、Intent → Unit → Bolt の単位で計画・承認・構築を回します。

| 項目 | 内容 |
| :--- | :--- |
| 期間 | 12 週間（週 7 時間、合計 84 時間の仮設定） |
| 形態 | 個人開発、プログラミング経験者向け |
| 題材 | フレール・メモワール WEB ショップ（花束問題 V1.2） |
| 要件の正本 | case-study-bouquet-ai-dlc の [要件定義](https://github.com/k2works/case-study-bouquet-ai-dlc/blob/main/docs/requirements/bouquet/requirements_definition.md)（本書は要件を写さず、ID で参照する） |
| 最初の目標 | Scala と Stainless による在庫引当・在庫推移ライブラリ |
| 対象外 | 本番運用、安全認証、実決済、画面（UI）、完全な分散システム |

### 1.1 なぜ花束問題が形式手法の題材に向いているか

- **期限つきの在庫**: 単品は入荷から品質維持日数を超えると廃棄対象になります（BR-06）。「期限切れのロットを花束に使わない」は、事前条件・事後条件で書ける典型的な安全性です
- **日付の計算規則**: 出荷日 = 届け日の前日（BR-02）、入荷予定日 ≥ 発注日 + リードタイム（BR-07）は、純粋関数として証明できます
- **導出される在庫推移**: 在庫推移は保存せず、在庫・発注・受注・商品構成から求めます（情報モデル）。Event Sourcing の Read Model と、性質ベーステストの対象にそのままなります
- **競合する操作**: 同じ単品を、新規の受注と届け日変更が同時に引き当てます。二重引当や在庫不足のまま変更が確定する反例は、TLA+・SPIN で探す価値があります
- **未確定事項がある**: 要件定義の未確定事項（キャンセル、在庫不足時の受注、分割入荷など）は、形式モデルで選択肢を比べてから決められます

### 1.2 元の計画からの主な変更

| 元の計画（田中製麺） | 本計画（花束問題） | 理由 |
| :--- | :--- | :--- |
| Order / Inventory / Payment / Shipment | Product / Order / Inventory / Purchase / Shipment | 花束問題は決済をスコープ外とする（BR-09）。代わりに発注・入荷が中心の業務になる |
| 決済の不変条件（INV-03・04・08・11） | 発注・入荷・品質維持期限・届け日変更の不変条件 | 題材の業務ルールに合わせる |
| 在庫は数量 1 つ | 在庫は入荷日と品質維持期限をもつロットの集まり | BR-06 と情報モデル「在庫」に合わせる |
| 週ごとの WBS | 週ごとの学習テーマ × Unit・Bolt | AI-DLC の単位で計画・承認する |

## 2. 技術スタック

| 領域 | 技術 |
| :--- | :--- |
| 言語・ビルド | Scala 3 / sbt |
| 設計 | Functional DDD / Decider / Functional Core, Imperative Shell |
| アーキテクチャ | Event Sourcing / CQRS |
| 実装の形式検証 | Stainless |
| 設計のモデル検査 | TLA+ / TLC |
| 並行処理のモデル検査 | SPIN / Promela |
| テスト | ScalaTest / ScalaCheck（scalatestplus） |
| 副作用管理・ストリーム | Cats Effect / fs2 |
| API・永続化 | http4s / Doobie / PostgreSQL（拡張目標） |
| 環境・CI | Docker Compose / GitHub Actions |
| コーディング規約 | grokkingfp-excersice の Scala ガイド（2.1 節） |
| 開発の進め方 | claude-code-booster（`npx boost` の基本構造と Skills）+ AI-DLC テンプレート（`aidlc/spaces/default/`、aidlc-workflows 用） |

Stainless は v0.11 系が出ています。Stainless が対応する Scala 3 のバージョンと sbt プラグインの組み合わせは、第 1 週のウォーキングスケルトンで確かめて固定し、ADR に残します。

### 2.1 Scala のコーディング規約

Scala のコーディングは [grokkingfp-excersice](https://github.com/k2works/grokkingfp-excersice) のガイド（`docs/article/scala/` の解説記事と `app/scala/` の構成）に準拠します。

| 項目 | grokkingfp-excersice の基準 | 本プロジェクトでの扱い |
| :--- | :--- | :--- |
| Scala・sbt | Scala 3.6.4、sbt 1.10.11 | 既定はこれに合わせる。Stainless を有効にする `apps/bouquet/domain` だけは、Stainless が対応する Scala 3 のバージョンを使う場合がある（第 1 週に ADR で決める） |
| コンパイラオプション | `-unchecked -deprecation -explain` | 全モジュールに付ける |
| フォーマッタ | scalafmt 3.9.4（`runner.dialect = scala3`、`maxColumn = 120`、`align.preset = most`、`rewrite.rules = [RedundantParens, SortImports, PreferCurlyFors]` ほか） | `.scalafmt.conf` をそのまま写し、CI で `scalafmtCheckAll` を回す |
| テスト | ScalaTest 3.2.19 + scalatestplus の ScalaCheck | MUnit ではなくこちらを使う。性質ベーステストは `ScalaCheckPropertyChecks` で書く |
| 副作用 | cats-effect 3.6.0、fs2 3.11.0 | application 層より外で使う |
| 開発環境 | `nix develop .#scala`（JDK 21、sbt、Scala 3、Metals） | 同じ flake を使う |

書き方の原則（ガイドの各 Part のキーポイント）:

- **純粋関数と参照透過性**（Part I）: ドメイン層の関数は同じ入力に同じ出力を返し、副作用を持たない。これは Stainless で検証できる条件でもある
- **イミュータブルデータと高階関数**（Part II）: `var` と可変コレクションを使わず、`map`・`filter`・`foldLeft`・`flatMap`・`for` 内包表記で組み立てる
- **Option・Either と ADT**（Part III）: 例外と `null` を使わず、失敗は `Either[エラーの ADT, A]` で返す。ドメインの型は `case class`（直積型）と `sealed trait`・`enum`（直和型）で表し、パターンマッチは網羅させる
- **IO で副作用を記述する**（Part IV）: 入出力・時刻・乱数は `IO` に包み、純粋な計算と分ける
- **並行処理は Ref・Fiber・parSequence**（Part V）: 共有状態は `Ref[IO, A]` に置く。SPIN で検査した排他の設計を、この形で実装する
- **外部依存は trait で抽象化し、Resource で管理する**（Part VI）: Event Store や DB は `DataAccess` のような trait にし、テストではスタブに差し替える。不変条件はプロパティベーステストで確かめる

Stainless で検証するコードは、Stainless が扱える型（`BigInt`、`stainless.collection.List`、`stainless.lang.Option`・`Either` など）で書きます。考え方は上の原則と同じで、標準ライブラリの型を Stainless の型に置き換えるだけです。

## 3. AI-DLC での進め方

### 3.1 プロジェクトの基本構造とテンプレート

基本構造は claude-code-booster の `npx boost` で展開し、`building-project` スキルの手順でプロジェクト名の置換と領域ごとの初期コミットを済ませています。構成は [case-study-bouquet-ai-dlc](https://github.com/k2works/case-study-bouquet-ai-dlc) と同じで、プロジェクト識別子も同じ `bouquet` を使います。

| 置き場所 | 内容 | 本プロジェクトでの使い方 |
| :--- | :--- | :--- |
| `CLAUDE.md`・`AGENTS.md`・`.claude/` | booster の実行ガイドライン、AI-DLC の原則、Skills、XP エージェント | Claude Code での日々の作業はこれに従う。`npx boost --update` で上書きされるので、固有の記述は `PROJECT.md` に置く |
| `.claude/skills/developing-backend/PROJECT.md` | Scala・Stainless・TLA+・SPIN の実際のパスとコマンド | Bolt 1 で確定した値を書き足す |
| `docs/<カテゴリ>/bouquet/` | 要件・設計・開発・運用・ADR・ジャーナル・レビュー | 本計画は `docs/development/bouquet/` に置く |
| `apps/bouquet/` | アプリケーション（sbt プロジェクト） | 8 章の構成で作る |
| `ops/`・`gulpfile.js`・`flake.nix`・`docker-compose.yml` | 運用タスク、開発環境 | ドキュメントのビルドと Lint に使う。Scala 用の Nix シェルは Bolt 1 で足す |

あわせて、aidlc-workflows を使う場合に備えて、booster の `generating-aidlc-template`（生成器 `lib/aidlc-template`）で作った `aidlc/` を置いています。

| 置き場所 | 内容 | 本プロジェクトでの使い方 |
| :--- | :--- | :--- |
| `aidlc/spaces/default/memory/team.md` | booster のチーム規律（TDD の三原則、Conventional Commits など） | そのまま使う |
| `aidlc/spaces/default/memory/project.md` | プロジェクト固有のルール | 形式手法の規律（要求 ID のトレース、未検証範囲の記録など）を書いた |
| `aidlc/spaces/default/knowledge/` | エージェント別の参照ガイドの索引とガイドの原本 | 第 1 週に `/aidlc knowledge sync` で文書カタログに登録する |
| `.aidlc-template.json` | 生成したファイルと振り分けの一覧 | テンプレートを更新するときの差分確認に使う |

エージェントの定義（`.claude/agents/aidlc-*`）と AI-DLC 同梱の知識（`.claude/knowledge/`）は編集しません。

### 3.2 Intent

> 花束 WEB ショップの在庫・受注・発注・出荷の業務ルールを、型・証明・モデル検査・性質ベーステストで検証し、どの性質がどの範囲で保証されているかを説明できる状態にする。あわせて、それぞれの形式手法を自分で使えるようになる。

### 3.3 Unit 分解と依存 DAG

Unit は花束問題の業務（ビジネスコンテキスト）に合わせて切ります。UI は対象外なので、各 Unit はドメイン層（Decider）と、必要に応じて検証モデルで構成します。

| Unit | 責務 | 主なユースケース・業務ルール | 主な検証手段 |
| :--- | :--- | :--- | :--- |
| `unit-product` | 単品（品質維持日数・購入単位・リードタイム・仕入先）と商品構成 | BUC-01・02、BR-04・05 | 型、Stainless |
| `unit-order` | 受注の受付と状態（受注済 → 出荷済）、出荷日の算出 | BUC-03、BR-01・02 | 型、Stainless、TLA+ |
| `unit-inventory` | ロット単位の在庫、引当、在庫推移の導出 | BUC-06、BR-06 | Stainless、ScalaCheck |
| `unit-purchase` | 発注と入荷、入荷予定の反映 | BUC-07・08、BR-07・08 | Stainless、TLA+ |
| `unit-shipment` | 出荷対象の抽出、結束に使う単品の消費 | BUC-09、BR-03 | Stainless、TLA+ |
| `unit-delivery-change` | 届け日変更の可否判定と確定 | BUC-04 | TLA+、SPIN、ScalaCheck |

```mermaid
flowchart LR
    P[unit-product] --> O[unit-order]
    P --> I[unit-inventory]
    PU[unit-purchase] --> I
    O --> I
    O --> S[unit-shipment]
    I --> S
    O --> D[unit-delivery-change]
    I --> D
    P --> PU
```

順序を変えたいときは、Bolt 計画ではなくこの依存 DAG を直します。

### 3.4 Bolt 計画

| Bolt | 含める Unit | 完了条件 | 確かめたい仮説 |
| :--- | :--- | :--- | :--- |
| Bolt 1（ウォーキングスケルトン） | `unit-order` の出荷日算出だけ | `shipDate` が Stainless で証明され、ScalaTest・scalafmt と一緒に GitHub Actions で回る | Scala 3 + Stainless + sbt + CI の組み合わせが動き、AI の出力品質でゲート密度を決められる |
| Bolt 2 | `unit-product` | 値オブジェクトと商品構成が不正な値を作れない | 型で不正な状態を減らせる範囲がわかる |
| Bolt 3 | `unit-order` | Decider で受注の decide/evolve が動き、INV-02・03・09 を満たす | Decider の形が Stainless の検証対象として扱える |
| Bolt 4 | `unit-inventory` | 引当と在庫推移が INV-01・06・07・12 を満たす（証明またはテスト） | ロット単位の在庫を Stainless で扱える大きさに保てる |
| Bolt 5 | `unit-purchase` | 発注・入荷が INV-04・05 を満たす | 日付と倍数の制約は SMT で自動証明できる |
| Bolt 6 | `unit-shipment`・`unit-delivery-change` | TLA+ と SPIN で INV-08・10・11・15 を検査し、見つけた反例を修正して再検査する | 設計段階の反例が実装の Decider の修正につながる |
| Bolt 7 | 横断（Event Sourcing・CI・報告書） | イベント列から状態と在庫推移を復元し、検証報告書に未検証範囲を書く | 検証結果を一覧で説明できる |

各 Bolt の前に、Unit ごとのステップ計画（チェックボックス付き）を `docs/development/bouquet/bolt_<番号>_plan.md` に書き、承認（Plan Approval）を受けてからコードを書きます。

## 4. 12 週間の WBS

| 週 | 工数 | 学習テーマ | Bolt・Unit | 成果物 | 主な要求 ID |
| ---: | ---: | :--- | :--- | :--- | :--- |
| 1 | 7h | Scala 3 の基本構文、純粋関数（Grokking 第 1・2 章）、Stainless・CI の試行、AI-DLC の Inception | Bolt 1 | 要求 ID 一覧、Unit 分解の承認、出荷日算出の証明、CI | INV-02 |
| 2 | 7h | イミュータブルデータ、高階関数、flatMap・for 内包表記（第 3〜5 章） | Bolt 2 | 単品・商品構成・数量・日付の値オブジェクト、花束 1 つに必要な単品数量の計算 | INV-03 |
| 3 | 7h | Option・Either・ADT（第 6・7 章）、Functional DDD、値オブジェクト、集約 | Bolt 3 | 受注集約（1 受注 = 1 届け先 = 1 商品） | INV-03 |
| 4 | 7h | Decider、Command、Event、State | Bolt 3 | 受注の decide/evolve、イベント定義 | INV-09 |
| 5 | 7h | ScalaCheck、Generator、Shrinking | Bolt 4 | 在庫推移の導出と性質ベーステスト | INV-12・13 |
| 6 | 7h | Stainless、require、ensuring、SMT | Bolt 4 | ロット引当（期限切れを使わない、総量を保存する）の証明 | INV-01・06・07 |
| 7 | 7h | Stainless、補題、不変条件の保存 | Bolt 5 | 発注数量・入荷予定日の証明、decide/evolve が不変条件を保存する補題 | INV-04・05 |
| 8 | 7h | TLA+、TLC、Safety、Liveness | Bolt 6 | 受注 → 出荷・発注 → 入荷・届け日変更のモデル、未確定事項 3・5 の比較 | INV-08・09・11・L-01・L-02 |
| 9 | 7h | SPIN、Promela、排他制御 | Bolt 6 | 新規受注と届け日変更が同じロットを引き当てる反例と修正 | INV-10・15 |
| 10 | 7h | Event Sourcing、CQRS、楽観的排他、IO と fs2 Stream（第 8・9 章） | Bolt 7 | インメモリ Event Store、在庫推移の Read Model、バージョンによる排他 | INV-13・14 |
| 11 | 7h | Ref・Fiber・parSequence（第 10 章）、Resource・DataAccess の抽象化（第 11 章）、http4s、Doobie | Bolt 7（拡張） | 受注・在庫推移の API と DB の試作 | — |
| 12 | 7h | CI、スタブとプロパティベーステスト（第 12 章）、障害テスト、検証結果の整理 | Bolt 7 | 完成プロトタイプ、検証報告書、ふりかえり | 全件 |

### 進捗チェックリスト

- [x] 第 1 週の成果物・学習記録をレビュー（Bolt 1 の承認ゲート）
- [x] 第 2 週の成果物・学習記録をレビュー（Bolt 2 の承認ゲート）
- [x] 第 3 週の成果物・学習記録をレビュー（Bolt 3 の承認ゲート）
- [x] 第 4 週の成果物・学習記録をレビュー（Bolt 3 の承認ゲート）
- [x] 第 5 週の成果物・学習記録をレビュー（Bolt 4 の承認ゲート）
- [x] 第 6 週の成果物・学習記録をレビュー（Bolt 4 の承認ゲート）
- [x] 第 7 週の成果物・学習記録をレビュー（Bolt 5 の承認ゲート）
- [x] 第 8 週の成果物・学習記録をレビュー（Bolt 6 の承認ゲート）
- [x] 第 9 週の成果物・学習記録をレビュー（Bolt 6 の承認ゲート）
- [x] 第 10 週の成果物・学習記録をレビュー（Bolt 7 の承認ゲートで承認、2026-12-21）
- [x] 第 11 週の成果物・学習記録をレビュー（Bolt 7 の承認ゲートで承認、2026-12-21）
- [x] 第 12 週の成果物・学習記録をレビュー（Bolt 7 の承認ゲートで承認、2026-12-21）

## 5. マイルストーン

| 時期 | 完了条件 |
| :--- | :--- |
| 第 1 週 | ウォーキングスケルトン（Scala 3 + Stainless + ScalaTest + scalafmt + CI）が動き、バージョンを ADR に固定した |
| 第 4 週 | 純粋関数による商品・受注のモデルが Decider として動く |
| 第 7 週 | 在庫引当と発注の主要な検証条件が証明される |
| 第 9 週 | モデル検査で二重引当の反例を再現し、修正後に再検査する |
| 第 12 週 | プロトタイプ、CI、検証報告書を完成させる |

## 6. 業務不変条件・検証計画

要求 ID は本プロジェクトで振ります。出典欄は花束問題の要件定義の ID です。

| ID | 要求 | 出典 | 主な検証手段 |
| :--- | :--- | :--- | :--- |
| INV-01 | ロットの在庫数量が負にならない | 情報モデル「在庫」 | Stainless |
| INV-02 | 出荷日は届け日の前日である | BR-02 | Stainless |
| INV-03 | 1 受注は 1 届け先・1 商品で、注文数量は正である | BR-01 | Scala の型・Stainless |
| INV-04 | 発注数量は購入単位の正の倍数である | BR-07 | Stainless |
| INV-05 | 入荷予定日は発注日 + リードタイム以降である | BR-07 | Stainless |
| INV-06 | 出荷日に品質維持期限を過ぎているロットを引き当てない | BR-06 | Stainless |
| INV-07 | 引当の前後で、単品ごとの在庫総量（利用可能 + 引当済）が変わらない | 在庫推移の構成要素 | Stainless |
| INV-08 | 出荷済の受注は届け日を変更できない | 受注の状態遷移 | TLA+・Stainless |
| INV-09 | 受注済の受注だけが出荷でき、同じ受注は 2 回出荷されない | 受注の状態遷移 | TLA+・ScalaCheck |
| INV-10 | 同じロットの同じ数量が、2 つの受注に二重に引き当てられない | 届け日変更・受注の業務フロー | SPIN・TLA+ |
| INV-11 | 届け日変更は、変更後の出荷日に花材が足りる場合だけ確定する | 業務ルール「変更後の出荷日に花材が足りる」 | TLA+・ScalaCheck |
| INV-12 | 任意の日の予定在庫 = 現在の在庫 + 入荷予定 − 出庫予定 − 廃棄予定 | 在庫推移の構成要素 | ScalaCheck・Stainless（補題） |
| INV-13 | 同じ初期状態とイベント列から、同じ状態と在庫推移を復元できる | — | ScalaCheck |
| INV-14 | 同じコマンドを再送しても二重に処理されない | — | TLA+・ScalaCheck |
| INV-15 | モデル化した並行処理（受注・届け日変更・出荷）でデッドロックしない | — | SPIN |
| L-01 | 受注済の受注は、出荷日が来ればいずれ出荷済になる（公平性の仮定のもと） | 受注の状態遷移 | TLA+（Liveness） |
| L-02 | 発注済の発注は、いずれ入荷済になる（公平性の仮定のもと） | 発注の状態遷移 | TLA+（Liveness） |

各要求について、検証対象、前提、結果、反例、未検証範囲を記録します。モデル検査の結果は、探索したモデルの範囲（単品数・受注数・日数）に限られます。

### 6.1 要件定義の未確定事項との関係

形式モデルは、要件の未確定事項を決める材料にもなります。選択肢ごとにモデルを書き、どの不変条件が壊れるかを比べてから、人が決めます。決めた内容は ADR に残し、case-study-bouquet-ai-dlc の要件定義にも反映を依頼します。

| 未確定事項（要件定義の番号） | 形式モデルで比べること | 関係する ID |
| :--- | :--- | :--- |
| 3. 受注のキャンセル | キャンセル状態を足したとき、取消済の受注を出荷しない・引当を戻すが保たれるか | INV-09・10（キャンセル採用時は INV-16 を追加） |
| 5. 注文時に花材が足りない場合 | 「受け付けない」と「受け付けて発注で補う」で、INV-06・11 と L-01 がどう変わるか | INV-06・11・L-01 |
| 9. 分割入荷・数量違い | 入荷を複数回にしたとき、発注の状態と INV-04・L-02 が保たれるか | INV-04・L-02 |

## 7. 最初の実装：ロットの引当

元の計画の `reserve` を、花束問題のロット（入荷日・品質維持期限つき）に合わせた形です。説明用のスケッチで、Stainless での検証は未実施です。第 6 週にここから始めます。

> Bolt 4 の実装では、`Lot` に `available` と `reserved`（引当済）を持たせ、期限の昇順は証明の前提にせず、`evolve` は全域関数にした（[ADR 0004](../../adr/bouquet/0004-lot-inventory-in-stainless.md)）。以下は概念の説明として残す。

```scala
import stainless.lang._
import stainless.collection._

// 日付は検証しやすいように通算日（BigInt）で表す
case class Lot(quantity: BigInt, expiresOn: BigInt) {
  require(quantity >= 0)
}

// 出荷日に使えるロットか（BR-06）
def usableOn(lot: Lot, shipDate: BigInt): Boolean =
  lot.expiresOn >= shipDate

def usableTotal(lots: List[Lot], shipDate: BigInt): BigInt = lots match {
  case Nil()        => BigInt(0)
  case Cons(l, ls)  => (if (usableOn(l, shipDate)) l.quantity else BigInt(0)) + usableTotal(ls, shipDate)
}.ensuring(_ >= 0)

// 期限の近いロットから順に引き当てる（lots は期限の昇順を前提とする）
def allocate(lots: List[Lot], shipDate: BigInt, need: BigInt): List[Lot] = {
  require(need >= 0)
  require(need <= usableTotal(lots, shipDate))
  decreases(lots)
  lots match {
    case Nil() => Nil()
    case Cons(l, ls) =>
      if (!usableOn(l, shipDate) || need == 0) Cons(l, allocate(ls, shipDate, need))
      else if (l.quantity >= need) Cons(Lot(l.quantity - need, l.expiresOn), ls)
      else Cons(Lot(0, l.expiresOn), allocate(ls, shipDate, need - l.quantity))
  }
}.ensuring(res =>
  usableTotal(res, shipDate) == usableTotal(lots, shipDate) - need  // INV-07 の一部
)
```

- INV-01 は `Lot` の `require` で、INV-06 は `usableOn` で表します
- 事前条件を満たさない外部入力（在庫不足の受注など）は、アプリケーション境界で拒否します。拒否の仕方は未確定事項 5 の決定に従います
- 「引当済」をどう持つか（ロットから差し引くか、引当イベントとして持つか）は、Bolt 4 の機能設計（3.1）で決めます

### 7.1 Decider の基本形

> Bolt 3 の実装では、汎用 `trait Decider` ではなく具象の `object OrderDecider` にした（`evolve` の事前条件と trait が Stainless で両立しないため。[ADR 0003](../../adr/bouquet/0003-decider-shape-in-stainless.md)）。`Destination` は識別子（`DestinationId`）、コマンドは `PlaceOrder` と `Ship` で、`ChangeDeliveryDate` は Bolt 6。以下は概念の説明として残す。

```scala
// 概念上のインターフェース
trait Decider[S, C, E, Err] {
  def decide(state: S, command: C): Either[Err, List[E]]
  def evolve(state: S, event: E): S
}

// 受注の例（unit-order）
sealed trait OrderCommand
object OrderCommand {
  case class PlaceOrder(orderId: OrderId, product: ProductId, destination: Destination, deliveryDate: Day, message: String)
      extends OrderCommand
  case class ChangeDeliveryDate(orderId: OrderId, newDate: Day) extends OrderCommand
  case class Ship(orderId: OrderId)                             extends OrderCommand
}

sealed trait OrderEvent
object OrderEvent {
  case class OrderPlaced(orderId: OrderId, product: ProductId, deliveryDate: Day, shipDate: Day) extends OrderEvent
  case class DeliveryDateChanged(orderId: OrderId, newDate: Day, newShipDate: Day)              extends OrderEvent
  case class OrderShipped(orderId: OrderId)                                                    extends OrderEvent
}

// 失敗は例外ではなく ADT で返す（Grokking 第 7 章）
sealed trait OrderError
object OrderError {
  case class AlreadyShipped(orderId: OrderId)              extends OrderError
  case class InsufficientStock(orderId: OrderId, on: Day) extends OrderError
}
```

実際の検証対象には、Stainless が扱える型とコレクションを使います。`evolve` には、適用できるイベントの条件（例：出荷済の受注に `DeliveryDateChanged` は来ない）を事前条件として書きます。

### 7.2 TLA+ モデルの出発点

第 8 週に書くモデルの骨組みです。状態は要件定義の状態モデルに合わせます。

```tla
VARIABLES orderState, stock, reserved
OrderStates == {"受注済", "出荷済"}

ChangeDate(o, d) ==
  /\ orderState[o] = "受注済"           \* INV-08
  /\ Available(d - 1) >= Need(o)         \* INV-11
  /\ ...

NoDoubleAllocation == \A l \in Lots : reserved[l] <= stock[l]   \* INV-10
```

## 8. リポジトリ構成

```text
getting-started-formal-methods/      # npx boost で展開した基本構造
├── CLAUDE.md・AGENTS.md・.claude/   # booster の実行ガイドラインと Skills
├── aidlc/spaces/default/            # AI-DLC テンプレート（aidlc-workflows 用のルールと知識）
├── apps/
│   └── bouquet/                     # sbt プロジェクト（ルートに build.sbt・.scalafmt.conf）
│       ├── domain/                  # 検証対象の純粋なドメイン層（Stainless を有効にする）
│       │   ├── product/
│       │   ├── order/
│       │   ├── inventory/
│       │   ├── purchase/
│       │   └── shipment/
│       ├── application/             # Decider の合成、Event Store（インメモリ）
│       ├── api/                     # http4s・Doobie（拡張目標）
│       └── verification/
│           ├── tla/                 # TLA+ モデルと TLC の設定
│           └── spin/                # Promela モデル
├── docs/
│   ├── development/bouquet/         # 本計画、Bolt 計画とステップ計画、検証報告書
│   ├── design/bouquet/              # 要求 ID 一覧、ドメインモデル、検証モデルの説明
│   ├── adr/bouquet/                 # バージョン固定などの判断
│   ├── journal/bouquet/             # 週ごとの学習記録
│   └── review/bouquet/              # 承認ゲートのレビュー記録
├── ops/・gulpfile.js                # 運用タスク（booster）
├── .github/workflows/               # booster の mkdocs・Docker に、sbt・TLC・SPIN のジョブを足す
├── flake.nix・docker-compose.yml
└── README.md
```

検証用の Scala コードと実装コードは、可能な限り同じものにします。`apps/bouquet/` の中は論理構成案で、sbt の標準ソース配置と Stainless プラグインの制約に合わせて第 1 週に調整します。ディレクトリの新設は、各 Bolt のステップ計画で承認を取ってから行います。

## 9. 学習教材

| 教材 | 対象週 |
| :--- | :--- |
| Grokking Functional Programming（Michał Płachta）と [grokkingfp-excersice の Scala 解説](https://github.com/k2works/grokkingfp-excersice/tree/main/docs/article/scala) | 1–4・10–12（コーディング規約の正本） |
| Functional Programming in Scala, Second Edition | 1–2（補助） |
| Domain Modeling Made Functional（Scott Wlaschin） | 3–4 |
| Practical TLA+（Hillel Wayne） | 8 |
| SPIN モデル検査 | 9 |
| 花束問題 V1.2 と case-study-bouquet-ai-dlc の要件定義 | 1・3・8（業務ルールの確認） |

公式・オンライン教材：

- [Scala](https://docs.scala-lang.org/)
- [Stainless](https://epfl-lara.github.io/stainless/)
- [Stainless GitHub](https://github.com/epfl-lara/stainless)
- [ScalaCheck](https://scalacheck.org/)
- [Learn TLA+](https://learntla.com/)
- [SPIN](https://spinroot.com/)
- [Cats Effect](https://typelevel.org/cats-effect/)
- [花束問題 V1.2](https://www.benkyoenkai.org/contents/Practice/Bouquet1-2)
- [aidlc-workflows](https://github.com/awslabs/aidlc-workflows)

## 10. リスク管理

AI-DLC のリスク台帳として扱い、Bolt のふりかえりで見直します。

| # | リスク | 対応策 |
| :--- | :--- | :--- |
| R-01 | 学習範囲が広すぎる | `unit-order`・`unit-inventory` と Stainless を優先する。`unit-purchase` の入荷と API・DB は削れる |
| R-02 | 環境構築・互換性（Scala 3 と Stainless の対応） | 第 1 週のウォーキングスケルトンで確かめ、バージョンを ADR に固定する |
| R-03 | 証明が困難（特にロットのリストと日付） | 小さな純粋関数から始め、Unknown・タイムアウトは検証報告書に記録する |
| R-04 | 状態爆発 | 単品 2 種・ロット 3 つ・受注 3 件・日数 4 日程度に限定し、範囲を報告書に書く |
| R-05 | モデルと実装の乖離 | 要求 ID とテストで照合する。TLA+ で見つけた反例は ScalaCheck のテストケースにする |
| R-06 | インフラに時間を取られる | インメモリを基本とし、API・DB は拡張目標とする |
| R-07 | 要件定義の未確定事項で設計が止まる | 形式モデルで選択肢を比べ、決まるまでは仮の選択を ADR に書いて進める |
| R-08 | AI が生成した証明・モデルを理解しないまま通す | 承認ゲートで、事前条件・事後条件・不変式を自分の言葉で説明できるまでマージしない |
| R-09 | grokkingfp-excersice の Scala 3.6.4 と、Stainless が対応する Scala のバージョンが合わない | 第 1 週に確かめ、合わなければ `apps/bouquet/domain` だけ Stainless の版に合わせる。他のモジュールは 3.6.4 のままにし、ADR に残す |

## 11. 完了条件

- [ ] `npx boost` の基本構造の上で、Bolt ごとの計画・終了報告を `docs/development/bouquet/` に残した
- [ ] `aidlc/` のテンプレートを `/aidlc knowledge sync` で登録し、承認ゲートで読まれていることを確かめた
- [ ] Scala で純粋なドメインモデル（商品・受注・在庫・発注）を実装した
- [ ] Decider による業務ロジックを実装した
- [x] ScalaCheck で在庫推移とイベント再生の性質をテストした
- [ ] Stainless で在庫引当・出荷日・発注の主要な不変条件を証明した
- [ ] TLA+ で受注・発注・届け日変更のプロセスをモデル検査した
- [ ] SPIN で二重引当の反例を発見・修正した
- [x] Event Sourcing で状態と在庫推移を復元した
- [x] CI でテスト・検証を自動化した
- [x] 検証報告書に未検証範囲を明記した

## 12. 検証報告書テンプレート

> 検証報告書は [verification_report.md](verification_report.md)（Bolt 7）。以下はテンプレート。

| 要求 ID | 対象・前提 | ツール・バージョン | 結果 | 証跡・反例 | 未検証範囲 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| INV-02 | 出荷日算出 | 未確定 | 未実施 | — | — |
| INV-07 | ロットの引当 | 未確定 | 未実施 | — | — |

## 13. 開発思想

本プロジェクトでは便宜上、Verification-Driven Development（検証を中心とした開発）と呼びます。AI-DLC の「AI が計画し、人が検証する」構図に重ねると、次の順になります。

1. DDD で業務知識を整理する（花束問題の要件定義を入力にする）
2. Scala の型で不正な状態を減らす
3. TLA+・SPIN で設計を検証する
4. Stainless で純粋な実装の正当性を検証する
5. ScalaTest・ScalaCheck で実装をテストする（TDD の三原則は変えない）
6. 結合テストで外部システムとの接続を確認する
7. 各承認ゲートで、人が仕様（事前条件・不変式・モデル）を理解して承認する

形式検証は、仕様と前提の範囲内での保証です。システム全体の安全認証を意味しません。
