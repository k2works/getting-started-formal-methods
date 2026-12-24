---
type: Plan
title: "Bolt R-B 計画（Rust 版・第 2〜3 章：値オブジェクトと Decider）"
description: "Quantity などの値オブジェクト、Result、商品構成、受注の Decider（INV-03・09）を Rust に移す計画。承認待ち"
tags: [article, bouquet-formal-methods-rust, plan]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T01:50:00Z }
sources:
  - resource: bolt_ra_report.md
  - resource: bolt_ra_plan.md
---

# Bolt R-B 計画

状態: 承認済み（2026-12-24、k2works。`Quantity` の上限は推奨の案 (a)）。**ステップ 0 の結果で、設計の判断 3・4 と仮定 P-4・リスク R-B1・R-B2 を更新した**（下の「ステップ 0 の結果」）。

PR 21 のマージは、別に k2works の承認を待ちます。

## 目的と完了条件

Scala 版の第 2〜3 章（INV-03 数量は正、INV-09 出荷は多くて 1 回）を Rust に移し、**Rust の型と所有権で防げる範囲と、それでも証明やモデル検査が要る範囲**を実測で見せます。

| 完了条件 | 確かめ方 |
| :-- | :-- |
| 値オブジェクトと商品構成が Rust で動く | Scala 版の `ValueObjectSpec`・`ItemSpec`・`CompositionSpec`・`CompositionPropertySpec` に相当するテストが緑 |
| Decider（`decide`・`evolve`・`replay`）が動く | `PlaceOrderSpec`・`ShipOrderSpec`・`ChangeDeliveryDateSpec`・`OrderPropertySpec` に相当するテストが緑 |
| INV-03・INV-09 の保証を、道具ごとに**言える範囲つきで**書ける | Verus・Kani の検査が緑。誤実装（検査を外す）で落ちることを、各要求で確認 |
| 第 2〜3 章を写経できる | `gulp article:check --series=rust` と CI が緑。承認ゲートで k2works が手順をたどる |

## 先に分かっていること（この計画の根拠）

| 事実 | 出どころ | 影響 |
| :-- | :-- | :-- |
| Scala 版の `Quantity` は `BigInt`。`Composition.scale` は「数量 × 個数」を計算する | `product/Values.scala`・`Composition.scala` | Rust の整数には端があり、**掛け算が桁あふれする**。第 1 章の `i64::MIN` の続き |
| 型の不変条件は `require`（Stainless が全生成箇所で守らせる） | `Values.scala`・`Order.scala` | Rust の対応は「private なフィールド + コンストラクタ」。Verus の `type_invariant` で同じことが言えるかは **未確認**（ステップ 0 で調べる） |
| `Order` は「出荷日 + 1 = 届け日」を型の不変条件に持つ | `Order.scala` | Rust 版の `ship_date` は `Option` を返す（第 1 章）ので、`PlaceOrder` に**新しい失敗**（日付が範囲外）が生まれる |
| `OrderDecider.decide` の事後条件は「返したイベント列は、その状態に適用できる」 | `OrderDecider.scala` | Rust では `Vec<OrderEvent>`。Verus が `Vec`・`enum`・`match` をどこまで扱うかは **未確認** |
| 受注の状態は `Initial → Placed → Shipped` | `Order.scala` | **所有権（`self` を消費する遷移）で、型の上では二重出荷を書けなくできる**。ただしイベントから状態を再構成する（`replay`）と型の保証は消える。これが第 3 章の見せ場 |

## ステップ 0 の結果（実測。固定版 Verus 0.2026.12.23.ee52eac、2026-12-24）

| 調べたこと | 結果 |
| :-- | :-- |
| `enum`・`match`・`Vec`・`Result`・`Option` を持つ `decide` の事後条件（返したイベントは適用できる） | **証明できた**（5 verified） |
| private なフィールドと `#[verifier::type_invariant]` で、`Quantity` の「1 以上 100 万以下」を言う | **できた**。`new` の事後条件（`Some` ⇔ 範囲内）と、取り出す側で不変条件を使う `use_type_invariant` も通った |
| **INV-09（履歴が適用可能なら、出荷は多くて 1 回）を、`Seq` の再帰とリストの帰納で証明** | **できた**。履歴の長さの上限なし（Scala 版の Stainless の補題と同じ強さ）。Kani（長さ N 以下）より強い |
| `verus!` を書いた同じソースを、通常の `cargo`（安定版 rustc 1.97）で実行できるか | **できた**。`vstd`・`verus_builtin`・`verus_builtin_macros`（crates.io）を依存に足すと、`cargo run`・`cargo test` が通る（12 秒） |
| 同じソースを、`cargo kani` と `verus` に渡せるか | **どちらも通った**（Kani 成功、Verus 1 verified） |
| 「数量 × 個数」の桁あふれ（上限 100 万 × 100 万 = 10¹² は `u64` に収まる） | Verus は **そのままでは証明できない**（非線形の算術。`possible arithmetic underflow/overflow`）。`vstd::arithmetic::mul::lemma_mul_upper_bound` を呼ぶと通った。**第 2 章の題材になる**（Kani は自動で通す。違いを見せる） |
| ループで `Vec` の各要素を `数量 × n` する `scale` | 前提（各要素 ≤ 1000、n ≤ 1000）を書いても、ループの中の積が証明できなかった（**未解決**。ステップ 1 で、補題か `Seq` の再帰への書き換えを試す） |

## 見せ場と判断の更新

- **判断 3（Verus で型の不変条件を扱えるか）**: 扱える。`Quantity` は Verus の `type_invariant` で言う。「private なフィールド + 唯一の入口」という型の規律と、Verus の不変条件を**並べて**第 2 章で説明する
- **判断 4（第 3 章の見せ場）**: Verus が履歴の長さに上限なしで INV-09 を証明できたので、章の筋は「型（typestate）で防げる → `replay` では型が使えない → Verus が `Seq` の帰納で証明する → Kani は N 以下しか言えない（比較）」にする
- **P-4（Verus のコードを別に置く）は撤回**。ドメインのコードを `verus!` の中に書き、**同じソースを** `cargo test`・`cargo kani`・`verus` に渡す。R-A の `verus/ship_date.rs` は、`domain` に統合する（構造変更。動作は変えない）。リスク R-B2（コードのずれ）は、同じソースなので消える
- **R-B1（Verus が扱えない）**: `enum`・`Vec`・型の不変条件は扱えた。残る不安は、ループ内の非線形の算術（上の最後の行）
- ドメインのコードが `vstd` などに依存する。`apps/bouquet-rust` の依存に、crates.io の 3 つが増える（**外部ライブラリの導入になるので、承認ゲート**。R-B 計画の承認に含まれると読むが、念のため終了報告で再確認する）

## 範囲（Unit）

| Unit | 成果物 | 置き場所 |
| :-- | :-- | :-- |
| `unit-product` | `Quantity`・`ShelfLifeDays`・`PurchaseUnit`・`LeadTimeDays`・識別子、`ProductError`、`Item`、`Composition`（`new`・`scale`・`required_items`） | `apps/bouquet-rust/domain/src/product/` |
| `unit-order` | `Order`・`OrderState`・`OrderCommand`・`OrderEvent`・`OrderError`、`decide`・`evolve`・`replay`・`can_apply` | `apps/bouquet-rust/domain/src/order/` |
| テスト | Scala 版の仕様を Rust のテストと proptest に移す（件数は Scala 版の product・order の分と対応づけて数える） | 各モジュールの `tests` |
| 検証 | Verus（単純な遷移・値の不変条件）、Kani（履歴の長さ N 以下の全探索） | `verus/`・`#[cfg(kani)]` |
| 記事 | 第 2・3 章のテンプレートと生成物、保存した出力、記録の更新 | `docs/article/bouquet-formal-methods-rust/` |

## 設計の判断（承認してほしい）

1. **`Quantity` に上限を置くか**（Kotlin 版 K-B 計画の判断 1 と**同じ問い**です。同じ答えにすると、2 つの連載で要求が揃います）。Scala 版は `BigInt` で上限がありません。Rust の整数で「数量 × 個数」を桁あふれさせないための選択肢は次のとおりです。
   - (a) **`Quantity` は 1 以上、上限 `MAX_QUANTITY`（案：1,000,000）**。`u64` なら 10⁶ × 10⁶ = 10¹² で桁あふれしません。上限は**新しい業務の仮定（A-R1）**になります。花束の個数に 100 万を超える注文は、通常の範囲にありません。ただし上限は要件定義の話なので、k2works の判断が要ります
   - (b) 上限なし。`scale` が `checked_mul` で、桁あふれしたら `Err` を返す。業務の仮定は増えませんが、`scale` が `Result` を返し、呼ぶ側が増えます
   - **推奨は (a)**（Kotlin 版と同じ）。(b) は練習問題に回します。Kotlin 版の答えが出たら、それに揃えます
2. **値オブジェクトは「private なフィールド + `TryFrom`」**。Rust では、フィールドを private にし、生成は `Quantity::try_from(i64)`（`Result<Quantity, ProductError>`）だけにします。Scala 版の `require` と `from` の 2 本立てが、1 本になります。違いを第 2 章で説明します
3. **Verus で型の不変条件を扱えるかを、先に実測する**（ステップ 0）。使えれば `Quantity` の不変条件を Verus で言い、使えなければ「コンストラクタが唯一の入口」という型の規律（と Kani・proptest）で言います。どちらになっても章は書けますが、書き方が変わるので、**結果を見てから章の見せ場を確定**します
4. **第 3 章の見せ場は「所有権で防げること・防げないこと」**。`Order<Placed>` から `Order<Shipped>` への遷移を `self` で消費する型（typestate）で書くと、二重出荷はコンパイルエラーになります。一方、イベント列から状態を再構成する `replay` は、状態が実行時の `enum` になるので、型の保証は使えません。Decider（実行時の `enum`）を本体にし、typestate は比較として 1 節だけ紹介する案です。**ADR 0003（trait にしない理由）は、Rust で `trait Decider` にしない理由が成り立つかを、実装時に確かめます**
5. **`PlaceOrder` の新しい失敗**：`ship_date` が `None`（届け日が `i64::MIN`）のとき `OrderError::DeliveryDateOutOfRange` を返します。Scala 版にはない失敗で、**新しい仮定（A-R2）**として仮定一覧に足します（業務としては、まず起きない入力）
6. **ID の型は `u64` の newtype**（`ItemId(u64)` など）。Scala 版は `BigInt`。永続化の採番はドメインの外、という判断は同じです

## ステップ計画

| # | ステップ | 結果 | 承認ゲート |
| :-- | :-- | :-- | :-- |
| 0 | **スパイク**：Verus が `enum`・`match`・`Vec`・型の不変条件（`type_invariant`）をどこまで扱うかを、小さな例で実測。`vstd` が通常の cargo のビルドに載せられるかも確かめる | 実測の記録（できる・できない・要回避策） | 見せ場の確定 |
| 1 | `unit-product`：Scala 版のテストを先に Rust に移し（Red）、`Quantity` など値オブジェクト・`Composition` を実装（Green）。誤実装（検査を外す）で落ちることを確認 | テスト緑 | |
| 2 | `scale` の桁あふれを Kani か Verus で見つける（Red）。上限（案 a）か `checked_mul`（案 b）で直す | 反例の保存出力 | 上限の決定（判断 1） |
| 3 | 第 2 章を書く（予想の答えは書かない） | `chapter-02.md` | 内容 |
| 4 | `unit-order`：`decide`・`evolve`・`replay`・`can_apply` を Scala 版のテストから移す（Red → Green） | テスト緑 | |
| 5 | INV-09 の検査：Verus（1 回の遷移）、Kani（履歴の長さ N 以下）。誤実装で落ちることを確認 | 保存出力 | |
| 6 | typestate の比較（1 節分）を、小さなコードで確かめる | 保存出力 | |
| 7 | 第 3 章を書く | `chapter-03.md` | 内容 |
| 8 | 記録（`article:record`）・ナビ・目次・CI の更新、`gulp article:check --series=rust` | 緑 | |
| 9 | 写経レビュー（別の作業コピーで手順をたどる） | 指摘一覧 | 承認ゲート |
| 10 | 終了報告 | `bolt_rb_report.md` | |

コミットは「実装」「検証」「記事」「記録・CI」に分ける。構造変更と動作変更を同じコミットに入れない。

## 仮定（暫定。承認時に直してください）

| ID | 仮定 | 理由 |
| :-- | :-- | :-- |
| A-R1 | `Quantity` は 1 以上 1,000,000 以下（判断 1 が (a) の場合） | 桁あふれの回避。業務の上限は未確認 |
| A-R2 | 届け日が範囲外（`ship_date` が `None`）の注文は、`DeliveryDateOutOfRange` で拒否する | 第 1 章で `Option` にしたことの帰結 |
| P-1 | 第 2 章は値オブジェクト・商品構成・`Result`、第 3 章は Decider・INV-09。届け日変更（`ChangeDeliveryDate`）は第 3 章の最後に 1 節 | Scala 版と同じ割り方 |
| P-2 | 1 章 600 行以内 | スキルの目安 |
| P-3 | 日本語（ですます調）、コード中の識別子は実装のまま。Rust のコードは `app/rust`（grokkingfp）の流儀 | 規約 |
| P-4 | Verus のコードは `verus/` に置き、cargo のビルドには載せない（R-A と同じ）。ステップ 0 で載せられると分かれば、見直す | 同期のずれを防ぐ（載せられれば、実装と検証が同じコードになる） |

## リスク

| ID | リスク | 対応 |
| :-- | :-- | :-- |
| R-B1 | Verus が `enum`・`Vec`・型の不変条件を十分に扱えない | ステップ 0 で測る。扱えない部分は、Kani（有界）と proptest に回し、章で「Verus では書けなかった」を正直に書く |
| R-B2 | `verus/` の例と `domain/` の実装が別のコードになり、ずれる | P-4。ずれの検査は `article:check` が実装ファイルのハッシュで見るが、**内容の一致までは見ない**。ステップ 0 の結果で、同じコードにする方法を探す |
| R-B3 | Kani の展開の上限（履歴の長さ N）を大きくすると時間が爆発する | N を小さく始め、時間を測って記録する。「N 以下の全部」と、毎回書く |
| R-B4 | PR 21 に Kotlin 版のコミット（3191d48）が入っている。PR 22 が先にマージされると衝突する | マージ前に、PR 22 が先に入っているかを確かめ、衝突を解消する（`mkdocs.yml` は両方が同じ場所を触る） |

## 承認してほしいこと

1. **`Quantity` の上限**：案 (a)（上限 100 万。仮定 A-R1）か、案 (b)（上限なし・`checked_mul`）か。Kotlin 版と同じ問いなので、答えは 1 つで足ります
2. 第 3 章の見せ場を「所有権で防げること・防げないこと（typestate と `replay`）」にしてよいか
3. `PlaceOrder` の新しい失敗（`DeliveryDateOutOfRange`、仮定 A-R2）を足してよいか
4. ステップ 0（Verus のスパイク）の結果で、章の見せ場を確定する進め方でよいか
