# 第 4 章 並行：二重引当を、どこまで機械が見つけるか

1 つしかないロットを、同時に 2 つの受注へ渡してしまう。これが二重引当（INV-10）です。三言語とも、この不具合を「書けてしまう」ところは同じです。違うのは、**どこまでを機械が見つけてくれるか**と、**排他にかかる実行時間**です。この章は、実コードを三言語並べて、その違いを書きます。

| | Scala 編 | Kotlin 編 | Rust 編 |
| :-- | :-- | :-- | :-- |
| 二重引当を調べる道具 | SPIN・TLA+（モデル）と、ゲート付きの並行テスト | Lincheck（実コードの交錯を探す） | loom（モデルに近い小さなコードの、全切り替え順） |
| 調べる対象 | モデルと、application の実装（テスト） | 実際の `StockStore` | 同じ形の、小さな関数 |
| データ競合 | JVM の型では防げない | 同左 | 型で、書けない |

## 排他がないと、どう書いて、どう見つかるか

### Kotlin：実コードを Lincheck に渡す

`NaiveStockStore.allocate` は、在庫を読み、判断し、書く 3 手を、ロックなしで行います。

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

ロックを付けた版は、`@Synchronized` の 1 行が増えるだけです。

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

Lincheck は、この実コードを 2 スレッドで動かして、交錯を探します。排他なしは二重引当を見つけ、排他ありは見つけません。

```kotlin
test("S-01: 排他なしの引当は、Lincheck が二重引当を見つける") {
    val e = shouldThrow<LincheckAssertionError> { options().check(NaiveStockTest::class.java) }
    e.message shouldContain "orderA"
}
```

```kotlin
test("S-01（修正）: 排他ありの引当は、Lincheck が二重引当を見つけない") {
    options().check(LockedStockTest::class.java)
}
```

見つかるのは、探した範囲の中だけです（スレッド 2・操作 1 つずつ・20 反復）。「通る」は、探索の設定の範囲で見つからなかった、という意味です。

### Rust：型でデータ競合は書けない。残るのは論理の競合

Rust では、ロックも原子操作もなしに、2 つのスレッドから同じ変数を書き換えるコードは、コンパイルが通りません。ところが、原子操作を使って「読む → 判断 → 書く」を別々にすると、データ競合は無いのに、論理の競合は残ります。

```rust
/// 残りが 1 以上なら 1 つ引き当てる。**読む → 判断する → 書く**が、別々の原子操作になっている
fn allocate_unlocked(avail: &AtomicUsize, granted: &AtomicUsize) {
    if avail.load(Ordering::SeqCst) >= 1 {
        avail.fetch_sub(1, Ordering::SeqCst);
        granted.fetch_add(1, Ordering::SeqCst);
    }
}
```

loom は、すべてのスレッドの切り替え順を試します。数量 1 のロットを 2 スレッドで引き当てると、二重引当になる順が見つかります。

```rust
/// 数量 1 のロットを、2 つのスレッドが同時に引き当てる。どれか 1 つの切り替え順でも、引当が 2 になれば失敗
#[test]
#[should_panic(expected = "double allocation")]
fn two_threads_without_a_lock_allocate_the_same_lot_twice() {
    loom::model(|| {
        let avail = Arc::new(AtomicUsize::new(1));
        let granted = Arc::new(AtomicUsize::new(0));
        let handles: Vec<_> = (0..2)
            .map(|_| {
                let (a, g) = (avail.clone(), granted.clone());
                thread::spawn(move || allocate_unlocked(&a, &g))
            })
            .collect();
        for h in handles {
            h.join().unwrap();
        }
        assert!(granted.load(Ordering::SeqCst) <= 1, "double allocation");
    });
}
```

`Mutex` で 1 つにまとめた版は、すべての順で通ります。

```rust
/// 残りと引当を 1 つの `Mutex` で守る。判断と書き込みが、ほかのスレッドから分けられない
fn allocate_locked(stock: &Mutex<(usize, usize)>) {
    let mut s = stock.lock().unwrap();
    if s.0 >= 1 {
        s.0 -= 1;
        s.1 += 1;
    }
}
```

### Scala：モデルと、application の実装テスト

Scala 編の `apps/bouquet` には、スレッドを使う並行の実装がありません。引当は純粋関数で、application が楽観的排他（版の照合）で守ります。二重引当は、SPIN のモデル（`Reserve.pml`）と、application のテストで調べました。モデルのロットを守る部分は、次のとおりです。

```promela
inline lock_l(i)   { atomic { !lockL[i] -> lockL[i] = 1 } }
inline unlock_l(i) { lockL[i] = 0 }
inline lock_a()    { atomic { !lockA -> lockA = 1 } }
inline unlock_a()  { lockA = 0 }
```

application のテストは、2 つの受注を同時に出して、片方だけが成功することを確かめます。

```scala
test("INV-10: 同じ在庫を同時に引き当てる 2 つの受注は、片方だけが成功する（楽観的排他）") {
  val inner   = freshStore
  val latch   = CountDownLatch[IO](2).unsafeRunSync()
  val store   = new GatedStore(inner, StreamId.stock(item), latch)
  // 在庫の準備はゲートの外（inner）で行う。ゲートは受注の判断のための読み取りだけを数える
  newHandler(inner).receiveLot(CommandId("lot"), lot(1, 5)).unsafeRunSync()
  val handler = newHandler(store)
  // 在庫 5 に対して、5 個ずつの受注を同時に出す。両方とも同じバージョンの在庫を読む
  val results = List(
    handler.placeOrder(CommandId("c1"), place(1, quantity = 5)),
    handler.placeOrder(CommandId("c2"), place(2, quantity = 5))
  ).parSequence.unsafeRunSync()
  assert(results.count(_.isRight) == 1)
  val loser   = results.collectFirst { case Left(e) => e }.get
  assert(loser.isInstanceOf[AppError.StockRejected])
  assert(reservedTotal(inner) == BigInt(5))
  assert(allocationEvents(inner) == 1)
}

```

SPIN は、モデルのすべての順序を調べます。ただし、調べるのは**モデル**で、Scala のコードそのものではありません。モデルとコードのずれは、application のテスト（実コード）が、1 つの交錯について補います。

## 保証の違い

| 観点 | Scala | Kotlin | Rust |
| :-- | :-- | :-- | :-- |
| データ競合 | 型では防げない | 型では防げない | 型で書けない |
| 論理の競合（二重引当） | モデル検査（全順序）＋実装のテスト | 実コードの探索（範囲つき） | 小さな関数の全順序 |
| 調べる対象とコードのずれ | モデルとの間にある | ない（ただし探索の範囲に限る） | 関数を写した分だけある |
| 「通る」の意味 | モデルの範囲で破れない | 探した範囲で見つからない | 切り替え順の全探索で破れない |

三言語に共通するのは、**ロック付きの実装が正しいかは、検査が見つけるまで分からない**ことです。Rust の型は、データ競合を消しますが、二重引当は消しません。

## 排他の実行時間（W5）

ロット 1 つに、複数のスレッドが同時に引き当てます。全スレッドの試行の合計は 400,000 回、在庫は 200,000 です。1 つのロックで「残りを見て、減らし、引当を数える」までを守ります。引当の合計は、三言語とも、スレッド数によらず在庫ちょうど（200,000）になることを確かめています（二重引当 0）。

W5 の本体は、次のとおりです。

```rust
pub fn run_w5_locked(threads: usize) -> usize {
    let stock = std::sync::Mutex::new((W5_STOCK, 0usize));
    std::thread::scope(|s| {
        for _ in 0..threads {
            s.spawn(|| {
                for _ in 0..W5_ATTEMPTS / threads {
                    let mut g = stock.lock().unwrap();
                    if g.0 >= 1 {
                        g.0 -= 1;
                        g.1 += 1;
                    }
                }
            });
        }
    });
    let granted = stock.lock().unwrap().1;
    granted
}
```

```kotlin
fun runLocked(threads: Int): Int {
    val lock = Any()
    var avail = STOCK
    var granted = 0
    runThreads(threads) {
        synchronized(lock) {
            if (avail >= 1) {
                avail -= 1
                granted += 1
            }
        }
    }
    return synchronized(lock) { granted }
}
```

```scala
def runLocked(threads: Int): Int =
  val lock    = Object()
  var avail   = Stock
  var granted = 0
  runThreads(threads):
    lock.synchronized:
      if avail >= 1 then
        avail -= 1
        granted += 1
  lock.synchronized(granted)
```

結果は次のとおりです（1 回の実行＝400,000 回の試行、単位はミリ秒、平均。Rust は Criterion の中央値の推定、Scala・Kotlin は JMH の平均時間）。

| スレッド数 | Scala | Kotlin | Rust |
| ---: | ---: | ---: | ---: |
| 1 | 10.7 | 11.6 | 7.6 |
| 4 | 28.7 | 26.3 | 30.4 |
| 16 | 32.9 | 29.2 | 42.1 |

- 1 スレッドでは Rust が最も速い（約 1.4〜1.5 倍）。スレッドを増やすと、三言語とも**遅くなります**。1 つのロットを全員が奪い合うので、並列にしても速くはなりません。排他のコストが並行の効果を打ち消す、典型的な形です
- 4 スレッド以上では、三言語の差は小さくなり、16 スレッドでは Rust が最も遅い結果になりました。原因は測っていません。ロックの実装（OS のロックと、JVM のロック）の違いが考えられますが、この章では断定しません
- このクラウドは 4 コアです。16 スレッドは「コアより多いスレッドが待つ」設定で、並列度の高い環境の数字ではありません
- W5 は、ロットを守るロックの時間を測る小さなモデルで、ドメインの判断（`decide`）は含みません。三言語とも、同じ仕様で、ベンチ側のコードとして書きました。引当の判断を含んだ並行の性能は、測っていません

ロックを外した版は、二重引当が**起きたり起きなかったりします**（実行のたびに数が変わる）。たとえば、保存したテスト出力では、超過は Rust が 4 スレッドで 1 件・16 スレッドで 3 件、Scala が 4 スレッドで 1 件、Kotlin は 3 つとも 0 件でした。同じ回数だけ試しても、起きない言語や設定があります。件数は再現しないので、数字は参考です（`results/raw/test_hash.log`）。

## まとめ

- 二重引当は、三言語とも書ける。Rust の型が消すのは、データ競合だけ
- 見つける道具が違う。Scala は**モデルの全順序**、Kotlin は**実コードの範囲つき探索**、Rust は**小さな関数の全順序**
- 排他の実行時間は、1 スレッドでは Rust が速く、競合が増えると三言語の差は小さい。並行の性能は、言語より、ロットの奪い合い方（設計）で決まる
