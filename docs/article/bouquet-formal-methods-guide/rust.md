# Rust 導入ガイド：Verus で証明し、Kani と proptest と loom で補う

既存の Rust のプロジェクトに、形式手法を足すための手引きです。Rust は、**証明（Verus）と、範囲を区切った全数検査（Kani）の両方**が使える言語です。しかも、`i64` のように端のある整数を使うので、**桁あふれそのものが検証の対象**になります。その代わり、導入の道具は、Scala や Kotlin より入手と書き方の手間がかかります。

この章の事実は、連載の[Rust 編](../bouquet-formal-methods-rust/index.md)の保存結果から引いています。「4. 最初の 1 時間」の proptest の部分は、このガイドのために、新しいプロジェクトに写して実行しました。**Verus と Kani は、このガイドでは実行していません**（連載の保存結果の引用です。Verus の配布バイナリは、この環境でも取得を拒まれました）。

[導入ガイド（言語別）の入口](index.md)に戻る

## 1. 向く場面・向かない場面

| 向く | 向かない |
| :-- | :-- |
| 整数の端・桁あふれまで含めて、関数の性質を固めたい（Verus は桁あふれも見る） | 書ける Rust の範囲が限られる（Verus）。重い証明は終わらないことがある |
| 証明より手軽な、範囲を区切った全数検査（Kani）で、反例を具体的な値で受け取りたい | 境界（ループの回数、配列の長さ）の外は、Kani は見ない |
| データ競合を、型（所有権）で防ぎたい。論理の競合は loom で調べたい | 「いつかは起きる」（活性）は、Verus に言えない（TLA+ で調べる） |

## 2. 導入前の確認

- **Verus・Kani は 1.0 前のツールです。** 版（タグ）を固定してください。比較編の採点でも、「ツールの成熟・導入」の軸は、Rust が最も低い点でした（[比較編 第 7 章](../bouquet-formal-methods-compare/chapter-07.md)）
- Rust の基本（所有権・`enum`・`Result`）と cargo が読めれば足ります。形式手法の知識は要りません
- 証明の書き込みは、通常のコードと同じファイルに置けます（`verus!` マクロの中）。**その分、本体の行数は増えます**（比較編 第 6 章。記述量の軸でも、Rust が最も低い点です）

## 3. 環境構築

連載で動いた版です。

| 道具 | 版 | 用途 |
| :-- | :-- | :-- |
| Rust（rustup） | 1.97.0 | 実装と `cargo test` |
| Kani | kani-verifier 0.69.0 | 有界モデル検査 |
| Verus | タグ `release/rolling/0.2026.12.23.ee52eac` | 証明 |
| z3 | 4.16.0（Verus が決めた版） | Verus のソルバ |

```bash
cd apps/bouquet-rust
cargo test
cargo kani
verus verus/ship_date.rs
```

連載の記録では、`cargo test` は 74 件、Kani は 7 / 7 件、Verus は例が 2 件、`domain` クレートが 176 件、`application` が 5 件でした（エラーはどれも 0 件）。

**Verus は、配布バイナリが取れないことがあります**（筆者の環境で、GitHub Releases への取得が 403 で拒まれました。このガイドの確認でも同じでした）。そのときは、タグを固定したソースを取得してビルドします（約 8〜10 分）。手順は、連載の[第 1 章](../bouquet-formal-methods-rust/chapter-01.md)と[付録 A](../bouquet-formal-methods-rust/appendix-a.md)にあります。

## 4. 最初の 1 時間：出荷日は届け日の前日（INV-02）

まず、**依存を入れずに、型と性質テストから始めます。** 日付は、1970-01-01 からの日数（`i64`）です。`i64` には端があるので、`i64::MIN` の前日は表せません。型（`Option`）で、それを言います。

`Cargo.toml` の `[dev-dependencies]` に `proptest = "1"` を書き、`src/lib.rs` に次を置きます（連載の実装から差し込んだもので、写して動かしました）。

```rust
/// ドメインの日付。1970-01-01 からの日数で表す。
///
/// Scala 版は `BigInt` だった。Rust 版は `i64` なので、表せる範囲に端がある。
#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord)]
pub struct Day(pub i64);

/// 届け日：得意先が花束を受け取る日
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct DeliveryDate(pub Day);

/// 出荷日：花束を結束して出荷する日
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct ShipDate(pub Day);

/// 届け日から出荷日を求める。
///
/// INV-02（出典 BR-02）: 出荷日は届け日の前日である。
/// `i64::MIN` の前日は表せないので `None` を返す。
pub fn ship_date(delivery: DeliveryDate) -> Option<ShipDate> {
    delivery.0 .0.checked_sub(1).map(|d| ShipDate(Day(d)))
}

#[cfg(test)]
mod tests {
    use super::*;
    use proptest::prelude::*;

    #[test]
    fn december_25_ships_december_24() {
        // 2026-12-25 は 1970-01-01 から 20812 日目
        assert_eq!(ship_date(DeliveryDate(Day(20812))), Some(ShipDate(Day(20811))));
    }

    #[test]
    fn the_earliest_day_has_no_ship_date() {
        assert_eq!(ship_date(DeliveryDate(Day(i64::MIN))), None);
    }

    proptest! {
        #[test]
        fn ship_date_is_the_day_before(d in any::<i64>()) {
            match ship_date(DeliveryDate(Day(d))) {
                Some(s) => prop_assert_eq!(s.0 .0 + 1, d),
                None => prop_assert_eq!(d, i64::MIN),
            }
        }
    }
}
```

`cargo test` を実行します（実測：初回は依存の取得とコンパイルを含めて約 8 秒。このガイドの確認では、Rust 1.100.1 を使い、同じく通りました）。

```text
running 3 tests
test tests::december_25_ships_december_24 ... ok
test tests::the_earliest_day_has_no_ship_date ... ok
test tests::ship_date_is_the_day_before ... ok
test result: ok. 3 passed; 0 failed; 0 ignored; 0 measured; 0 filtered out; finished in 0.01s
test result: ok. 0 passed; 0 failed; 0 ignored; 0 measured; 0 filtered out; finished in 0.00s
```

テスト名の行の順序は、実行のたびに変わります（並列に走るため）。見るのは、`3 passed; 0 failed` の行です。

`checked_sub(1)` を `checked_add(1)` に書き換えて、もう一度実行します。3 つのテストがすべて落ちます（実測。先頭の 30 行です）。

```text

running 3 tests
test tests::the_earliest_day_has_no_ship_date ... FAILED
test tests::december_25_ships_december_24 ... FAILED
test tests::ship_date_is_the_day_before ... FAILED

failures:

---- tests::the_earliest_day_has_no_ship_date stdout ----

thread 'tests::the_earliest_day_has_no_ship_date' (15360) panicked at src/lib.rs:34:9:
assertion `left == right` failed
  left: Some(ShipDate(Day(-9223372036854775807)))
 right: None
note: run with `RUST_BACKTRACE=1` environment variable to display a backtrace

---- tests::december_25_ships_december_24 stdout ----

thread 'tests::december_25_ships_december_24' (15358) panicked at src/lib.rs:29:9:
assertion `left == right` failed
  left: Some(ShipDate(Day(20813)))
 right: Some(ShipDate(Day(20811)))

---- tests::ship_date_is_the_day_before stdout ----
proptest: Saving this and future failures in /tmp/g/rmin/proptest-regressions/lib.txt
proptest: If this test was run on a CI system, you may wish to add the following line to your copy of the file. (You may need to create it.)
cc abdc2f2082d4cd2285527f197bc03e1ff3002264036a0543f616703d7eb93e05

thread 'tests::ship_date_is_the_day_before' (15359) panicked at src/lib.rs:37:5:
Test failed: assertion failed: `(left == right)` 
```

`checked_sub(1)` に戻すと通ります。**この往復が、導入の最初の成果**です。

次の段（Kani・Verus）は、同じ関数に、次のように足します。**このガイドでは実行していません**（連載の保存結果の引用です）。

```rust
#[cfg(kani)]
mod proofs {
    use super::*;

    #[kani::proof]
    fn ship_date_is_the_day_before() {
        let d: i64 = kani::any();
        match ship_date(DeliveryDate(Day(d))) {
            Some(s) => assert!(s.0 .0 + 1 == d),
            None => assert!(d == i64::MIN),
        }
    }
}
```

```rust
/// INV-02: 出荷日は届け日の前日。`int` は数学的な整数（桁あふれがない）。
/// 実装は `i64`。`i64::MIN` の前日は表せないので、前提条件で除く。
pub fn ship_date(delivery: i64) -> (res: i64)
    requires
        delivery > i64::MIN,
    ensures
        res + 1 == delivery,
{
    delivery - 1
}
```

proptest が**稀な入力を見逃す**ことは、連載の[第 1 章](../bouquet-formal-methods-rust/chapter-01.md)と[第 5 章](../bouquet-formal-methods-rust/chapter-05.md)で測っています。見逃した端（桁あふれ）を、Kani と Verus が見つけます。

## 5. 段階的な導入

| 段 | 道具 | 何が分かるか | 次へ進む目安 |
| :-- | :-- | :-- | :-- |
| 1 | 型（newtype・`enum`・`Result`） | 作れない値を作らない。所有権が、同じ値を 2 回使うことを防ぐ | 操作の前後の性質を言いたくなった |
| 2 | proptest | 乱数の入力で性質を確かめる | 端の入力（桁あふれ）を見逃したくない |
| 3 | Kani | `kani::any()` で作った入力を、境界つきで**全部**試す | 境界の外も言いたい |
| 4 | Verus | 事前条件・事後条件を、**どんな入力でも**証明する | 並行・時間を調べたくなった |
| 5 | loom・TLA+・SPIN | 論理の競合（二重引当）と、設計の状態遷移を調べる | — |

## 6. 既存コードへの入れ方

- **ドメインの純粋な関数から。** 連載は、`domain`（純粋な関数）・`application`（イベントストア）・`concurrency`（loom のテスト）に分けています
- **仕様と実装を、同じソースに。** `vstd`・`verus_builtin` を依存に入れると、`verus!` の中の記述も、通常の `cargo` が読めます。`#[cfg(kani)]` の中のハーネスは、通常のビルドに入りません
- **端の穴は、検査が見つける。** 連載の第 1 章で、`i64::MIN` の前日が表せない穴を、Kani・Verus が指摘しました。前提条件（`requires`）か `Option` で塞ぎます
- **Kani の記号は、小さく区切る。** 数量・購入単位・日付をまとめて記号にした剰余は、500 秒で終わりませんでした。ハーネスを分け、範囲を区切ります（付録 A 落とし穴 5）。`unwind` が足りないときは、黙って通らず `unwinding assertion` で失敗します
- **証明の外にあるものを、書き残す。** 在庫ストリームをまたぐ追記と読み取りモデルは、連載でも未実装です（序・第 10 章）

## 7. CI への載せ方

連載の CI（GitHub Actions）の時間です（[比較編 第 6 章](../bouquet-formal-methods-compare/chapter-06.md)。成功 8 回の中央値。セットアップを含みます）。Rust は、Verus・Kani とテストを含みます。

| 言語 | CI の秒数（成功 8 回の中央値） | 範囲 | 点 |
| :-- | ---: | :-- | ---: |
| Scala | 135 | 118〜157 | 5.00 |
| Kotlin | 229 | 183〜281 | 4.24 |
| Rust | 181 | 135〜192 | 4.58 |

- ログの `test result:`・`Complete - N successfully verified harnesses`・`verification results:: N verified, M errors` の行を、記録ファイルと突き合わせると、「検査が一部だけ走った」を見逃しません（連載の `article:verify-log`。Verus の要約は 3 回出ます）

## 8. 落とし穴

| 落とし穴 | 対処 |
| :-- | :-- |
| Verus の配布バイナリが取れない | タグを固定して、ソースからビルドする（付録 A 落とし穴 1） |
| Z3 の版が合わない | Verus が決めた版（4.16.0）に、`VERUS_Z3_PATH` で指す（落とし穴 2） |
| Verus の書き方が版で変わる | 可変参照は `final(x)@`・`old(x)@`。古い書き方は通らない（落とし穴 3） |
| cargo-mutants が `verus!` の中を変異させない | 誤実装は手で入れて確かめる（落とし穴 4） |
| Kani の 64 ビット剰余が終わらない | ハーネスを分け、範囲を区切る（落とし穴 5） |
| loom の `deadlock` が、プロセスを異常終了させる | `#[ignore]` のテストを単独で動かし、出力を保存する（落とし穴 7） |
| 日本語が文字化けする（TLC） | `LC_ALL=C.UTF-8`（落とし穴 8） |

## 9. 保証されないこと

連載の検証報告書（[第 10 章](../bouquet-formal-methods-rust/chapter-10.md)）は、17 件の要求 ID を、次の強さで書いています。

- **証明済み**：INV-01〜07・09・12・13。ただし、**証明の仮定（上限）は別に書かれています**（連載の A-R1〜A-R4）。在庫ストリームをまたぐ追記は、未実装です
- **保証（モデル検査・loom）**：INV-10・15（二重引当・デッドロック）。**排他を入れたときの保証**で、モデルの範囲です。L-01・02 は、前提のもとでの保証です
- **確認（テスト）**：INV-08・11・14。**証明も、モデル検査も、ありません**

つまり、**「Verus が通った」は、「システムが正しい」ではありません**。データ競合は型が防ぎますが、**論理の競合は残ります**。報告書の各行に、保証されないことを書いてください。

## 10. 導入チェックリスト

- [ ] Verus・Kani の版（タグ）を固定し、Z3 の版を合わせた
- [ ] 配布バイナリが取れない場合の、ソースからのビルド手順を決めた
- [ ] 1 つの関数に、型と性質テストを書き、壊して失敗することを確かめた
- [ ] 整数の端（桁あふれ）を、前提条件か `Option` で扱った
- [ ] Kani のハーネスを、小さな範囲に区切り、通る範囲を記録した
- [ ] 論理の競合を、loom で調べた。`deadlock` のテストの扱いを決めた
- [ ] CI で、テスト・Kani・Verus の件数を記録し、突き合わせている
- [ ] 要求 ID ごとに、「保証されないこと」を書いた

## 連載の対応章

[序](../bouquet-formal-methods-rust/chapter-00.md)（保証の地図）・[第 1 章](../bouquet-formal-methods-rust/chapter-01.md)（環境と最初の証明）・[第 2〜5 章](../bouquet-formal-methods-rust/chapter-02.md)（値・状態遷移・在庫・発注）・[第 6 章](../bouquet-formal-methods-rust/chapter-06.md)（Kani）・[第 7〜9 章](../bouquet-formal-methods-rust/chapter-07.md)（活性・SPIN と loom・イベントストア）・[第 10 章](../bouquet-formal-methods-rust/chapter-10.md)（検証報告書）・[付録 A](../bouquet-formal-methods-rust/appendix-a.md)（落とし穴）
