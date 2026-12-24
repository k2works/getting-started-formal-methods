# 第 7 章 「いつかは起きる」を調べる：公平性という前提を見つける

第 6 章で調べたのは、「ある状態にならない」という約束（安全性）でした。この章では、もう一つの種類の約束、**「いつかは起きる」**（活性）を調べます。

- **L-01**：受注済の受注は、いつかは出荷済になる
- **L-02**：発注済の発注は、いつかは入荷済になる

「いつかは起きる」は、何もしなければ、起きなくて当然です。TLC に確かめさせると、**約束が成り立つために、置いている前提**が次々に見えてきます。

## この章の地図

```plantuml
@startuml
title この章で調べる「いつかは」

state 受注済
state 出荷済
state 発注済
state 入荷済

受注済 --> 出荷済 : L-01\n（受注済 ~> 出荷済）
発注済 --> 入荷済 : L-02\n（発注済 ~> 入荷済）
@enduml
```

| 概念 | TLA+ のモデル（`Bouquet.tla`） |
| :-- | :-- |
| 「いつかは」 | `P ~> Q`（P になったら、いつかは Q になる） |
| 動作が起きる保証 | 公平性（`Fairness`）。弱公平 `WF_vars(A)` |
| 前提 | `GuardTick`（A-33）、`MaxChanges`（A-35）、`Unlimited` |
| 構成 | `Bouquet_L`、`Bouquet_L_NoFair`、`Bouquet_L_Unlimited`、`Bouquet_L_NoTickGuard` |

前提：第 6 章を読んでいること。

## 準備

```bash
apps/bouquet/verification/run-tla.sh Bouquet_L
```

`OK   Bouquet_L   期待=pass 実際=pass` と出れば準備完了です。筆者の環境では、1 回の実行が約 6 分でした（上限が 1 回のときは 32 秒でした。上限を 3 回にして、状態が増えました）。第 6 章の構成より、時間がかかります。

> 全構成をまとめて実行したとき、`Bouquet_L` が 1 回だけ「失敗」と表示されました。同じ構成を単独で再実行すると通ったので、筆者は、別の処理と同時に動かした影響と見ていますが、原因は調べていません。

## 予想する

答えはこの章の最後の「予想の答え合わせ」にあります。

1. 「受注済はいつか出荷済になる」を、**何も前提を置かずに**調べると、成り立つでしょうか
2. 届け日の変更を**何回でもできる**ことにすると、L-01 はどうなるでしょう
3. 「出荷日が来ても、日を進めてよい」ことにすると、L-01 はどうなるでしょう
4. 反例の最後に `Stuttering` と出たら、何が起きたのでしょう
5. 3 つの前提を置いて「反例なし」と出たとき、L-02 について保証されるのはどこまででしょう

## 考え方

### 「いつかは」と、公平性

`P ~> Q` は「P になったら、いつかは Q になる」です。これが成り立たない動きは、**終わらない動き**です。Q にならないまま、ずっと続くか、ある所で止まったままです。

止まったままの動きを許すと、どんな約束も破れます。「システムが何もしなくなる」動きがあるからです。これを避けるために、**公平性**を置きます。

- **弱公平** `WF_vars(A)`：動作 A が、ある時点から**ずっと**実行できる状態なら、いつかは A が起きる

「ずっと」が肝心です。実行できたり、できなかったりを繰り返す動作には、弱公平は何も保証しません。この章の C-05 は、これを突きます。

### モデルに置いた公平性

```tla
Fairness ==
  /\ WF_vars(Tick) /\ WF_vars(ShipAny) /\ WF_vars(ArriveAny) /\ WF_vars(ArriveRestAny)
  /\ \A o \in Orders : WF_vars(Cover(o))
```

日を進める（`Tick`）、出荷する（`ShipAny`）、入荷する（`ArriveAny`・`ArriveRestAny`）、在庫不足の受注を補う（`Cover`）に、弱公平を置いています。**届け日変更（`ChangeDate`）には置いていません**。変更は、利用者が選ぶもので、起きる保証はないからです。

```tla
Spec           == Init /\ [][Next]_vars /\ Fairness
SpecNoFair     == Init /\ [][Next]_vars
SpecNoFairRest == Init /\ [][Next]_vars /\ FairnessNoRest
```

`Spec` が公平性つき、`SpecNoFair` が公平性なしです。

### 調べる性質

```tla
\* L-01：受注済はいずれ出荷済になる
OrderEventuallyShipped == \A o \in Orders : (st[o] = "受注済") ~> (st[o] = "出荷済")
```

```tla
\* L-02：発注済はいずれ入荷済になる
PurchaseEventuallyArrives == \A l \in Lots : (po[l] = "発注済") ~> (po[l] = "入荷済")
```

### 探索の範囲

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
  Unlimited = FALSE
  MaxChanges = 3
  AllowCancel = FALSE
  AcceptShort = FALSE
  Split = FALSE
  GuardTick = TRUE
PROPERTY OrderEventuallyShipped
PROPERTY PurchaseEventuallyArrives
```

受注 3・ロット 3・日数 4。届け日の変更は、1 件につき最大 3 回（`MaxChanges = 3`）です。この上限は、2026-12-23 に k2works が、暫定の 1 回から 3 回に決めた値です（仮定 A-35）。この章の反例用の構成（`Bouquet_L_NoFair`・`Bouquet_L_NoTickGuard`・`Bouquet_L_Unlimited`）は、比較しやすく状態数を増やさないよう、`MaxChanges = 1` のままです。

## プログラミング

### 1. 公平性を置かずに調べる（Red、C-03）

公平性のない `SpecNoFair` で調べます（`Bouquet_L_NoFair.cfg`）。

```text
$ java -cp tla2tools.jar tlc2.TLC -deadlock -workers auto -config Bouquet_L_NoFair.cfg Bouquet
（TLC の出力から、起動時の行と、各状態の変数の値を省いた。残したのは、破られた性質と、道筋の各段（どの動作を選んだか）と、最後の集計）
Error: Temporal properties OrderEventuallyShipped and PurchaseEventuallyArrives were violated.
Error: The following behavior constitutes a counter-example:
State 1: <Initial predicate>
State 2: <PlaceOrder("o1") line 76, col 3 to line 83, col 57 of module Bouquet>
State 3: <PlaceOrder("o2") line 76, col 3 to line 83, col 57 of module Bouquet>
State 4: <PlaceOrder("o3") line 76, col 3 to line 83, col 57 of module Bouquet>
State 5: <ChangeDate("o2") line 101, col 3 to line 114, col 52 of module Bouquet>
State 6: <ChangeDate("o1") line 101, col 3 to line 114, col 52 of module Bouquet>
State 7: <ChangeDate("o3") line 101, col 3 to line 114, col 52 of module Bouquet>
State 8: Stuttering
131454 states generated, 20230 distinct states found, 9403 states left on queue.
The depth of the complete state graph search is 8.
```

L-01 も L-02 も破られました（出力は、状態の値を省いています。値を含む全文は、リポジトリの `results/ch7_c03_no_fair_full.txt` にあります。C-04・C-05 にも、同じ名前の `_full.txt` があります）。道筋は、次のとおりです。

1. 初期状態
2. `PlaceOrder("o1")`・`PlaceOrder("o2")`・`PlaceOrder("o3")`：3 件を受け付ける
3. `ChangeDate("o2")`・`ChangeDate("o1")`・`ChangeDate("o3")`：届け日を 1 回ずつ変える
4. `Stuttering`：**そのまま何も起きなくなる**

最後の状態では、日を進める `Tick` が実行できます。それなのに、誰も実行しない動きを許していたので、約束が破れました。システムが止まったままの動きを、約束の外に出すのが、公平性の役目です。

### 2. 公平性を置く。届け日変更に上限がないとき（Red、C-05）

公平性を置いた `Spec` に戻して、届け日変更の回数の上限を外します（`Unlimited = TRUE`、`Bouquet_L_Unlimited.cfg`）。

```text
$ java -cp tla2tools.jar tlc2.TLC -deadlock -workers auto -config Bouquet_L_Unlimited.cfg Bouquet
（TLC の出力から、起動時の行と、各状態の変数の値を省いた。残したのは、破られた性質と、道筋の各段（どの動作を選んだか）と、最後の集計）
Error: Temporal properties OrderEventuallyShipped and PurchaseEventuallyArrives were violated.
Error: The following behavior constitutes a counter-example:
State 1: <Initial predicate>
State 2: <PlaceOrder("o3") line 76, col 3 to line 83, col 57 of module Bouquet>
State 3: <PlaceOrder("o2") line 76, col 3 to line 83, col 57 of module Bouquet>
State 4: <Tick line 155, col 3 to line 158, col 72 of module Bouquet>
State 5: <Arrive("l2") line 138, col 3 to line 145, col 66 of module Bouquet>
State 6: <ChangeDate("o2") line 101, col 3 to line 114, col 52 of module Bouquet>
State 7: <ChangeDate("o3") line 101, col 3 to line 114, col 52 of module Bouquet>
State 8: <ChangeDate("o3") line 101, col 3 to line 114, col 52 of module Bouquet>
Back to state 5: <ChangeDate("o2") line 101, col 3 to line 114, col 52 of module Bouquet>
78514 states generated, 4519 distinct states found, 1856 states left on queue.
The depth of the complete state graph search is 6.
```

公平性があっても、L-01 も L-02 も破られました。出力の最後の `Back to state 5` は、**終わらない動きが、輪になっている**ことを示します。

1. `PlaceOrder("o3")`・`PlaceOrder("o2")`：2 件を受け付ける
2. `Tick`・`Arrive("l2")`：日が 2 に進み、ロット `l2` が入荷する
3. `ChangeDate("o2")`・`ChangeDate("o3")`・`ChangeDate("o3")`・`ChangeDate("o2")`：届け日を行ったり来たりさせて、状態 5 に戻る

状態 5 では、`o2` の届け日が 3 なので、日が 2 のいまは出荷できます。ところが、次の状態で `o2` の届け日を 4 に変え、出荷できない状態にします。これを繰り返します。**出荷が、実行できたりできなかったりする**ので、弱公平（「ずっと実行できるなら」）は、何も強制しません。

> この読みは、出力の状態 5〜8 の `dd`（届け日）と `today`（現在日）の値から、筆者が読み取ったものです。TLC が理由を説明したわけではありません。

L-02 まで破られる理由も、保存した全文から読み取ったものです。輪の間は、現在日が 2 のまま進みません（`o2` の届け日が 3 に戻るたびに、`GuardTick` が `Tick` を止めます）。入荷予定日が 3 のロット `l3` は、日が進まないので入荷せず、発注済のままです。つまり、変更の回数に上限がないと、L-01 を守る前提（日を進めない）が、L-02 の前提（日が進む）を妨げます。これも筆者の読みです。

結論：**届け日変更に回数の上限がないと、L-01 は成り立ちません**。上限が要ります（仮定 A-35）。

### 3. 日を進めるのに制限がないとき（Red、C-04）

上限を戻し（この構成は `MaxChanges = 1`。本編の `Bouquet_L` は 3）、出荷日が来た受注済があっても日を進められる設計にします（`GuardTick = FALSE`、`Bouquet_L_NoTickGuard.cfg`）。

```text
$ java -cp tla2tools.jar tlc2.TLC -deadlock -workers auto -config Bouquet_L_NoTickGuard.cfg Bouquet
（TLC の出力から、起動時の行と、各状態の変数の値を省いた。残したのは、破られた性質と、道筋の各段（どの動作を選んだか）と、最後の集計）
Error: Temporal property OrderEventuallyShipped was violated.
Error: The following behavior constitutes a counter-example:
State 1: <Initial predicate>
State 2: <Tick line 155, col 3 to line 158, col 72 of module Bouquet>
State 3: <PlaceOrder("o3") line 76, col 3 to line 83, col 57 of module Bouquet>
State 4: <PlaceOrder("o2") line 76, col 3 to line 83, col 57 of module Bouquet>
State 5: <PlaceOrder("o1") line 76, col 3 to line 83, col 57 of module Bouquet>
State 6: <Tick line 155, col 3 to line 158, col 72 of module Bouquet>
State 7: <Arrive("l2") line 138, col 3 to line 145, col 66 of module Bouquet>
State 8: <ChangeDate("o3") line 101, col 3 to line 114, col 52 of module Bouquet>
State 9: <ChangeDate("o1") line 101, col 3 to line 114, col 52 of module Bouquet>
State 10: <Arrive("l3") line 138, col 3 to line 145, col 66 of module Bouquet>
State 11: <ChangeDate("o2") line 101, col 3 to line 114, col 52 of module Bouquet>
State 12: <Tick line 155, col 3 to line 158, col 72 of module Bouquet>
State 13: <Ship("o1") line 128, col 3 to line 134, col 64 of module Bouquet>
State 14: Stuttering
1159707 states generated, 234519 distinct states found, 0 states left on queue.
The depth of the complete state graph search is 15.
```

L-01 だけが破られました（L-02 は無事）。道筋の最後の状態は、次のようになっています。

- `Ship("o1")` で、`o1` だけが出荷済になる
- 現在日は 4（探索の最後の日）。`o2`・`o3` の届け日は 4 で、出荷日は 3。**出荷日はもう過ぎている**
- `Ship` は「現在日が出荷日（届け日の前日）」のときだけ実行できるので、`o2`・`o3` は出荷できないまま、受注済に残る

出荷日を過ぎた受注済の扱いを、このモデルは決めていません。そこで、**「出荷日が来た受注済がある間は、日を進めない」**（運用では、出荷日の当日に必ず出荷する）という前提を置きました（仮定 A-33）。

```tla
Tick ==
  /\ today < MaxDay
  /\ GuardTick => ~(\E o \in Orders : st[o] = "受注済" /\ dd[o] - 1 <= today)
  /\ today' = today + 1
  /\ UNCHANGED <<st, dd, alloc, avail, po, arrived, shipCount, changes>>
```

### 4. 3 つの前提を置くと通る（Green）

公平性・届け日変更の上限・日を進める制限を置いた構成です（`Bouquet_L.cfg`）。

```text
$ java -cp tla2tools.jar tlc2.TLC -deadlock -workers auto -config Bouquet_L.cfg Bouquet
（TLC の出力から、起動時の行（Java の設定・ファイルの読み込み・構文の処理・一時ファイルの場所）を省いた）
Implied-temporal checking--satisfiability problem has 6 branches.
Computing initial states...
Finished computing initial states: 1 distinct state generated at 2026-12-23 10:21:32.
Checking 6 branches of temporal properties for the current state space with 61632 total distinct states at (2026-12-23 10:21:35)
Finished checking temporal properties in 00s at 2026-12-23 10:21:36
Progress(7) at 2026-12-23 10:21:36: 51,866 states generated (51,866 s/min), 10,272 distinct states found (10,272 ds/min), 7,590 states left on queue.
Checking 6 branches of temporal properties for the current state space with 915210 total distinct states at (2026-12-23 10:22:36)
Finished checking temporal properties in 05s at 2026-12-23 10:22:41
Progress(11) at 2026-12-23 10:22:41: 1,212,353 states generated (1,160,487 s/min), 152,535 distinct states found (142,263 ds/min), 62,554 states left on queue.
Checking 6 branches of temporal properties for the current state space with 1637058 total distinct states at (2026-12-23 10:23:41)
Finished checking temporal properties in 10s at 2026-12-23 10:23:52
Progress(12) at 2026-12-23 10:23:52: 2,153,184 states generated (940,831 s/min), 272,859 distinct states found (120,324 ds/min), 87,542 states left on queue.
Checking 6 branches of temporal properties for the current state space with 2516460 total distinct states at (2026-12-23 10:24:52)
Finished checking temporal properties in 18s at 2026-12-23 10:25:11
Progress(14) at 2026-12-23 10:25:11: 3,114,376 states generated (961,192 s/min), 419,425 distinct states found (146,566 ds/min), 100,889 states left on queue.
Checking 6 branches of temporal properties for the current state space with 3535218 total distinct states at (2026-12-23 10:26:11)
Finished checking temporal properties in 23s at 2026-12-23 10:26:34
Progress(15) at 2026-12-23 10:26:34: 3,965,436 states generated (851,060 s/min), 589,218 distinct states found (169,793 ds/min), 92,501 states left on queue.
Progress(21) at 2026-12-23 10:27:19: 4,529,131 states generated, 771,651 distinct states found, 0 states left on queue.
Checking 6 branches of temporal properties for the complete state space with 4629906 total distinct states at (2026-12-23 10:27:19)
Finished checking temporal properties in 32s at 2026-12-23 10:27:52
Model checking completed. No error has been found.
  Estimates of the probability that TLC did not check all reachable states
  because two distinct states had the same fingerprint:
  calculated (optimistic):  val = 1.6E-7
  based on the actual fingerprints:  val = 3.2E-10
4529131 states generated, 771651 distinct states found, 0 states left on queue.
The depth of the complete state graph search is 21.
The average outdegree of the complete state graph is 1 (minimum is 0, the maximum 31 and the 95th percentile is 2).
Finished in 06min 20s at (2026-12-23 10:27:52)
```

`No error has been found.` で終わりました。この範囲のすべての動きで、L-01 と L-02 が成り立ちます。

### 予想の答え合わせ

| 予想 | 答え |
| :-- | :-- |
| 1 | 成り立たない。公平性がないと、止まったままの動きがある（C-03。出力は L-01 も L-02 も破られたと示す） |
| 2 | 公平性があっても成り立たない。届け日を変え続けて、出荷を実行できる状態としたり消したりする動きがある（C-05） |
| 3 | 成り立たない。出荷日を過ぎて、出荷できなくなった受注済が残る（C-04。L-02 は破られない） |
| 4 | 動きが、そこで止まったまま終わらない。公平性がないと、止まった動きも許される |
| 5 | この範囲（受注 3・ロット 3・日数 4、変更は 1 件 3 回まで）と、3 つの前提のもとで、いつかは入荷済になる。**入荷が遅れる上限（L-02 の期限）は、モデルに入っていない**ので、何も言わない |

反例の状態数は、第 6 章で測ったとおり、実行のたびに変わることがあります。この章の反例の状態数は、筆者は 1 回ずつしか測っていません。破られる性質は、変わらないものとして書きました。

## 規則で言うと

| 項目 | 保証すること | 保証しないこと |
| :-- | :-- | :-- |
| L-01・L-02 | 3 つの前提と、範囲のもとで、「いつかは」が成り立つ | 前提が現実で守られること（出荷日の当日に必ず出荷する運用、変更の回数の上限） |
| 公平性 | 動作が起き続けられる状態なら、いつかは起きる | 「いつまでに」。**期限は、この検査の外** |
| A-35 | 本編のモデルで 3 回に上限を置いたこと（反例用の構成は 1 回） | 上限が 3 回であること（2026-12-23 に決定）。上限の検査は、モデルの外の `CommandHandler` が行う |

**このモデルが成り立たない場面**：L-02 は、「入荷はいつか登録される」という意味です。実際には、仕入先が遅れて、届け日に間に合わない場合があります。このモデルは、**遅れの上限を持たない**（仮定 A-34）ので、「何日以内に入荷する」は調べられません。

## 練習問題

1. `Fairness` から `WF_vars(Tick)` を外すと、どうなるでしょう。予想してから、実行して確かめてください（確かめたら元に戻します）
2. `Bouquet_L.cfg` の `MaxChanges` を 4 にしても、L-01 は成り立つでしょうか。予想してから実行してください
3. C-03 の反例は、輪（`Back to state`）ではなく `Stuttering` で終わります。C-05 は輪で終わります。この違いは、何を表していますか

<details>
<summary>ヒント</summary>

1. 筆者は測っていません。日が進まないと、入荷の予定日が来ない発注があります。どの性質が破られるかを、出力の `Error:` の行で見てください
2. 筆者は測っていません。3 回のときが約 6 分（77 万状態）で、4 回はさらに長くかかります（第 6 章の `MaxDay` と同じで、範囲を広げると、状態が増えます）
3. `Stuttering` は、ある状態で、動きがそのまま止まることです。輪は、いくつかの動作を繰り返し続けることです。止まる動きは、公平性がないから許され、輪の動きは、公平性があっても、動作が実行できたりできなかったりするときに許されます

</details>

## まとめ

- 「いつかは起きる」を、TLC で調べました
- 公平性がないと、止まったままの動きがあり、約束は成り立ちません（C-03）
- 公平性があっても、届け日変更に上限がないと L-01 は成り立ちません（C-05）。出荷日を過ぎた受注済があっても日を進められると、これも成り立ちません（C-04）
- 3 つの前提を置くと、範囲の中では、反例なしで終わります。前提は、現実のほうで守る必要があります

次の第 8 章では、複数の処理が**同時に**動くときの問題（競合）を、SPIN で調べます。
