# 第 6 章 TLA+ で届け日変更を調べる：設計の段階で反例を見つける

届け日は、受注したあとで変更されることがあります。ただし、**もう出荷した受注の届け日は変えられません**（INV-08）。また、変更後の出荷日に花が足りないなら、変更は確定できません（INV-11）。

この 2 つを、実装の前に、設計の段階で確かめます。道具は **TLA+** と、モデル検査器の **TLC** です。TLC は、決めた範囲のすべての状態を調べ、守られていない約束があれば、そこへ至る**最短の道筋（反例）**を見せます。

## この章の地図

```plantuml
@startuml
title 届け日変更を含む状態の動き（この章のモデル）

[*] --> 未受付
未受付 --> 受注済 : PlaceOrder\n（出荷日に使えるロットを引当）
受注済 --> 受注済 : ChangeDate\n（引当を戻して、変更後の出荷日で引き当て直す）
受注済 --> 出荷済 : Ship\n（出荷日（届け日の前日）に、引当が足りていて、入荷済）
出荷済 --> [*]
@enduml
```

| 概念 | TLA+ のモデル（`Bouquet.tla`） |
| :-- | :-- |
| 状態 | 変数 `st`（受注の状態）、`dd`（届け日）、`alloc`（引当）、`avail`（残り）、`today`（現在日）ほか |
| 動作 | `PlaceOrder`・`ChangeDate`・`Ship`・`Arrive`・`Tick` |
| 検査する性質 | INV-08 は `ShippedDateFixed`（動作の性質）、INV-11 は `ReservedEnough`（不変条件） |
| 探索の範囲 | 受注 3・ロット 3・日数 4（`Bouquet.cfg`） |

> モデルには、未確定事項 3・5・9（キャンセル・在庫不足の受付・入荷の分割）を比べるための切り替えも入っています。この章では使いません（ADR 0007）。**単品は 1 種**に簡略化しています。

前提：第 1〜5 章を読んでいること。TLA+ を読んだことがなくても、読めるように書きます。

## 準備

Java 21 と、TLC の `tla2tools.jar` を使います。付属のスクリプトが、`tla2tools.jar` を `apps/bouquet/verification/.cache/` に取得して、構成ごとに期待どおりの結果（通る・反例が出る）かを照合します。反例が出る構成は、破れる性質の名前（`ShippedDateFixed` など）まで照合します。

```bash
apps/bouquet/verification/run-tla.sh Bouquet
```

`OK   Bouquet   期待=pass 実際=pass` と出れば準備完了です。実行は、筆者の環境では数秒です。

この章からのコマンドは、**リポジトリのルート**で実行します。反例の道筋を自分で見るときは、モデルのあるディレクトリで TLC を直接実行します（`run-tla.sh` は、結果の要約だけを出します）。

```bash
cd apps/bouquet/verification/tla
java -cp ../.cache/tla2tools.jar tlc2.TLC -deadlock -config Bouquet_NoStateCheck.cfg Bouquet
```

> TLC の出力は、日本語の文字列を含みます。出力が `???` と化けるときは、`LC_ALL=C.UTF-8` を付けて実行してください。

## 予想する

答えはこの章の最後の「予想の答え合わせ」にあります。

1. 「受注済でなくても、届け日を変更できる」設計にすると、どんな動きが約束を破りますか。何手で見つかるでしょう
2. 「変更後の出荷日に花が足りるか」を見ない設計にすると、どんな動きが約束を破りますか
3. 約束を守る設計で TLC を実行すると、調べる状態は何通りでしょう。反例が見つかるときに調べる状態は、それより多いでしょうか、少ないでしょうか
4. TLC が「反例なし」と言ったとき、保証されるのはどこまででしょう

## 考え方

### 状態・動作・性質

TLA+ では、システムを**状態**（変数の値の組）と、状態を変える**動作**で書きます。性質は、次の 2 種類です。

- **不変条件**：どの状態でも成り立つこと。例：`ReservedEnough`
- **動作の性質**：状態の変わり方についての約束。例：`ShippedDateFixed`（出荷済の受注の届け日は、動作の前後で変わらない）

TLC は、初期状態から、動作で行ける状態を**幅優先**ですべて調べます。幅優先なので、約束を破る状態が見つかったときの道筋は、短くなります。ただし、この連載の実行は複数のスレッド（`-workers auto`）なので、**最短であることは保証されません**。筆者は、反例の長さ（状態の数）を、実測した値として載せます。

### 範囲を決める

すべての状態を調べるので、範囲は有限に切ります。この章のモデルは、次のとおりです。

```text
SPECIFICATION Spec
CONSTANTS
  Orders = {"o1", "o2", "o3"}
  Lots = {"l1", "l2", "l3"}
  MaxDay = 4
  Need <- NeedDef
  Total <- TotalDef
  Expect <- ExpectDef
  CheckState = TRUE
  CheckStock = TRUE
  Unlimited = TRUE
  MaxChanges = 1
  AllowCancel = FALSE
  AcceptShort = FALSE
  Split = FALSE
  GuardTick = TRUE
INVARIANT TypeOK
INVARIANT ShippedAtMostOnce
INVARIANT NoDoubleAllocation
INVARIANT ReservedEnough
INVARIANT CancelledNeverShipped
INVARIANT ShippedWithinArrived
PROPERTY ShippedDateFixed
```

受注 `o1`〜`o3`、ロット `l1`〜`l3`、日数 4。`CheckState`・`CheckStock` が、この章で外して試す 2 つの検査です。範囲の外（単品が 2 種、受注が 4 つ）で何が起きるかは、このモデルは何も言いません。

## プログラミング

### 1. 引当の候補

出荷日までに入荷するロットから、必要な数量を引き当てる方法を、すべて列挙します（TLC が全部の組み合わせを試します）。

```tla
\* 出荷日 d-1 に使えるロットから、必要数量を引き当てる方法（予定在庫を含む）。
\* AcceptShort のときは必要数量に満たなくても受け付ける。
Alloc(o, d, av) ==
  { a \in [Lots -> 0..Need[o]] :
      /\ IF AcceptShort THEN Sum(a) <= Need[o] ELSE Sum(a) = Need[o]
      /\ \A l \in Lots : a[l] <= av[l] /\ (a[l] > 0 => Expect[l] <= d - 1) }
```

### 2. 届け日変更の動作

```tla
\* 届け日変更：引当を戻して、変更後の出荷日で引き当て直す（TLA+ では 1 ステップ）
ChangeDate(o) ==
  /\ IF CheckState THEN st[o] = "受注済" ELSE st[o] \in {"受注済", "出荷済"}
  /\ \E d \in 2..(MaxDay + 1) :
       /\ d - 1 >= today                       \* A-30
       /\ d # dd[o]
       /\ (Unlimited \/ changes[o] < MaxChanges)
       /\ IF CheckStock
          THEN \E a \in Alloc(o, d, [l \in Lots |-> avail[l] + alloc[o][l]]) :
                 /\ alloc' = [alloc EXCEPT ![o] = a]
                 /\ avail' = [l \in Lots |-> avail[l] + alloc[o][l] - a[l]]
          ELSE /\ alloc' = alloc
               /\ avail' = avail
       /\ dd' = [dd EXCEPT ![o] = d]
  /\ changes' = IF Unlimited THEN changes ELSE [changes EXCEPT ![o] = @ + 1]
  /\ UNCHANGED <<st, po, arrived, today, shipCount>>
```

読み方は次のとおりです。

- `CheckState` が真なら、受注済だけが変更できます（INV-08）。偽にすると、出荷済も通ります（Red 用）
- `CheckStock` が真なら、いまの引当を戻した在庫で、変更後の出荷日に足りる引当を探します（INV-11）。偽にすると、引当を変えずに届け日だけ書き換えます（Red 用）
- 変更後の出荷日は、現在日以上でなければなりません（仮定 A-30）

出荷の動作は、次のとおりです。

```tla
Ship(o) ==
  /\ st[o] = "受注済"
  /\ today = dd[o] - 1
  /\ Sum(alloc[o]) = Need[o]
  /\ \A l \in Lots : alloc[o][l] <= arrived[l] - ShippedUse(l)
  /\ st' = [st EXCEPT ![o] = "出荷済"]
  /\ shipCount' = [shipCount EXCEPT ![o] = @ + 1]
  /\ UNCHANGED <<dd, alloc, avail, po, arrived, today, changes>>
```

### 3. 約束を先に書く

INV-08 は「出荷済の受注の届け日は、動作の前後で変わらない」です。

```tla
\* INV-08：出荷済の受注の届け日は変わらない（動作の性質）
ShippedDateFixed == [][\A o \in Orders : st[o] = "出荷済" => dd'[o] = dd[o]]_vars
```

INV-11 は「受注済の受注は、いまの届け日の出荷日に使えるロットだけで、必要数量を引き当てている」です。

```tla
\* INV-11：受注済の受注は、現在の届け日の出荷日に使えるロットだけで引き当てている。
\* AcceptShort でないとき、必要数量ちょうどを引き当てている。
ReservedEnough ==
  \A o \in Orders :
    st[o] = "受注済" =>
      /\ (AcceptShort \/ Sum(alloc[o]) = Need[o])
      /\ \A l \in Lots : alloc[o][l] > 0 => Expect[l] <= dd[o] - 1
```

### 4. 受注済の検査を外す（Red、C-01）

`CheckState = FALSE` にして（`Bouquet_NoStateCheck.cfg`）、TLC を実行しました。

```text
$ java -cp tla2tools.jar tlc2.TLC -deadlock -workers auto -config Bouquet_NoStateCheck.cfg Bouquet
（TLC の出力から、起動時の行（Java の設定・ファイルの読み込み・構文の処理・一時ファイルの場所）を省いた）
Finished computing initial states: 1 distinct state generated at 2026-12-22 02:26:43.
Error: Action property ShippedDateFixed is violated.
Error: The behavior up to this point is:
State 1: <Initial predicate>
/\ changes = [o1 |-> 0, o2 |-> 0, o3 |-> 0]
/\ st = [o1 |-> "未受付", o2 |-> "未受付", o3 |-> "未受付"]
/\ alloc = [ o1 |-> [l1 |-> 0, l2 |-> 0, l3 |-> 0],
  o2 |-> [l1 |-> 0, l2 |-> 0, l3 |-> 0],
  o3 |-> [l1 |-> 0, l2 |-> 0, l3 |-> 0] ]
/\ today = 1
/\ shipCount = [o1 |-> 0, o2 |-> 0, o3 |-> 0]
/\ dd = [o1 |-> 0, o2 |-> 0, o3 |-> 0]
/\ po = [l1 |-> "入荷済", l2 |-> "発注済", l3 |-> "発注済"]
/\ avail = [l1 |-> 2, l2 |-> 2, l3 |-> 2]
/\ arrived = [l1 |-> 2, l2 |-> 0, l3 |-> 0]

State 2: <PlaceOrder("o1") line 76, col 3 to line 83, col 57 of module Bouquet>
/\ changes = [o1 |-> 0, o2 |-> 0, o3 |-> 0]
/\ st = [o1 |-> "受注済", o2 |-> "未受付", o3 |-> "未受付"]
/\ alloc = [ o1 |-> [l1 |-> 1, l2 |-> 0, l3 |-> 0],
  o2 |-> [l1 |-> 0, l2 |-> 0, l3 |-> 0],
  o3 |-> [l1 |-> 0, l2 |-> 0, l3 |-> 0] ]
/\ today = 1
/\ shipCount = [o1 |-> 0, o2 |-> 0, o3 |-> 0]
/\ dd = [o1 |-> 2, o2 |-> 0, o3 |-> 0]
/\ po = [l1 |-> "入荷済", l2 |-> "発注済", l3 |-> "発注済"]
/\ avail = [l1 |-> 1, l2 |-> 2, l3 |-> 2]
/\ arrived = [l1 |-> 2, l2 |-> 0, l3 |-> 0]

State 3: <Ship("o1") line 128, col 3 to line 134, col 64 of module Bouquet>
/\ changes = [o1 |-> 0, o2 |-> 0, o3 |-> 0]
/\ st = [o1 |-> "出荷済", o2 |-> "未受付", o3 |-> "未受付"]
/\ alloc = [ o1 |-> [l1 |-> 1, l2 |-> 0, l3 |-> 0],
  o2 |-> [l1 |-> 0, l2 |-> 0, l3 |-> 0],
  o3 |-> [l1 |-> 0, l2 |-> 0, l3 |-> 0] ]
/\ today = 1
/\ shipCount = [o1 |-> 1, o2 |-> 0, o3 |-> 0]
/\ dd = [o1 |-> 2, o2 |-> 0, o3 |-> 0]
/\ po = [l1 |-> "入荷済", l2 |-> "発注済", l3 |-> "発注済"]
/\ avail = [l1 |-> 1, l2 |-> 2, l3 |-> 2]
/\ arrived = [l1 |-> 2, l2 |-> 0, l3 |-> 0]

State 4: <ChangeDate("o1") line 101, col 3 to line 114, col 52 of module Bouquet>
/\ changes = [o1 |-> 0, o2 |-> 0, o3 |-> 0]
/\ st = [o1 |-> "出荷済", o2 |-> "未受付", o3 |-> "未受付"]
/\ alloc = [ o1 |-> [l1 |-> 0, l2 |-> 1, l3 |-> 0],
  o2 |-> [l1 |-> 0, l2 |-> 0, l3 |-> 0],
  o3 |-> [l1 |-> 0, l2 |-> 0, l3 |-> 0] ]
/\ today = 1
/\ shipCount = [o1 |-> 1, o2 |-> 0, o3 |-> 0]
/\ dd = [o1 |-> 3, o2 |-> 0, o3 |-> 0]
/\ po = [l1 |-> "入荷済", l2 |-> "発注済", l3 |-> "発注済"]
/\ avail = [l1 |-> 2, l2 |-> 1, l3 |-> 2]
/\ arrived = [l1 |-> 2, l2 |-> 0, l3 |-> 0]

3769 states generated, 820 distinct states found, 714 states left on queue.
The depth of the complete state graph search is 6.
Finished in 01s at (2026-12-22 02:26:43)
```

`ShippedDateFixed` が破られました。道筋（反例）は 4 つの状態です。

1. 初期状態
2. `PlaceOrder("o1")`：受注 `o1` を受け付ける。届け日は 2
3. `Ship("o1")`：`o1` を出荷する。状態は出荷済
4. `ChangeDate("o1")`：**出荷済の `o1` の届け日が 2 から 3 に変わってしまう**

「出荷した後に、届け日を変える」が通ってしまう設計の漏れが、実装を書く前に見つかりました。

> 上は、この出力の道筋の読み方です。実行すると、引き当てるロットなどの細部が違うことがあります（本章の最後に書きます）。

### 5. 在庫の検査を外す（Red、C-02）

`CheckStock = FALSE` にして（`Bouquet_NoStockCheck.cfg`）、TLC を実行しました。

```text
$ java -cp tla2tools.jar tlc2.TLC -deadlock -workers auto -config Bouquet_NoStockCheck.cfg Bouquet
（TLC の出力から、起動時の行（Java の設定・ファイルの読み込み・構文の処理・一時ファイルの場所）を省いた）
Finished computing initial states: 1 distinct state generated at 2026-12-22 02:26:44.
Error: Invariant ReservedEnough is violated.
Error: The behavior up to this point is:
State 1: <Initial predicate>
/\ changes = [o1 |-> 0, o2 |-> 0, o3 |-> 0]
/\ st = [o1 |-> "未受付", o2 |-> "未受付", o3 |-> "未受付"]
/\ alloc = [ o1 |-> [l1 |-> 0, l2 |-> 0, l3 |-> 0],
  o2 |-> [l1 |-> 0, l2 |-> 0, l3 |-> 0],
  o3 |-> [l1 |-> 0, l2 |-> 0, l3 |-> 0] ]
/\ today = 1
/\ shipCount = [o1 |-> 0, o2 |-> 0, o3 |-> 0]
/\ dd = [o1 |-> 0, o2 |-> 0, o3 |-> 0]
/\ po = [l1 |-> "入荷済", l2 |-> "発注済", l3 |-> "発注済"]
/\ avail = [l1 |-> 2, l2 |-> 2, l3 |-> 2]
/\ arrived = [l1 |-> 2, l2 |-> 0, l3 |-> 0]

State 2: <PlaceOrder("o1") line 76, col 3 to line 83, col 57 of module Bouquet>
/\ changes = [o1 |-> 0, o2 |-> 0, o3 |-> 0]
/\ st = [o1 |-> "受注済", o2 |-> "未受付", o3 |-> "未受付"]
/\ alloc = [ o1 |-> [l1 |-> 0, l2 |-> 1, l3 |-> 0],
  o2 |-> [l1 |-> 0, l2 |-> 0, l3 |-> 0],
  o3 |-> [l1 |-> 0, l2 |-> 0, l3 |-> 0] ]
/\ today = 1
/\ shipCount = [o1 |-> 0, o2 |-> 0, o3 |-> 0]
/\ dd = [o1 |-> 3, o2 |-> 0, o3 |-> 0]
/\ po = [l1 |-> "入荷済", l2 |-> "発注済", l3 |-> "発注済"]
/\ avail = [l1 |-> 2, l2 |-> 1, l3 |-> 2]
/\ arrived = [l1 |-> 2, l2 |-> 0, l3 |-> 0]

State 3: <ChangeDate("o1") line 101, col 3 to line 114, col 52 of module Bouquet>
/\ changes = [o1 |-> 0, o2 |-> 0, o3 |-> 0]
/\ st = [o1 |-> "受注済", o2 |-> "未受付", o3 |-> "未受付"]
/\ alloc = [ o1 |-> [l1 |-> 0, l2 |-> 1, l3 |-> 0],
  o2 |-> [l1 |-> 0, l2 |-> 0, l3 |-> 0],
  o3 |-> [l1 |-> 0, l2 |-> 0, l3 |-> 0] ]
/\ today = 1
/\ shipCount = [o1 |-> 0, o2 |-> 0, o3 |-> 0]
/\ dd = [o1 |-> 2, o2 |-> 0, o3 |-> 0]
/\ po = [l1 |-> "入荷済", l2 |-> "発注済", l3 |-> "発注済"]
/\ avail = [l1 |-> 2, l2 |-> 1, l3 |-> 2]
/\ arrived = [l1 |-> 2, l2 |-> 0, l3 |-> 0]

250 states generated, 176 distinct states found, 159 states left on queue.
The depth of the complete state graph search is 5.
Finished in 00s at (2026-12-22 02:26:44)
```

`ReservedEnough` が破られました。道筋は 3 つの状態です。

1. 初期状態
2. `PlaceOrder("o1")`：届け日は 3（出荷日は 2）。出荷日までに入荷するロット `l2`（入荷予定日 2）から引き当てる
3. `ChangeDate("o1")`：届け日を 2（出荷日は 1）に変える。引当を変えないので、**出荷日の 1 日に、まだ入荷していないロットを引き当てたまま**になる

### 6. 検査を戻すと通る（Green）

`CheckState`・`CheckStock` を真に戻した `Bouquet.cfg` で、TLC を実行しました。

```text
$ java -cp tla2tools.jar tlc2.TLC -deadlock -workers auto -config Bouquet.cfg Bouquet
（TLC の出力から、起動時の行（Java の設定・ファイルの読み込み・構文の処理・一時ファイルの場所）を省いた）
Finished computing initial states: 1 distinct state generated at 2026-12-22 02:26:38.
Model checking completed. No error has been found.
  Estimates of the probability that TLC did not check all reachable states
  because two distinct states had the same fingerprint:
  calculated (optimistic):  val = 1.6E-10
  based on the actual fingerprints:  val = 6.2E-13
208281 states generated, 15567 distinct states found, 0 states left on queue.
The depth of the complete state graph search is 14.
The average outdegree of the complete state graph is 1 (minimum is 0, the maximum 30 and the 95th percentile is 2).
Finished in 04s at (2026-12-22 02:26:42)
```

`No error has been found`。調べた状態は、出力の `distinct states found` の行のとおりです。**この範囲では**、INV-08・INV-11 は守られています。

### 7. 反例を Scala の約束にする

TLA+ のモデルは、Scala の Decider を機械的に生成するものではありません。反例が教えてくれた「足りない前提」を、**人が** Decider に写します。C-01 と C-02 は、実装では次の約束になりました。

届け日変更のコマンドは、変更後の出荷日に花が足りるか（`stockEnough`）を引数に受けます。在庫の判定は在庫側が行い、結果だけを渡します（ADR 0008）。実装では、旧い引当を解放した在庫に対して、`InventoryDecider` が引当を受け付けるかどうかを、殻の `CommandHandler` が確かめて渡します。

人が写したものと、写していないものは、次のとおりです（全体レビューの指摘で、書き足しました）。

```scala
/** 届け日変更（BUC-04）。`stockEnough` は、変更後の出荷日に花材が足りるか（INV-11）。在庫の判定は、殻（`CommandHandler`）が、旧い
  * 引当を解放した在庫に対する `InventoryDecider` の引当の可否で行い、結果だけをここに渡す（ADR 0008）。
  */
case class ChangeDeliveryDate(orderId: OrderId, newDate: DeliveryDate, stockEnough: Boolean) extends OrderCommand
```

INV-08（出荷済には、どの変更も通らない）は、足りる場合でも拒否する補題です。

```scala
/** INV-08：出荷済の受注には、どの届け日変更も通らない（足りる場合でも）。 */
def shippedOrderRejectsDateChange(order: Order, c: ChangeDeliveryDate): Boolean = {
  OrderDecider.decide(Shipped(order), c).isLeft
}.holds
```

INV-11（通るのは、足りるときだけ）も、補題になっています。

```scala
/** INV-11：届け日変更が通るのは、変更後の出荷日に花材が足りる場合だけ。通ったあとの出荷日は新しい届け日の前日。 */
def changeDateOnlyWhenStockEnough(state: OrderState, c: ChangeDeliveryDate): Boolean = {
  OrderDecider.decide(state, c) match
    case Right(Cons(DeliveryDateChanged(_, nd, ns), Nil())) => c.stockEnough &&
      nd == c.newDate &&
      ns.day.value + 1 == nd.day.value
    case Right(_)                                           => false
    case Left(_)                                            => true
}.holds
```

第 3 章の最後で触れた、`OrderPropertySpec` の INV-08・INV-11 のテストが、この 2 つの約束を ScalaCheck で確かめています。

| 論点 | TLA+ のモデル | Scala の実装 |
| :-- | :-- | :-- |
| 引当の対象 | 入荷予定日までに入荷するロット（未入荷のロットも、予定日で引き当てる） | 入荷済のロットだけ（発注と在庫の接続は、`application` にありません） |
| 品質維持期限 | **ありません**（条件は入荷予定日だけ） | `usableOn` で検査します |
| 受注・出荷の日付 | `d - 1 >= today`、出荷は `today = dd - 1` | `CommandHandler` の `placeOrder`・`ship` は現在日を受け取らず、検査しません |
| 届け日変更の回数の上限・過去日の拒否 | 変更の回数に上限（A-35）、`d - 1 >= today`（A-30） | Stainless の証明の外の `CommandHandler` が検査します |
| 出荷日の当日に出荷する運用 | `GuardTick` で強制 | 対応する仕組みがありません |

この差は、モデルで見つけた反例が、実装でも同じ形で起きるとは限らないことを意味します。たとえば C-02 は、未入荷のロットを引当に持つ反例ですが、実装の `stockEnough` は入荷済のロットだけを見ます。期限切れの側は、TLA+ では調べていません。

### 予想の答え合わせ

| 予想 | 答え |
| :-- | :-- |
| 1 | 出荷済の受注の届け日が変わる。見つかった道筋は、`PlaceOrder` → `Ship` → `ChangeDate` の 4 つの状態（C-01。前の節の出力） |
| 2 | 出荷日までに入荷していないロットを、引当に持ったままになる。道筋は、`PlaceOrder` → `ChangeDate` の 3 つの状態（C-02。前の節の出力） |
| 3 | 約束を守る設計では、出力の `distinct states found` の行の数だけ調べて、反例なしで終わる。反例が見つかる構成は、見つかった時点で止まるので、調べる状態が少ない（前の節の 3 つの出力を比べてください） |
| 4 | この範囲（受注 3・ロット 3・日数 4・単品 1 種）のすべての動きで、約束が守られること。範囲の外は何も言わない |

反例の状態数は、実行のたびに少し変わります。TLC は複数のスレッドで探索するためで、筆者が同じ構成を 2 回実行したところ、C-01 で調べた状態数が 796 と 820 でした。変わらなかったのは、破られる約束と、道筋の長さ（状態の数）です（この 2 回の実行で。1 スレッドなら最短になりますが、筆者は 1 スレッドでは確かめていません）。

## 規則で言うと

| 項目 | 保証すること | 保証しないこと |
| :-- | :-- | :-- |
| INV-08・INV-11 | モデルの範囲のすべての動きで、約束が守られる | 範囲の外（単品が複数、受注・ロットが増える、日数が長い） |
| モデルと実装 | 反例から、足りない前提を 1 文で言える | モデルを実装に自動で変換することはできない。人が写すので、**写し間違い**はこの検査の外 |
| 時間 | 日は 1 日ずつ進む離散の値 | 時刻・タイムゾーン・日をまたぐ処理 |
| 並行 | 動作は 1 つずつ起きる（インターリーブ） | 同じロットを 2 つの処理が同時に引き当てる問題。第 8 章（SPIN） |

**このモデルが成り立たない場面**：このモデルは、届け日変更を**1 つの動作**（引当を戻して、引き当て直す）として書いています。実際のシステムでは、これが複数の操作（読んで、判断して、書く）に分かれ、その間に別の処理が入るかもしれません。分かれたときに何が起きるかは、第 8 章で調べます。

## 練習問題

1. `Bouquet.cfg` の `MaxDay` を 4 から 5 に変えて TLC を実行してください。調べる状態の数はどうなりますか。変える前と比べてください
2. `ChangeDate` の `d - 1 >= today`（変更後の出荷日は現在日以上。仮定 A-30）を消すと、`Bouquet.cfg` で破られる性質はあるでしょうか。第 7 章の `Bouquet_L.cfg` では、どうでしょうか。実行して確かめてください（消したら元に戻します）
3. 反例の状態数が実行のたびに変わるのに、反例の長さ（C-01 の 4 つの状態）は変わらないのはなぜですか

<details>
<summary>ヒント</summary>

1. 筆者が測ったところ、`MaxDay = 5` では反例なしで、調べた状態は 41,434 でした（`MaxDay = 4` は 15,567）。日数を 1 日増やすと、状態は約 2.7 倍です
2. 筆者が測ったところ、`Bouquet.cfg` では**何も破られず**、反例なしで終わりました（調べた状態は 33,383）。一方、`Bouquet_L.cfg` では、`OrderEventuallyShipped`（L-01）が破られました。この章の安全性の性質は、A-30 を守る性質を持たないので、通ります。A-30 を外した影響は、「いつかは出荷される」という約束で初めて見えます。筆者は、反例の道筋を読んでいません
3. TLC は幅優先で探索します。浅い層から調べるので、違反が見つかる層は、同じ構成なら近くなります。筆者の実行では、状態数が変わっても、道筋の長さは変わりませんでした。複数のスレッドでは、最短であることまでは保証されません

</details>

## まとめ

- TLA+ と TLC で、届け日変更の設計を、実装の前に調べました
- 受注済の検査を外すと、出荷済の届け日が変わる短い道筋（4 つの状態）が見つかりました。在庫の検査を外すと、入荷前のロットを引当に持ったままになる道筋（3 つの状態）が見つかりました
- 検査を戻すと、この範囲では反例なしで終わります。保証は、範囲の中だけです
- 反例は、人が Scala の Decider の引数（`stockEnough`）と補題に写しました

次の第 7 章では、「いつかは起きる」という約束（Liveness）を調べます。公平性という前提が、なぜ要るのかが見えてきます。
