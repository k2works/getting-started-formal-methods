# 第 7 章 「いつかは起きる」は、この実装では言えない

ここまでの約束は、**悪いことが起きない**（安全性）でした。この章は、**良いことが、いつかは起きる**（活性）を扱います。Scala 版は、2 つの約束を TLA+ で調べました。

- **L-01**：受注済の受注は、いつかは出荷済になる
- **L-02**：発注済の発注は、いつかは入荷済になる

**Kotlin 版は、この 2 つを、証明もモデル検査も、この実装では言えません**。bmc4j は、有限の深さまでしか調べず、「いつかは」は無限の先を含むからです。Kotest も、有限の実行しか見ません。この章は、**言えないことを、言えないと書く**章です。

## この章の地図

| 約束 | Scala 版 | Kotlin 版 |
| :-- | :-- | :-- |
| L-01・L-02 | TLC（公平性つき） | **言えない** |
| 公平性なしの反例（C-03） | TLC が、止まったままの動きを出す | Scala 版の結果を引用 |
| 変更の上限がないときの反例（C-05） | TLC が、輪を出す | Decider が、回数を数えないことを、テストで示す |
| 出荷日を過ぎたときの反例（C-04） | TLC が出す | Scala 版の結果を引用 |

前提：第 6 章を読んでいること。

## 予想する

1. 公平性（実行できる動作は、いつかは実行される）を置かないと、L-01 は成り立ちますか
2. 公平性を置いても、届け日の変更に上限がないと、L-01 は成り立ちますか
3. Kotlin の `OrderDecider` は、届け日変更を何回まで受け付けますか
4. bmc4j で、L-01 を証明できますか

## 考え方

### 公平性が肝心

「いつかは」を調べるには、実行できる動作が、いつかは実行される、という前提（公平性）が要ります。実行できたり、できなかったりを繰り返す動作には、**弱公平は何も保証しません**。届け日の変更を繰り返す動きは、出荷を実行できる状態にしたり消したりして、出荷を延ばし続けます（C-05）。

### Kotlin の Decider は、回数を数えない

`OrderDecider` は、届け日変更の回数を数えません。何度でも受け付けます。

```kotlin
test("C-05 の入口: Decider は、届け日変更の回数を数えない。何度でも受け付ける（上限は殻の仕事）") {
    val commands = listOf<OrderCommand>(c) +
        (1..10).map { ChangeDeliveryDate(id, DeliveryDate(Day(20000L + it)), stockEnough = true) }
    val (_, events) = runCommands(commands)
    events.count { it is DeliveryDateChanged } shouldBe 10
}
```

これは、**C-05 が実装でも起きうる入口**です。Scala 版は、上限を application の `CommandHandler`（殻）に置きました（A-35：上限 3 回）。Kotlin 版も、上限を `application` の `CommandHandler` に置きます（**第 9 章で作ります**）。

## プログラミング

### 1. 公平性がないとき（C-03）

Scala 版の TLC は、公平性を置かないモデルで、L-01 も L-02 も破られたと示しました。反例は、止まったままの動き（`Stuttering`）で終わります。

- [`ch7_c03_no_fair.txt`](../bouquet-formal-methods/results/ch7_c03_no_fair.txt)

### 2. 公平性があっても、上限がないとき（C-05）

- [`ch7_c05_unlimited.txt`](../bouquet-formal-methods/results/ch7_c05_unlimited.txt)

反例は、輪（`Back to state`）で終わります。上のテスト（`trace-c05`）が、Kotlin の側の入口を示します。

### 3. 日を進めるのに制限がないとき（C-04）

- [`ch7_c04_no_tick_guard.txt`](../bouquet-formal-methods/results/ch7_c04_no_tick_guard.txt)

### 4. 上限と制限を置くと通る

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

（Scala 版の保存結果。この環境では再実行していない）

## 予想の答え合わせ

| 問い | 答え |
| :-- | :-- |
| 1 | 成り立たない。止まったままの動きがある（C-03） |
| 2 | 成り立たない。届け日変更を繰り返す動きがある（C-05） |
| 3 | 数えない。何回でも受け付ける。上限は殻の仕事（第 9 章） |
| 4 | できない。有限の深さまでしか調べない |

## 規則で言うと

| 保証 | 水準 |
| :-- | :-- |
| L-01・L-02（いつかは） | **言えない**。Scala 版の TLC の保存結果を引用するだけ |
| Decider が、変更回数を数えない | Kotest（事実の確認） |
| 変更回数の上限 A-35 | 第 9 章（殻に置く） |

「言えない」ことを、はっきり書くことは、保証の水準を正直に示すことです。Kotlin 版で、活性まで言いたければ、TLA+ のモデルを使います。**実装のコードでは、言えません**。

## 練習問題

1. C-03 の反例が `Stuttering` で終わり、C-05 が輪で終わる違いは、何を表しますか
2. 変更の上限を Decider に置くと、何が増えますか（Scala 版の ADR 0008 を読んでください）
3. L-01 の代わりに、有限の深さで言える約束を、1 つ書いてください

## まとめ

- 活性（いつかは）は、bmc4j でも Kotest でも言えない
- 公平性がないと、止まったままの動きがある。公平でも、変更を繰り返す動きがある
- Kotlin の Decider は回数を数えないので、上限は殻に置く（第 9 章）
- 言えないことは、言えないと書く
