# 第 1 章 環境と最初の証明：出荷日は届け日の前日

最初の約束事 INV-02「出荷日は届け日の前日である」を、**3 つの道具**で確かめます。Verus で証明し、Kani で全域を調べ、proptest で性質を試します。関数は 1 つ、事後条件は 1 行です。小さな題材ですが、Scala 版にはなかった穴が 1 つあります。`i64` の端です。

## この章の地図

```plantuml
@startuml
title 第 1 章で作るもの

rectangle "bouquet-domain（cargo）" {
  [Day\nDeliveryDate\nShipDate] as M
  [ship_date\n= INV-02] as S
  [proptest\n例示テスト] as T
  [Kani のハーネス] as K
}
rectangle "verus/ship_date.rs（Verus）" {
  [ship_date\nrequires / ensures] as V
}
M --> S
S <-- T
S <-- K
@enduml
```

| 概念 | コード |
| :-- | :-- |
| 要求 INV-02（出典 BR-02） | `ship_date`、Verus の `ensures` |
| 日付 | `Day`（1970-01-01 からの日数、`i64`） |
| 端の扱い | `checked_sub` が返す `Option`、Verus の `requires` |

前提：Rust の基本（所有権・`enum`・`Option`）と cargo が読めること。Verus と Kani は前提にしません。

## 準備

先に次を入れておきます（実装の確認に使った版です）。

| 道具 | 版 | 用途 |
| :-- | :-- | :-- |
| Rust（rustup） | 1.97.0 | 実装と `cargo test` |
| Kani | kani-verifier 0.69.0 | 有界モデル検査（`cargo install --locked kani-verifier` のあと `cargo kani setup`） |
| Verus | タグ `release/rolling/0.2026.12.23.ee52eac` | 証明。配布バイナリが使えない環境では、ソースからビルドします（付録 A で扱います） |
| z3 | 4.16.0 | Verus のソルバ |

Verus をソースから入れる手順は、次のとおりです。

```bash
git clone --depth 1 --branch release/rolling/0.2026.12.23.ee52eac https://github.com/verus-lang/verus
cd verus/source
cargo install --locked cargo-make
# Z3 4.16.0 を用意し、VERUS_Z3_PATH に実行ファイルを指す（tools/get-z3.sh が使えるならそれでよい）
export VERUS_Z3_PATH=/path/to/z3
cargo make build
```

ビルドに 8〜10 分かかります（筆者の 4 コアの環境で、2 回測って 7.5 分と 9.9 分）。できた実行ファイルは `source/target-verus/release/verus` です。

リポジトリを複製し、テスト・Kani・Verus を実行します。

```bash
git clone https://github.com/k2works/getting-started-formal-methods.git
cd getting-started-formal-methods/apps/bouquet-rust
cargo test
cargo kani
verus verus/ship_date.rs
```

実行すると、次のような要約が出ます。時間の表示は実行のたびに変わります。

```text
test result: ok. 19 passed; 0 failed; ...
Complete - 3 successfully verified harnesses, 0 failures, 3 total.
verification results:: 2 verified, 0 errors
```

## 予想する

手を動かす前に、次を紙に書いてください。答えはこの章の最後の「予想の答え合わせ」にあります。

1. 届け日が 2026-12-25 のとき、出荷日は何日ですか
2. 届け日が 2027-01-01 のとき、出荷日は何日ですか
3. 届け日が 2028-03-01 のとき、出荷日は何日ですか
4. 届け日が `Day(i64::MIN)`（表せる最も古い日）のとき、出荷日は何でしょう。Scala 版の `BigInt` なら、どうなっていたでしょうか
5. 実装の `checked_sub(1)` を、うっかり `- 1` に書き換えたとします。次の 4 つは、それぞれ「通る」「落ちる」のどちらでしょう。(a) 例示テスト（`i64::MIN` を渡すもの）、(b) proptest の性質テスト（`any::<i64>()` を 256 回）、(c) Kani、(d) Verus（`requires` も外したとき）

## 考え方

### 約束事を 1 行で言う

BR-02 は「出荷日 = 届け日の前日」です。これを関数の**事後条件**（Verus では `ensures`）で言います。関数の中身（`- 1`）と事後条件（`+ 1 == 届け日`）は、同じことを別の形で言っています。実装が仕様を満たすかを、ソルバが確かめます。

### 道具を 3 つ並べる理由

| 道具 | 何を調べるか | この章での役目 |
| :-- | :-- | :-- |
| Verus | 条件（`requires`）を満たす**あらゆる**入力で、事後条件が成り立つか | 仕様を書き、証明する |
| Kani | `i64` の**全 2⁶⁴ 通り**を、記号的に調べる | 条件なしで、端の穴を見つける |
| proptest | 乱数で作った入力（既定 256 件）で性質が成り立つか | 手軽な確認。**見逃す**ことも測る |

### なぜ日付を日数にするのか

Rust の標準ライブラリには暦の型がありません（外部の crate が要ります）。そこで `domain` の中では、日付を 1970-01-01 からの日数で表し、暦との対応は証明の外に置きます。Scala 版と同じ判断です。違いは、日数を `BigInt` ではなく `i64` にしたことです。`i64` には端があり、**端の 1 日前は表せません**。

## プログラミング

### 1. 日付のモデル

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
```

`Day` は日数、`DeliveryDate` は届け日、`ShipDate` は出荷日です。型を分けてあるので、届け日と出荷日を取り違えるとコンパイルが通りません。

### 2. 仕様を先に書く（Red）

TDD と同じく、実装より先に失敗を見ます。Verus で、事後条件だけを書き、**前提条件を書かずに**実装します。

```rust
pub fn ship_date(delivery: i64) -> (res: i64)
    ensures
        res + 1 == delivery,
{
    delivery - 1
}
```

`verus ship_date.rs` を実行すると、証明に失敗します。実際の出力は次のとおりです。

```text
error: possible arithmetic underflow/overflow
  --> ship_date.rs:14:5
   |
14 |     delivery - 1
   |     ^^^^^^^^^^^^
verification results:: 1 verified, 1 errors
error: aborting due to 1 previous error
```

Verus は、`delivery - 1` が `i64` からはみ出す可能性を指摘しています。`delivery` が `i64::MIN` のときです。事後条件ではなく、**桁あふれ**で落ちました。これが Rust 版の最初の発見です。

### 3. 前提条件を足して通す（Green）

`i64::MIN` を前提から外します。これが実装の全部です。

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

`verus verus/ship_date.rs` は次のとおり通ります。

```text
verification results:: 2 verified, 0 errors
```

「2 verified」は、`ship_date` と、空の `main` の 2 件です（`main` を外して `--crate-type=lib` で実行すると 1 件になることを確かめました）。ここまでで保証されたのは「`delivery > i64::MIN` のとき、`res + 1 == delivery`」です。`i64::MIN` を渡したら何が起きるかは、この証明は言いません。呼ぶ側が前提を守る責任を負います。

### 4. 通常の Rust で書く：`Option` で端を返す

Verus の関数は、前提を守らない呼び出しを防げません。通常の Rust では、端を**型で表します**。`checked_sub` は、桁あふれすると `None` を返します。

```rust
/// 届け日から出荷日を求める。
///
/// INV-02（出典 BR-02）: 出荷日は届け日の前日である。
/// `i64::MIN` の前日は表せないので `None` を返す。
pub fn ship_date(delivery: DeliveryDate) -> Option<ShipDate> {
    delivery.0 .0.checked_sub(1).map(|d| ShipDate(Day(d)))
}
```

呼ぶ側は `None` を無視できません。前提を、呼び出し側の責任から型の問いに変えました。

### 5. テストで確かめる

手計算できる例と、性質テストを書きます。

```rust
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

### 6. Kani で全域を調べる

proptest は 256 件の乱数で調べます。Kani は `kani::any()` で `i64` の**全域**を調べます。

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

実行結果です。

```text
SUMMARY:
 ** 0 of 5 failed

VERIFICATION:- SUCCESSFUL
Verification Time: 0.048468687s

Manual Harness Summary:
Complete - 1 successfully verified harnesses, 0 failures, 1 total.
```

### 予想の答え合わせ

| 予想 | 答え |
| :-- | :-- |
| 1 | 2026-12-24（20812 日目の前日、20811 日目）。例示テストの名前が `december_25_ships_december_24` |
| 2 | 2026-12-31（20819 日目の前日、20818 日目。年をまたぐ） |
| 3 | 2028-02-29（21244 日目の前日、21243 日目。うるう年） |
| 4 | `None`。1 日前を `i64` で表せないため。Scala 版の `BigInt` には端がないので、`Day(i64::MIN - 1)` に相当する値がそのまま作れ、この問いは起きない |
| 5 | (a) **落ちる**、(b) **通る**（`i64::MIN` を引かないので）、(c) **落ちる**、(d) **落ちる**。下の「壊してみる」で確かめる |

5 の (b) は、この章の要点です。

### 壊してみる

`checked_sub(1).map(…)` を `Some(ShipDate(Day(delivery.0 .0 - 1)))` に書き換え、3 つの道具の結果を見ます。

まず `cargo test` です。

```text
running 3 tests
test order::shipping::tests::december_25_ships_december_24 ... ok
test order::shipping::tests::the_earliest_day_has_no_ship_date ... FAILED
test order::shipping::tests::ship_date_is_the_day_before ... ok
thread 'order::shipping::tests::the_earliest_day_has_no_ship_date' (4992) panicked at domain/src/order/shipping.rs:23:23:
attempt to subtract with overflow
test result: FAILED. 2 passed; 1 failed; 0 ignored; 0 measured; 0 filtered out; finished in 0.01s
```

`i64::MIN` を直接渡す例示テストは**落ちます**。一方、性質テスト `ship_date_is_the_day_before` は**通っています**。乱数の 256 件のなかに `i64::MIN` がなかったからです。性質テストだけを 50 回続けて実行すると、結果は次のとおりでした。

```text
$ for i in $(seq 1 50); do ./テスト実行ファイル ship_date_is_the_day_before; done   # checked_sub を外した実装。性質テストだけを 50 回実行
proptest が i64::MIN を見つけた回数: 0 / 50
```

50 回すべてで、見逃しました。`any::<i64>()` は、この測定では一度も端の値を選びませんでした。

次に、Kani です。

```text
Check 1: order::shipping::ship_date.panic.1
	 - Status: FAILURE
	 - Description: "attempt to subtract with overflow"
	 - Location: domain/src/order/shipping.rs:23:23 in function order::shipping::ship_date
Check 2: order::shipping::proofs::ship_date_is_the_day_before.unreachable.1
	 - Status: SUCCESS
	 - Description: "unreachable code"
	 - Location: domain/src/order/shipping.rs:64:15 in function order::shipping::proofs::ship_date_is_the_day_before
Check 3: order::shipping::proofs::ship_date_is_the_day_before.panic.1
	 - Status: SUCCESS
	 - Description: "attempt to add with overflow"
	 - Location: domain/src/order/shipping.rs:65:32 in function order::shipping::proofs::ship_date_is_the_day_before
Check 4: order::shipping::proofs::ship_date_is_the_day_before.panic.2
	 - Status: SUCCESS
	 - Description: "assertion failed: s.0.0 + 1 == d"
	 - Location: domain/src/order/shipping.rs:65:24 in function order::shipping::proofs::ship_date_is_the_day_before
Check 5: order::shipping::proofs::ship_date_is_the_day_before.panic.3
	 - Status: UNREACHABLE
	 - Description: "assertion failed: d == i64::MIN"
	 - Location: domain/src/order/shipping.rs:66:21 in function order::shipping::proofs::ship_date_is_the_day_before
SUMMARY:
 ** 1 of 5 failed (1 unreachable)
VERIFICATION:- FAILED
```

Kani は、`attempt to subtract with overflow` を `FAILURE` として報告します。全域を調べるので、見逃しません。

Verus は、2 節のとおり `possible arithmetic underflow/overflow` で落ちます。

## 規則で言うと

| 項目 | 保証すること | 保証しないこと |
| :-- | :-- | :-- |
| Verus | `delivery > i64::MIN` のとき、出荷日 + 1 = 届け日（桁あふれなし） | `i64::MIN` を渡された場合。呼ぶ側が前提を守る責任を負う |
| Kani | `i64` の全域で、`ship_date` は `None`（`i64::MIN` のとき）か、前日を返す | `ship_date` の外（呼び出し側）の振る舞い |
| proptest | 調べた入力で成り立つ | 調べていない入力。端の値は、わざと選ばない限り**ほぼ調べない**（この章の測定では 0 / 50） |
| 暦との一致 | — | 日数と暦の日付の対応は、この章では確かめていない。休業日の前倒しもしない（仮定 A-1） |

**このモデルが成り立たない場面**：店の休業日に出荷できない運用になれば、「前日」ではなく「前日以前の直近の営業日」になり、事後条件が変わります。また、日数の範囲が `i64` で足りない用途（先史時代の日付など）なら、`Day` の型から選び直します。

## 練習問題

1. Verus の事後条件を `res + 2 == delivery` に変えて実行してください。何と言われますか
2. proptest の `any::<i64>()` を `i64::MIN..=i64::MIN + 10` に絞ると、見逃しはどうなりますか。入力の範囲を絞ることは、保証をどう変えますか
3. `Day` を `i32` にしたら、Kani の結果は変わりますか。変わるなら、どこが変わりますか
4. 「届け日の前日が日曜日なら、前々日の土曜日に出荷する」という規則を足すとき、事後条件はどう書き換えますか

<details>
<summary>ヒント</summary>

1. `postcondition not satisfied` と言われます。出力は保存してあります（`results/ship_date_verus_wrong_ensures.txt`）。実装と事後条件がずれると、証明が落ちます
2. 範囲を絞ると、見つけやすくなりますが、それは**狙って**探しているからです。範囲外は、何も言えません
3. `i32::MIN` で同じ穴が起きます。型の端が変わるだけで、穴の形は同じです
4. 1970-01-01 は木曜日です。`(日数 + 4) % 7` で曜日が出ます。事後条件は「出荷日 + 1 == 届け日、または出荷日 + 2 == 届け日（前日が日曜のとき）」の形になります

</details>

## まとめ

- 約束事（INV-02）を事後条件として書き、Verus が**どんな入力でも**成り立つことを証明しました
- Rust の `i64` には端があり、**端の前日は表せません**。Scala 版にはなかった穴を、Verus は桁あふれとして、Kani は全域の検査で見つけました
- proptest は、この穴を**見逃しました**（50 回すべて）。性質テストは、書いた性質が正しくても、端の値を調べるとは限りません
- 証明が及ぶのは `requires` の範囲まで。端の扱いは、`Option` という型で呼ぶ側に伝えます

次の第 2 章では、日付や数量を**値オブジェクト**にし、不正な値を作れないようにします。エラーは `Result` で返し、Verus が型の不変条件をどう扱うかを見ます。
