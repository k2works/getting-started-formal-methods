# 第 6 章 Kani で「全部試す」：見えるものと、見えないもの

ここまでの章で、Kani は何度も出てきました。この章は、Kani だけを取り出して、**何が見えて、何が見えないか**を、実測で整理します。Scala 版の第 6 章は TLA+ の章なので、この章は Rust 版だけです。

## この章の地図

```plantuml
@startuml
title 第 6 章：道具を比べる

rectangle "cargo test / proptest\n例を選んで実行" as T
rectangle "Kani\n範囲を区切って、全値を調べる" as K
rectangle "Verus\n範囲を区切らずに証明する" as V

T -[hidden]right-> K
K -[hidden]right-> V
@enduml
```

この章で、新しいコードは書きません。第 1〜5 章の 7 つの Kani ハーネスを、同じ見方で並べ直します。

## 準備

```bash
cd getting-started-formal-methods/apps/bouquet-rust
cargo kani
```

```text
Complete - 7 successfully verified harnesses, 0 failures, 7 total.
```

## 予想する

1. Kani のハーネスで、`kani::any::<i64>()` と書いた値は、何通りを調べますか
2. コマンドを 1 件増やすごとに、検査の時間は、およそ何倍になりますか
3. `#[kani::unwind(2)]` を、必要な回数より小さくすると、何が起きますか。黙って通りますか
4. ハーネスに書かなかった性質は、誤実装があっても、通りますか

## 考え方

### 「全部試す」の意味

Kani（CBMC）は、`kani::any()` を**記号**にして、すべての値を同時に調べます。2⁶⁴ 通りを、1 つずつ実行するわけではありません。ただし、次の 3 つの区切りが付きます。

| 区切り | 何を区切るか | 区切りを外すと |
| :-- | :-- | :-- |
| ループの `unwind` | ループを何回まで展開するか | 回数が足りないと、検査が失敗する（黙って通らない） |
| データの大きさ | 列の長さ、ロットの数、コマンドの数 | 時間が急に増える |
| 値の範囲（`assume`） | 数値をどこまで調べるか | 外すと、重い演算（剰余など）が終わらない |

### 7 つのハーネスを並べる

```text
inventory::stock::proofs::allocation_keeps_the_total_for_two_lots...	Verification Time: 29.709116s
order::decider::proofs::at_most_one_shipment_in_three_commands...	Verification Time: 21.785006s
order::shipping::proofs::ship_date_is_the_day_before...	Verification Time: 0.04619501s
product::composition::proofs::required_items_is_quantity_times_bouquets_for_two_lines...	Verification Time: 9.540685s
product::values::proofs::quantity_new_succeeds_exactly_inside_the_range...	Verification Time: 0.046560913s
purchase::order::proofs::multiple_check_is_exact_for_small_values...	Verification Time: 1.2833016s
purchase::order::proofs::lead_time_check_is_exact_for_every_date...	Verification Time: 0.3876477s
Complete - 7 successfully verified harnesses, 0 failures, 7 total.	
```

| 章 | ハーネス | 調べた範囲 | 区切り | Verus は |
| :-- | :-- | :-- | :-- | :-- |
| 1 | `ship_date` | `i64` の全値 | なし | 同じ性質を証明（前提つき） |
| 2 | `quantity_new` | `i64` の全値 | なし | 型の不変条件で証明 |
| 2 | `required_items` | 2 行の構成、あらゆる数量・個数 | 2 行 | 行数に上限なく証明 |
| 3 | `at_most_one_shipment` | コマンド 3 件、あらゆる ID・日付 | 3 件 | 履歴の長さに上限なく証明 |
| 4 | `allocation_keeps_the_total` | 2 ロット、あらゆる数量・期間 | 2 ロット | ロット数に上限なく証明 |
| 5 | `lead_time_check` | 日付とリードタイムの全域 | 数量・購入単位を 1 に固定 | 同じ性質を証明 |
| 5 | `multiple_check` | 数量 1000 以下、購入単位 100 以下 | 値の範囲 | 同じ性質を証明（範囲なし） |

**区切りがない**のは、入力が 1 つの整数で、ループがない場合です（1・2 章）。**ループや列が入ると、区切りが付きます**。

## 実測

### 区切りを大きくすると、時間はどうなるか

コマンドの数を変えて、第 3 章のハーネスを測りました（`unwind` は、件数 + 2）。

```text
コマンド 1 件: VERIFICATION:- SUCCESSFUL Verification Time: 1.495043s Complete - 1 successfully verified harnesses, 0 failures, 1 total.  （壁時計 4 秒）
コマンド 2 件: VERIFICATION:- SUCCESSFUL Verification Time: 8.001565s Complete - 1 successfully verified harnesses, 0 failures, 1 total.  （壁時計 12 秒）
コマンド 4 件: VERIFICATION:- SUCCESSFUL Verification Time: 33.75012s Complete - 1 successfully verified harnesses, 0 failures, 1 total.  （壁時計 36 秒）
```

ロットの数を変えて、第 4 章のハーネスを測りました。

```text
ロット 1 個: Verification Time: 2.547338s Complete - 1 successfully verified harnesses, 0 failures, 1 total.  （壁時計 4 秒）
ロット 3 個: Verification Time: 168.60323s Complete - 1 successfully verified harnesses, 0 failures, 1 total.  （壁時計 170 秒）
```

時間は、コマンドを 1 件増やすごとに増え続け（1 → 2 件で約 5 倍、3 → 4 件で約 1.5 倍）、ロットは **2 個から 3 個で約 6 倍**（30 秒 → 169 秒）になりました（2 個の時間は、上の表の値です）。どちらも、区切りを増やすたびに、探索が重くなります。この表は、この環境（共有の CPU 数個）での 1 回の測定で、再現性の保証はありません。

### 剰余は重い

第 5 章で、数量・購入単位・日付をまとめて記号にしたハーネスは、500 秒で打ち切っても終わりませんでした。

```text
cargo kani --harness place_order_accepts_exactly_when_both_invariants_hold   （数量・購入単位・リードタイム・日付をすべて記号にし、購入単位 1000 以下）
500 秒で打ち切り。終わらなかった（Runtime decision procedure の後、SAT の探索が続いた）
```

64 ビットの剰余は、SAT ソルバにとって重い演算です。値の範囲を区切るか、ハーネスを分けるかしないと、終わりません。

### `unwind` が足りないと、失敗する

第 3 章のハーネスで、`unwind` を 2 にしてみます（3 件のコマンドには足りません）。

```text
	 - Description: "unwinding assertion loop 0"
	 - Description: "unwinding assertion loop 1"
	 - Status: FAILURE
Complete - 0 successfully verified harnesses, 1 failures, 1 total.
Failed Checks: unwinding assertion loop 1
```

Kani は、「ループの展開が足りない」という表明（`unwinding assertion`）を自分で足して、**失敗**として知らせます。黙って通りません。だから、`unwind` を小さくして通った、という誤読は起きません。

### 書かなかった性質は、見えない

第 4 章の「使えるかの判定を外す」誤実装は、Kani のハーネスが**通りました**。ハーネスが表明していたのは、総量と引き当てた数の合計だけで、使えないロットへの不干渉を表明していなかったからです。

```text
VERIFICATION:- SUCCESSFUL
Complete - 1 successfully verified harnesses, 0 failures, 1 total.
```

有界検査は、区切りの**中**を、全部調べます。しかし、**書いた表明**しか調べません。区切りと同じくらい、表明の漏れが、見落としの原因です。

### 前提が厳しすぎると、何も調べないまま通る

`kani::assume` で入力を絞りすぎると、**条件を満たす入力が 1 つもなく**、表明が空振りしても検証は成功します。これを見つけるのが `kani::cover!` です。「この条件に到達する入力がある」ことを確かめます。

この連載では、引当のハーネス（2 ロット）と購入単位のハーネスに、`cover!` を足しました（引き当てた場合、2 ロットにまたがる場合、倍数の場合、倍数でない場合）。実行結果は、`2 of 2 cover properties satisfied`（どちらのハーネスも）です。cover が `UNSATISFIABLE` になったら、前提が厳しすぎます。

### Kani が見つけた Rust の端

| 章 | 見つけたもの | proptest は |
| :-- | :-- | :-- |
| 1 | `i64::MIN` の前日が表せない | 見逃した（0/50） |
| 2 | 上限の境界（`>` と `>=`） | 見逃した |
| 5 | `i64` の足し算の桁あふれ | 見逃した（日付の範囲が狭い） |

どれも、**端の 1 点**です。ランダムな入力は、端を引きません。Kani は、端を含めて全部を調べるので、見つけます。

### 予想の答え合わせ

| 予想 | 答え |
| :-- | :-- |
| 1 | 全値を、記号として同時に調べる（1 つずつ実行するわけではない） |
| 2 | 実測では、1 件 → 2 件 → 4 件で、1.5 秒 → 8 秒 → 34 秒。倍率は一定ではないが、増え続ける |
| 3 | 失敗する（`unwinding assertion`）。黙って通らない |
| 4 | 通る。書かなかった性質は、調べない |

## Verus との使い分け

| 問い | Kani | Verus |
| :-- | :-- | :-- |
| 手を動かす量 | ハーネスを書く（数行） | 仕様・不変条件・補題を書く（数十行） |
| 範囲 | 区切った範囲だけ | 区切りなし |
| 反例 | 出る（具体的な入力） | 出ない（「証明できない」だけ） |
| 重い演算（剰余・掛け算） | 範囲を区切る必要がある | 補題が要る（第 2 章） |
| 実行時の検査と同じコードか | 同じ（`cargo kani`） | 同じ（`verus!` の中） |

使い分けの目安は、次のとおりです。

- **まず Kani**：整数の端や、小さな列の性質は、ハーネスを数行書けば、反例つきで分かります
- **範囲を区切れない性質は Verus**：履歴の長さ・ロット数に上限がない性質は、Verus の帰納で証明します
- **両方で書く**：同じ性質を両方で言うと、片方の見落とし（書き忘れ、区切り）を、もう片方が拾います（この連載の第 3・4・5 章）

## 規則で言うと

| 項目 | 保証すること | 保証しないこと |
| :-- | :-- | :-- |
| Kani | 区切った範囲の中の、すべての値で、**書いた表明**が成り立つ | 区切りの外、書かなかった性質 |
| Kani の失敗 | 具体的な反例が出る | — |
| Kani の通過 | 区切りの中に反例がない | 区切りの外に反例がないこと |

**このモデルが成り立たない場面**：ハーネスの `kani::any()` が、実際の入力の分布を、すべて覆っているとは限りません。外部のデータ（保存された履歴）は、`assume` で絞らずに、`applicable` を満たすかを実行時に検査する、という分担が要ります（この連載の Rust 版では、読み込みの検査を書いていません。第 9 章の `InMemoryEventStore` は、`decide` が返したイベントだけを保存します）。

## 練習問題

1. 第 5 章の `multiple_check` の範囲を、`quantity <= 1000 && unit <= 100` から `quantity <= 100000` に広げると、時間はどうなりますか
2. 第 4 章のハーネスに、使えないロットの不干渉の表明を足して、「使えるかの判定を外す」誤実装が見つかることを確かめてください
3. 第 3 章のハーネスのコマンドを 5 件にして、時間を測ってください。どの件数で、280 秒を超えますか
4. `kani::any::<u8>() % 3` の代わりに、`kani::any::<OrderCommand>()` を使うには、何が要りますか

<details>
<summary>ヒント</summary>

1. この連載では測っていません。手元で測ってください
2. 変更前のロットの列を別の `Vec` に写して、使えないロットだけ比べます
3. 4 件で 34 秒でした。5 件以上は測っていません。測って確かめてください
4. `kani::Arbitrary` を実装します（`#[derive(kani::Arbitrary)]` が使えるかは、型の中身によります）

</details>

## まとめ

- Kani は、`kani::any()` を記号にして、区切った範囲の中を全部調べます。区切りは、`unwind`・データの大きさ・値の範囲の 3 つです
- 区切りを大きくすると、時間は増え続けました。剰余は、範囲を区切らないと終わりませんでした
- `unwind` が足りないと、検査は**失敗します**。黙って通りません
- 書かなかった表明は、調べられません。第 4 章の誤実装が、その例です
- Verus は区切りなしに言えますが、反例は出ません。この連載では、同じ性質を両方で言い、見落としを補い合いました

次の第 7 章では、TLA+ のモデルと Rust の実装を、つなぎます。
