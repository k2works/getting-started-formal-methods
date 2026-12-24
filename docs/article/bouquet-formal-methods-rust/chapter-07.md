# 第 7 章 「いつかは起きる」を調べる：Verus が言えないことと、モデルとの照合

第 6 章までに調べたのは、「ある状態にならない」という約束（**安全性**）でした。この章では、もう一つの種類の約束、**「いつかは起きる」**（**活性**）を扱います。

- **L-01**：受注済の受注は、いつかは出荷済になる
- **L-02**：発注済の発注は、いつかは入荷済になる

「いつかは起きる」は、Verus にも Kani にも、言えません。この章は、**言えない理由**を確かめ、言える場所（TLA+ のモデル）に任せ、そのうえで、**モデルが出した反例を、Rust の実装に流して照合**します。TLA+ のモデルは、Scala 版の第 6〜7 章と**同じファイル**（`apps/bouquet/verification/tla/Bouquet.tla`）です。

## この章の地図

```plantuml
@startuml
title 安全性と活性、それを調べる場所

rectangle "安全性\n「ある状態にならない」\nINV-02〜10 など" as S
rectangle "活性\n「いつかは起きる」\nL-01・L-02" as L

rectangle "Verus・Kani\n（コードの有限の実行）" as V
rectangle "TLC\n（モデルの無限の動き）" as T
rectangle "トレース照合\n（モデルの反例 → decide・evolve）" as R

S --> V
S --> T
L --> T
T --> R : 反例の列
R --> V : 実装が拒む一歩
@enduml
```

| 概念 | 場所 |
| :-- | :-- |
| 「いつかは」`P ~> Q` | TLA+ の `Bouquet.tla`（`OrderEventuallyShipped`・`PurchaseEventuallyArrives`） |
| 動作が起きる保証（公平性）、日の進め方、変更回数の上限 | モデルの前提（`Fairness`・`GuardTick`・`MaxChanges`） |
| モデルの反例を実装に流す | `domain/src/order/trace.rs`（テスト） |

前提：第 3 章（`decide`・`evolve`）を読んでいること。

## 準備

TLC（`tla2tools.jar`）は、付属のスクリプトが取得します（Java が要ります）。

```bash
apps/bouquet/verification/run-tla.sh Bouquet_NoStateCheck Bouquet_NoStockCheck
```

```bash
cd apps/bouquet-rust
cargo test -p bouquet-domain trace
```

## 予想する

答えはこの章の最後の「予想の答え合わせ」にあります。

1. Verus で、「受注済はいつか出荷済になる」を証明できますか。できないなら、何が足りませんか
2. TLC が、安全性の約束を破る動作列（反例）を出したとき、その列を Rust の `decide` に流すと、どうなりますか
3. モデルにある「今日」の時計は、Rust の `decide` にありますか。ないとき、何が起きますか
4. 公平性を置かずに調べると、L-01 は成り立ちますか
5. 3 つの前提を置いて「反例なし」と出たとき、Rust の実装について何が言えますか

## 考え方

### 活性は、有限の実行からは言えない

Verus が証明するのは、**関数が戻ったとき**の約束（事後条件）と、ループが回るたびの約束（不変条件）です。どちらも、有限の実行についての約束です。

「いつかは出荷済になる」は、**無限に続く動き**のすべてについての約束です。しかも、「動きが止まったままにならない」「日が進み続ける」といった、**実行環境についての前提**が要ります。関数の事後条件には、この前提を書く場所がありません。Kani も同じで、有限の長さの実行しか調べません。

だから、活性は TLA+ のモデルに任せます。モデルは、前提を**公平性**（動作が実行できる状態が続けば、いつかは起きる）として明示し、TLC が無限の動きを、輪（同じ状態に戻る）を使って調べます。

### モデルの前提は、Rust のどこにあるか

TLC が L-01・L-02 を「通る」と言うのは、3 つの前提を置いたときだけです（Scala 版の第 7 章。反例は C-03・C-04・C-05）。

| モデルの前提 | モデルでの書き方 | Rust 版の実装では |
| :-- | :-- | :-- |
| 動作は、起こせるなら、いつかは起こる（公平性） | `WF_vars(Tick)` など | 実行環境の責任。**コードには書けない**（出荷を実行する運用が続くこと） |
| 出荷日が来た受注済があれば、日を進めない（A-33） | `GuardTick` | `decide` には時計がない。**日の進め方は、この実装の外** |
| 届け日の変更は、1 件につき 3 回まで（A-35） | `MaxChanges = 3` | **まだ書いていない**。Scala 版は application の `CommandHandler` が持つ。Rust 版には application がないので、第 9 章で扱う予定（計画の段階） |

つまり、Rust の実装が受け持つのは、モデルの**1 回の動作**（`PlaceOrder`・`Ship`・`ChangeDate` が、いつ許され、いつ拒まれるか）です。動作の**つなぎ方**（いつ、どれが起きるか）は、モデルの側にあります。

### トレース照合

そこで、**1 回の動作が、モデルと実装で同じ判断をするか**を、反例の列で確かめます。TLC は、検査の一部をわざと外した構成で、約束が破られる最短の動作列を出します。その列を、実装に流します。実装が**破れる一歩を拒めば**、モデルが外していた検査を、実装は持っています。

> この照合は、**列を手で書き写したテスト**です。TLC の出力を自動で読む仕組みは作っていません。列は短いので、書き写しで十分と判断しました。モデルを変えたら、列も書き直します。

## プログラミング

### 1. モデルの反例を出す

検査（受注済のときだけ届け日を変えられる）を外した構成 `Bouquet_NoStateCheck` で、TLC に反例を出させます。

```text
Error: Action property ShippedDateFixed is violated.
State 1: <Initial predicate>
State 2: <PlaceOrder("o1")>
State 3: <Ship("o1")>
State 4: <ChangeDate("o1")>
2084 states generated, 481 distinct states found, 422 states left on queue.
```

動作列は、`PlaceOrder("o1")` → `Ship("o1")` → `ChangeDate("o1")` です。**出荷した後に、届け日を変えています**（`ShippedDateFixed`、INV-08 が破れる）。

### 2. 実装に流す

```rust
/// コマンドを判断し、出たイベントをすべて適用した状態を返す（`Decider` の 1 手）
fn step(state: OrderState, command: OrderCommand) -> Result<OrderState, OrderError> {
    let events: Vec<OrderEvent> = decide(state, command)?;
    Ok(events.into_iter().fold(state, evolve))
}
```

```rust
/// `Bouquet_NoStateCheck` の反例（`ShippedDateFixed` が破れる）。
/// モデルの動作列：PlaceOrder("o1")（届け日 2）→ Ship("o1") → ChangeDate("o1")（届け日 3）
#[test]
fn the_trace_that_changes_the_date_after_shipping_is_stopped_at_the_last_step() {
    let s1 = step(OrderState::Initial, place(2)).expect("PlaceOrder は通る");
    assert_eq!(placed(s1).ship_date, 1, "モデルの出荷日 d - 1 と同じ");

    let s2 = step(s1, OrderCommand::Ship { order_id: 1 }).expect("Ship は通る");
    assert!(matches!(s2, OrderState::Shipped(_)));

    let s3 = step(
        s2,
        OrderCommand::ChangeDeliveryDate { order_id: 1, new_date: 3, stock_enough: true },
    );
    assert_eq!(s3, Err(OrderError::AlreadyShipped { order_id: 1 }), "モデルが外していた検査を、実装は持つ");
}
```

実装は、3 手目の `ChangeDeliveryDate` を `AlreadyShipped` で拒みます。モデルの数字（届け日 2 と 3）は、実装のコマンドの数字と同じです。

**テストが本当に効くか**を確かめます。`Shipped` の分岐が返すエラーを、わざと別のもの（`NotPlaced`）に変えます。

```text
test order::trace::tests::the_decider_has_no_clock_so_an_early_shipment_is_accepted ... ok
test order::trace::tests::the_trace_that_changes_the_date_without_enough_stock_is_stopped_at_the_last_step ... ok
test order::trace::tests::the_trace_that_changes_the_date_after_shipping_is_stopped_at_the_last_step ... FAILED
assertion `left == right` failed: モデルが外していた検査を、実装は持つ
  left: Err(NotPlaced { order_id: 1 })
 right: Err(AlreadyShipped { order_id: 1 })
test result: FAILED. 2 passed; 1 failed; 0 ignored; 0 measured; 49 filtered out; finished in 0.00s
```

テストは落ちます（変更は元に戻しました）。

### 3. 在庫の検査を外した反例

もう一つ、`Bouquet_NoStockCheck` の反例です。受注した後、届け日を早めると、変更後の出荷日に花材が足りません。

```text
Error: Invariant ReservedEnough is violated.
State 1: <Initial predicate>
State 2: <PlaceOrder("o1")>
State 3: <ChangeDate("o1")>
65 states generated, 59 distinct states found, 55 states left on queue.
```

```rust
/// `Bouquet_NoStockCheck` の反例（`ReservedEnough` が破れる）。
/// モデルの動作列：PlaceOrder("o1")（届け日 3）→ ChangeDate("o1")（届け日 2。変更後の出荷日に花材が足りない）
#[test]
fn the_trace_that_changes_the_date_without_enough_stock_is_stopped_at_the_last_step() {
    let s1 = step(OrderState::Initial, place(3)).expect("PlaceOrder は通る");

    let s2 = step(
        s1,
        OrderCommand::ChangeDeliveryDate { order_id: 1, new_date: 2, stock_enough: false },
    );
    assert_eq!(
        s2,
        Err(OrderError::InsufficientStock { order_id: 1, ship_date: 1 }),
        "足りるかは、コマンドが持ち込む（INV-11）。足りないなら、拒む"
    );
    assert_eq!(placed(s1).delivery_date, 3, "拒んだので、状態は変わらない");
}
```

実装は、`stock_enough: false` のコマンドを `InsufficientStock` で拒みます。ここで見落としてはいけない点があります。**足りるかどうかは、`decide` が調べず、コマンドが持ち込む値**です。モデルの `ChangeDate` は、在庫を自分で調べます。実装の `decide` は、呼び出し側（Scala 版では application）が正しく計算することを**信じています**。この列の照合が確かめたのは、「`false` を渡せば拒む」ところまでです。

こちらも、`!stock_enough` の検査を外して確かめます。

```text
test order::trace::tests::the_decider_has_no_clock_so_an_early_shipment_is_accepted ... ok
test order::trace::tests::the_trace_that_changes_the_date_after_shipping_is_stopped_at_the_last_step ... ok
test order::trace::tests::the_trace_that_changes_the_date_without_enough_stock_is_stopped_at_the_last_step ... FAILED
assertion `left == right` failed: 足りるかは、コマンドが持ち込む（INV-11）。足りないなら、拒む
  left: Ok(Placed(Order { id: 1, customer: 10, product: 20, quantity: Quantity { value: 1 }, destination: 30, delivery_date: 2, ship_date: 1 }))
 right: Err(InsufficientStock { order_id: 1, ship_date: 1 })
test result: FAILED. 2 passed; 1 failed; 0 ignored; 0 measured; 49 filtered out; finished in 0.00s
```

### 4. 実装に時計がないこと

モデルの `Ship` は、「今日 = 届け日 - 1」のときだけ起きます。実装の `decide` は、日付を引数にもらいません。

```rust
/// モデルの `Ship` は「今日 = 届け日 - 1」を要求する（時計がある）。Rust の `decide` には時計がない。
/// 日が来る前の出荷は、この実装では**止まらない**。時間の約束は、モデルにだけある
#[test]
fn the_decider_has_no_clock_so_an_early_shipment_is_accepted() {
    let s1 = step(OrderState::Initial, place(100)).expect("PlaceOrder は通る");
    let s2 = step(s1, OrderCommand::Ship { order_id: 1 });
    assert!(matches!(s2, Ok(OrderState::Shipped(_))));
}
```

届け日が 100 の受注を、日が来る前に出荷できます。モデルでは、この動作列は存在しません。**時間についての約束は、モデルにだけあり、この実装の `decide` は守りません**。守るのは、日を進める側（時計とつなぐ層）です。第 7 章が示したのは、活性だけでなく、**安全性にも、時間にまつわるものがある**ということです。

### 5. 公平性を置くと通る（モデルの結果）

L-01・L-02 を調べる構成の結果です（Scala 版と同じモデルと構成。反例の列は、Scala 版の第 7 章に詳しくあります）。

```text
OK   Bouquet_NoStateCheck     期待=fail=ShippedDateFixed 実際=fail  651 状態
OK   Bouquet_NoStockCheck     期待=fail=ReservedEnough 実際=fail  81 状態
OK   Bouquet_L_NoFair         期待=fail=OrderEventuallyShipped,PurchaseEventuallyArrives 実際=fail  21228 状態
OK   Bouquet_L_Unlimited      期待=fail=OrderEventuallyShipped,PurchaseEventuallyArrives 実際=fail  4793 状態
OK   Bouquet_L_NoTickGuard    期待=fail=OrderEventuallyShipped 実際=fail  234519 状態
OK   Bouquet_L                期待=pass 実際=pass  771651 状態
```

`Bouquet_L` が通り、公平性を外した構成・変更の上限を外した構成・日の進め方に制限がない構成が、それぞれ破れます。

### 予想の答え合わせ

1. **できません**。Verus が言えるのは、有限の実行の約束です。「いつかは」は、無限の動きと、実行環境の前提（公平性）についての約束で、事後条件の形で書けません
2. **拒みます**。`ChangeDeliveryDate` は、出荷済なら `AlreadyShipped`、在庫が足りないなら `InsufficientStock` で拒まれます（モデルが外していた検査を、実装は持つ）
3. **ありません**。日が来る前の出荷は、実装では止まりません。時間の約束は、モデルにだけあります
4. **成り立ちません**。公平性がないと、止まったままの動きがあります（結果の `Bouquet_L_NoFair`）
5. **1 回の動作の判断が、モデルと同じ**ことまでです。動作のつなぎ方（公平性・日の進め方・変更回数の上限）は、実装の外か、まだ書いていない部分にあります

## 規則で言うと

| 項目 | 保証すること | 保証しないこと |
| :-- | :-- | :-- |
| L-01・L-02（モデル） | 3 つの前提と、範囲（受注 3・ロット 3・日数 4）のもとで、「いつかは」が成り立つ | 前提が現実で守られること。「いつまでに」（期限） |
| トレース照合 | 反例の列（2 本）の、破れる一歩を、実装は拒む | 列以外の動作が同じ判断をすること。`stock_enough` が正しく計算されること |
| `decide`（時計なし） | コマンドの値が与えられたときの判断 | 日付の前後の約束（日が来る前の出荷など） |

## 練習問題

1. `trace.rs` の在庫の列で、`stock_enough: false` を `true` に変えると、最後の一歩は通ります。通ってよいのでしょうか。モデルの `ChangeDate`（`CheckStock`）と見比べて答えてください
2. モデルの `ChangeDate` が `d - 1 >= today`（出荷日が今日以降）を要求していることを、`Bouquet.tla` で確かめてください。実装の `decide` に、この検査はありますか。ないなら、どこで守るべきでしょう
3. `Bouquet_L.cfg` の `MaxChanges` を 4 にして、L-01 が成り立つか予想し、実行してください（筆者は測っていません。3 回で約 6 分かかります）

## まとめ

- 活性（いつかは）は、Verus にも Kani にも言えません。有限の実行と、公平性という前提が、事後条件に書けないからです
- モデル（TLA+）の前提（公平性・日の進め方・変更回数の上限）は、Rust の実装の**外**か、**まだ書いていない部分**にあります
- モデルが出した反例を `decide`・`evolve` に流すと、モデルが外していた検査を実装が持つかを確かめられます。ただし、見えるのは、**1 回の動作の判断**だけです
- 実装には時計がありません。時間にまつわる約束は、モデルにだけあります
