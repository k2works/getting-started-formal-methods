# 第 8 章 Lincheck で、同時に動く処理の競合を見つける

第 4 章の引当は、1 つのリクエストの中では正しく動きます。ところが、**2 つのリクエストが同時に同じ在庫を引き当てる**と、1 つしかないロットを 2 つの受注に渡してしまうかもしれません（INV-10：二重引当をしない）。Scala 版は、この問題を SPIN のモデルで調べました（`Reserve.pml`、S-01〜S-03）。Kotlin 版は、**実際のコードを Lincheck に渡して、交錯を探します**。モデルを書かないので、コードとのずれは起きません。代わりに、見つかるのは**探索した範囲の中だけ**です。

| 約束 | 内容 |
| :-- | :-- |
| INV-10 | 1 つのロットは、2 つの受注に同時に引き当てられない |
| S-01 | 排他がないと、二重に引き当てる |
| S-03（INV-15 が破れる例） | ロックを逆の順序で取ると、行き詰まる |

## この章の地図

| 概念 | コード |
| :-- | :-- |
| 排他なしの在庫 | `NaiveStockStore` |
| 排他ありの在庫 | `LockedStockStore` |
| 2 つの在庫を同時に更新 | `TwoItemStore` |
| テスト | `DoubleAllocationSpec`（S-01）、`LockOrderSpec`（S-03）、`SequentialSpec` |

前提：第 4 章を読んでいること。Gradle の別モジュール `concurrency` に置いています。

## 準備

```bash
cd apps/bouquet-kotlin
./gradlew :concurrency:test
```

JDK 21 では、Lincheck がコードを書き換えるために、`--add-opens` などの起動オプションが要ります。`concurrency/build.gradle.kts` に書いてあります。

## 予想する

1. 1 つしかないロットに、2 つのスレッドが 1 つずつ引当を送ります。排他がないと、何件が成功しますか
2. 排他がないコードの引当を、2 つのスレッドで 2000 回ずつ繰り返すと、二重引当は何回起きますか。**1 回も起きない**でしょうか
3. Lincheck の既定の設定で、この二重引当は見つかりますか
4. 引当の本体が `TODO()` のとき、Lincheck の「排他ありは通る」テストは、通りますか、落ちますか

## 考え方

### 判断は純粋、競合は殻で起きる

第 4 章の `InventoryDecider.decide` は、純粋関数です。同時に呼んでも、壊れません。壊れるのは、**状態を読み、判断し、書き戻す**という 3 つの手が、別々に実行されるときです。

```kotlin
/** 排他なし。読んでから書くまでの間に、別の処理が書ける。引当できたら true。 */
fun allocate(command: InventoryCommand): Boolean {
    val seen = stock
    return when (val r = InventoryDecider.decide(seen, command)) {
        is Either.Left -> false
        is Either.Right -> {
            stock = r.value.fold(seen) { s, e -> InventoryDecider.evolve(s, e) }
            true
        }
    }
}
```

スレッド A が `stock` を読んで判断した後、スレッド B が同じ `stock` を読んで判断すると、どちらも「足りる」と判断して、どちらも書き戻します。これが S-01 です。

### Lincheck は、実際のコードの交錯を探す

Lincheck は、クラスの操作（`@Operation`）を、複数のスレッドに割り当て、スレッドの切り替わる場所を変えながら実行します。結果が、**どの逐次の順序でも説明できなければ**、不具合です。

## プログラミング

### 1. 排他がないと、二重引当が見つかる（Red、S-01）

```kotlin
test("S-01: 排他なしの引当は、Lincheck が二重引当を見つける") {
    val e = shouldThrow<LincheckAssertionError> { options().check(NaiveStockTest::class.java) }
    e.message shouldContain "orderA"
}
```

Lincheck が見つけた不具合です（長い詳細な記録は省きました）。

```text
= Invalid execution results =
| ------------------------------- |
|    Thread 1    |    Thread 2    |
| ------------------------------- |
| orderB(): true | orderA(): true |
| ------------------------------- |

The following interleaving leads to the error:
| -------------------------------------------------------------------------------------------------------------------------------- |
|    Thread 1    |                                                    Thread 2                                                     |
| -------------------------------------------------------------------------------------------------------------------------------- |
|                | orderA(): true                                                                                                  |
|                |   store.allocate(Allocate#1): true at NaiveStockTest.orderA(DoubleAllocationSpec.kt:32)                         |
|                |     stock ➜ Stock#1 at NaiveStockStore.allocate(StockStore.kt:18)                                               |
|                |     InventoryDecider#1.decide(Stock#1, Allocate#1): Right#1 at NaiveStockStore.allocate(StockStore.kt:19)       |
|                |     switch                                                                                                      |
| orderB(): true |                                                                                                                 |
|                |     InventoryDecider#1.evolve(Stock#1, StockAllocated#1): Stock#3 at NaiveStockStore.allocate(StockStore.kt:22) |
|                |     stock = Stock#3 at NaiveStockStore.allocate(StockStore.kt:22)                                               |
|                |   result: true                                                                                                  |
| -------------------------------------------------------------------------------------------------------------------------------- |
```

両方の引当が `true`、つまり、1 つのロットが 2 つの受注に引き当てられました。下の交錯が、その経路です。片方が `stock` を読んで判断した後で、もう片方に切り替わっています。

**はまりどころ。最初は見つかりませんでした。** Lincheck の既定のシナリオは、並行する部分の前後に、逐次の操作（`actorsBefore`・`actorsAfter`）を足します。1 つしかないロットは、その前の操作で引き当てられてしまい、並行する部分の 2 つの引当は、どちらも失敗するだけです。反復や呼び出しを 100 倍に増やしても、見つかりません。

```kotlin
private fun options() = ModelCheckingOptions().threads(2).actorsPerThread(1).actorsBefore(0).actorsAfter(0).iterations(20).invocationsPerIteration(1000)
```

`actorsBefore(0)` と `actorsAfter(0)` で、前後の逐次を外すと、見つかります。**見つからなかったのは、不具合がないからではなく、シナリオが競合を作れなかったから**です。見つからない結果を「安全」と読まないための、最初の教訓です。

参考までに、同じ排他なしのコードを通常のスレッド 2 本で繰り返すと、`kd_probe.txt` の実測では、2000 回のうち 24 回、二重に引き当てました。実行のたびに数が変わる、再現しにくい不具合です。Lincheck は、それを**決まった経路で**再現します。

### 2. 排他を入れる（Green）

```kotlin
@Synchronized
fun allocate(command: InventoryCommand): Boolean = when (val r = InventoryDecider.decide(stock, command)) {
    is Either.Left -> false
    is Either.Right -> {
        stock = r.value.fold(stock) { s, e -> InventoryDecider.evolve(s, e) }
        true
    }
}
```

`@Synchronized` で、読む・判断する・書くを 1 つの塊にします。同じシナリオで、Lincheck は不具合を見つけません。

```kotlin
test("S-01（修正）: 排他ありの引当は、Lincheck が二重引当を見つけない") {
    options().check(LockedStockTest::class.java)
}
```

**ところが、このテストは、本体が壊れていても通ります。** 本体を `TODO()` にして、Red を確かめました。

```text
DoubleAllocationSpec > S-01: 排他なしの引当は、Lincheck が二重引当を見つける PASSED
DoubleAllocationSpec > S-01（修正）: 排他ありの引当は、Lincheck が二重引当を見つけない PASSED
SequentialSpec > 排他ありの引当は、逐次では 1 件目だけが成功し、在庫は引き当てられる FAILED
SequentialSpec > 2 単品の引当は、両方が足りるときだけ成功する PASSED
[concurrency] Tests: succeeded 3, failed 1
> Task :concurrency:test FAILED
BUILD FAILED in 28s
（LockedStockStore.allocate を TODO() にした状態。Lincheck の「通る」テストは、例外も逐次と同じ結果とみなされるので、本体が未実装でも通る。逐次のテストだけが落ちる）
```

Lincheck の「通る」は、例外も含めて、逐次の実行と**同じ結果になること**です。`TODO()` は、逐次でも例外を投げるので、並行しても同じ結果になり、「通って」しまいます。落ちたのは、**逐次のテスト**だけです。

```kotlin
test("排他ありの引当は、逐次では 1 件目だけが成功し、在庫は引き当てられる") {
    val s = LockedStockStore(oneLot())
    s.allocate(order(1)) shouldBe true
    s.allocate(order(2)) shouldBe false
    s.current().lots.single().reserved shouldBe 1L
}
```

Lincheck のテストは、**逐次のテストと対にして**、はじめて意味を持ちます。

### 3. ロックを逆の順序で取る（Red、S-03）

2 つの在庫を、一緒に更新する操作があるとします（2 品目の花束）。それぞれの在庫にロックをかけるとき、**操作ごとに取る順序が違う**と、行き詰まります。

```kotlin
/** 別の処理。[ordered] でなければ、花 B を先にロックする。これが、ロックの順序の食い違い。 */
fun allocateOtherOrder(a: InventoryCommand, b: InventoryCommand): Boolean =
    if (ordered) allocateAThenB(a, b) else synchronized(lockB) { synchronized(lockA) { allocateBoth(a, b) } }
```

```kotlin
test("S-03: ロックの順序が食い違うと、Lincheck が行き詰まりを見つける") {
    val e = shouldThrow<LincheckAssertionError> { options().check(UnorderedLocksTest::class.java) }
    e.message?.lowercase() shouldContain "deadlock"
}
```

Lincheck が見つけた行き詰まりです（詳細な記録は、先頭だけ載せます）。

```text
= The execution has hung =
| ---------------------------------- |
|     Thread 1     |    Thread 2     |
| ---------------------------------- |
| second(): <hung> | first(): <hung> |
| ---------------------------------- |


The following interleaving leads to the error:
| -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
|                                                  Thread 1                                                   |                                                Thread 2                                                |
| -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
|                                                                                                             | first(): <hung>                                                                                        |
|                                                                                                             |   store.allocateAThenB(Allocate#1, Allocate#2) at UnorderedLocksTest.first(DoubleAllocationSpec.kt:73) |
|                                                                                                             |     MONITORENTER at TwoItemStore.allocateAThenB(StockStore.kt:62)                                      |
|                                                                                                             |     switch                                                                                             |
| second(): <hung>                                                                                            |                                                                                                        |
|   store.allocateOtherOrder(Allocate#3, Allocate#4) at UnorderedLocksTest.second(DoubleAllocationSpec.kt:75) |                                                                                                        |
|     MONITORENTER at TwoItemStore.allocateOtherOrder(StockStore.kt:69)                                       |                                                                                                        |
|     MONITORENTER at TwoItemStore.allocateOtherOrder(StockStore.kt:69)                                       |                                                                                                        |
|     switch (reason: lock is already acquired)                                                               |                                                                                                        |
|                                                                                                             |     MONITORENTER at TwoItemStore.allocateAThenB(StockStore.kt:63)                                      |
| -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
All unfinished threads are in deadlock
```

スレッド 1 が B のロックを待ち、スレッド 2 が A のロックを待ちます。**ロックを、常に同じ順序で取る**ことで直ります（`ordered = true`）。

### 4. S-02 は、写していません

Scala 版の S-02 は、出荷を足すと、別の約束（INV-08）が破れる例でした。S-01 と同じ型（読む・判断・書くが分かれる）なので、Kotlin 版では写していません。

## 予想の答え合わせ

| 問い | 答え |
| :-- | :-- |
| 1 | 排他がないと、2 件とも成功しうる（S-01） |
| 2 | 実測では、2000 回のうち 24 回。実行のたびに変わる |
| 3 | 見つからない。前後の逐次の操作が、ロットを先に使ってしまう |
| 4 | 通る。例外も、逐次と同じ結果とみなされる。逐次のテストと対にする |

## 規則で言うと

| 保証 | 水準 |
| :-- | :-- |
| 排他ありは、二重引当をしない | Lincheck が、探したシナリオ（2 スレッド、1 操作ずつ）で見つけなかった。**証明ではない** |
| ロックの順序を揃えると、行き詰まらない | 同上 |
| TLA+・SPIN の結果 | Scala 版の保存結果を引用する。この環境では再実行していない |

Scala 版は、SPIN が**すべての順序**を調べました（モデルの上で）。Kotlin 版の Lincheck は、**実際のコードの、探した順序**を調べます。モデルとコードのずれはなくなりますが、探索の範囲は、設定（スレッド数・操作数・反復）で決まります。

Scala 版の SPIN の結果（S-01）は、次のとおりです（Scala 版の保存結果）。

```text
$ spin -DMODE=0 -run Reserve.pml
（SPIN の出力から、検証器の設定の表を省いた）
pan:1: assertion violated (((avail[1]+resvA[1])+resvB[1])==total[1]) (at depth 49)
State-vector 40 byte, depth reached 56, errors: 1
       74 states, stored
       76 transitions (= stored+matched)
$ spin -t -p -DMODE=0 Reserve.pml
（反例の道筋。実行した文を、プロセスごとにまとめた。手順の番号は、SPIN の出力のまま）
手順  1〜13 :init:   最後の実行：150 行 (run PlaceB())
手順 14〜15 PlaceB   最後の実行：55 行 ((k<=(2-1)))
手順 16〜16 :init:   最後の実行：151 行 (run ChangeA())
手順 17〜34 ChangeA  最後の実行：98 行 ((pick!=255))
手順 35〜49 PlaceB   最後の実行：33 行 assert((((avail[1]+resvA[1])+resvB[1])==total[1]))
手順 50〜50 ChangeA  最後の実行：33 行 assert((((avail[1]+resvA[1])+resvB[1])==total[1]))
spin: Reserve.pml:33, Error: assertion violated
spin: text of failed assertion: assert((((avail[1]+resvA[1])+resvB[1])==total[1]))
spin: trail ends after 50 steps
```

## 練習問題

1. スレッド数を 3 にすると、S-01 の反例は、どう変わりますか。試してみてください
2. `LockedStockStore.current()` の `@Synchronized` を外すと、Lincheck は何を見つけますか
3. `invocationsPerIteration` を 1 にすると、S-01 は見つかりますか。なぜですか

## まとめ

- 判断は純粋でも、読む・判断する・書くが分かれると、二重引当が起きる
- Lincheck は、実際のコードで、二重引当と行き詰まりを、具体的な交錯つきで見つけた
- 既定のシナリオでは見つからなかった。前後の逐次の操作を外す設定が、要った
- Lincheck の「通る」は、逐次のテストと対にしないと、本体が壊れていても通る
- 保証は、探した範囲の中だけ。証明ではない

次の章（第 9 章）は、コマンドを 1 つの流れにまとめます。
