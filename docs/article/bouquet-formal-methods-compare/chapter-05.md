# 第 5 章 パフォーマンス：同じアルゴリズムを、同じ入力で測る

この章は、三言語の実行性能を、実測で比べます。測り方と公平性のルールは、[序](chapter-00.md)にあります。ここで先に断っておきます。

- 計測は、4 コアのクラウドのコンテナで、1 つずつ隔離して実行しました。値は**平均時間**です（p99 は取っていません）
- 比べるのは**公開済みのコードをそのまま**です。ただし、原因を調べるために、Scala の `ensuring` を外した参考実装と、Rust の入力の複製を除いた参考値も測りました（採点には使いません）
- 単位は、特に書かないかぎり、1 回の呼び出しあたりのマイクロ秒（µs）です

## W1 引当（`allocate`）

ロット n 件の列に、先頭から順に `need` 個を引き当てます。入力は共通で、三言語の出力のハッシュが一致することを、計測の前提にしています。

| ロット数 | Scala（公開コード） | Scala（`ensuring` なし・参考） | Kotlin | Rust（clone あり） | Rust（clone なし・参考） |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 10 | 5.01 | 0.25 | 0.17 | 0.06 | 0.04 |
| 1,000 | 76,752 | 33.8 | 13.0 | 4.94 | 2.12 |
| 10,000 | 7,880,479 | 371 | 137 | 28.4 | 21.1 |
| 100,000 | — | 6,439 | 2,225 | 564 | 252 |

### Scala の公開コードは、n が増えると桁違いに遅くなる

1,000 件で 76,752 µs、10,000 件で約 7.9 秒です。100,000 件は、10 分以内に終わらず、測れませんでした（表の「—」）。Kotlin・Rust は、n が 10 倍になると、約 6〜20 倍です。Scala の公開コードは、1,000 → 10,000 で約 100 倍です。**2 乗の増え方**です。

原因は、`allocate` の `require`・`ensuring` でした。Stainless の `require`・`ensuring` は、証明の対象であると同時に、**実行時にも評価されます**。公開コードの `allocate` は、再帰のたびに、`require` で `usableAvailable(lots, …)`（リストを 1 周）を呼び、`ensuring` で `totalOf`・`size`・`sumPicks`・`usableAvailable`・`unusable`（それぞれ 1 周）を呼びます（`apps/bouquet/domain/src/main/scala/bouquet/inventory/Allocation.scala`）。n 回の再帰で、毎回 n に比例する検査が走るので、2 乗になります。

同じアルゴリズムから、`require`・`ensuring` だけを外した参考実装は、次のとおりです。

```scala
def allocate(lots: SList[Lot], shipDate: Day, need: BigInt): (SList[Lot], SList[Pick]) =
  lots match
    case Nil()       => (Nil[Lot](), Nil[Pick]())
    case Cons(l, ls) =>
      if !Allocation.usableOn(l, shipDate) || l.available == 0 || need == 0 then
        val (rest, picks) = allocate(ls, shipDate, need)
        (Cons(l, rest), picks)
      else
        val take          = if l.available >= need then need else l.available
        val moved         = Lot(l.id, l.item, l.available - take, l.reserved + take, l.arrivedOn, l.expiresOn)
        val (rest, picks) = allocate(ls, shipDate, need - take)
        (Cons(moved, rest), Cons(Pick(l.id, Quantity(take)), picks))
```

出力のハッシュは、公開コードと同一です（序の表）。1,000 件で 76,752 µs → 33.8 µs と、約 2,270 倍になり、100,000 件も 6,439 µs で終わります。**遅さの主因は、言語ではなく、証明の記述が実行時にも評価されること**です。

ただし、これで Scala が Kotlin・Rust に追いついたわけではありません。外しても、Kotlin の約 2.7 倍、Rust（clone なし）の約 18 倍（10,000 件）です。深い非末尾再帰を持つ Stainless のリストは、`-Xss` を広げないと、100,000 件で `StackOverflowError` になります。

### Kotlin と Rust

Kotlin の `allocate` は、ループです。

```kotlin
/** 先頭のロットから順に need 個を利用可能から引当済へ移す。 */
fun allocate(lots: List<Lot>, shipDate: Day, need: Long): Pair<List<Lot>, List<Pick>> = allocateOnDay(lots, shipDate.value, need)

fun allocateOnDay(lots: List<Lot>, day: Long, need: Long): Pair<List<Lot>, List<Pick>> {
    require(need >= 0 && need <= usableAvailableOnDay(lots, day)) { "要求数量が、使える利用可能数量を超えています" }
    val out = ArrayList<Lot>(lots.size)
    val picks = ArrayList<Pick>()
    var left = need
    for (l in lots) {
        if (!(l.arrivedOn.value <= day && day <= l.expiresOn.value) || l.available == 0L || left == 0L) {
            out.add(l)
        } else {
            val take = if (l.available >= left) left else l.available
            out.add(Lot(l.id, l.item, l.available - take, l.reserved + take, l.arrivedOn, l.expiresOn))
            picks.add(Pick(l.id, Quantity(take)))
            left -= take
        }
    }
    return out to picks
}
```

Rust の `allocate`（`apps/bouquet-rust/domain/src/inventory/stock.rs`）は、Verus の仕様と証明が同じファイルにあり、実行されるコードは、ロットの列を 1 度走査するループです。Rust の値には、入力のロットの列を複製する時間（`clone`）が含まれます。複製を除いた参考値は、表の最右列で、n=100,000 で約 2.2 倍速くなります。

1,000 件以上では、Rust は Kotlin の約 2.6〜4.8 倍速い、という結果でした。理由（箱化、ガベージコレクション、JIT など）は、測っていません。

## W2 受注（Decider の畳み込み）

注文 n 件に、それぞれ 3 つのコマンド（受付・変更・出荷）を出して、状態を畳み込みます。

| 注文の件数 | Scala | Kotlin | Rust |
| ---: | ---: | ---: | ---: |
| 1,000 | 356 | 160 | 95.6 |
| 30,000 | 19,894 | 5,348 | 3,003 |
| 300,000 | 291,958 | 98,603 | 43,677 |

10 万件を超える規模で、Rust は Kotlin の約 2.3 倍、Scala の約 6.7 倍速い結果でした。Scala の差は、W1 ほど大きくありません。理由は確かめていません。受注の判断の `ensuring` は、リスト全体を走査しないので、W1 のような 2 乗にならない、という仮説があります（`ensuring` を外した受注の参考実装は、作っていません）。

## W4 在庫のイベント再生

ロット l 件に、引当のイベント m 件を再生して、最終の在庫を復元します。

| 規模 | Scala | Kotlin | Rust |
| :-- | ---: | ---: | ---: |
| 100 ロット・10,000 イベント | 2,954,762 | 6,684 | 394 |
| 1,000 ロット・10,000 イベント | — | 85,532 | 3,319 |

W4 は、三言語で差が最も大きいワークロードです。100 ロット・1 万イベントで、Kotlin は Rust の約 17 倍、Scala は約 7,500 倍です。Scala の 1,000 ロットは、7 分以上かかっても終わらず、打ち切りました（表の「—」）。

## W5 並行の引当

ロット 1 つに、複数のスレッドが同時に引き当てる時間です（第 4 章）。

| スレッド数 | Scala | Kotlin | Rust |
| ---: | ---: | ---: | ---: |
| 1 | 10,699 | 11,573 | 7,576 |
| 4 | 28,692 | 26,322 | 30,422 |
| 16 | 32,880 | 29,169 | 42,081 |

1 スレッドでは Rust が最速ですが、4 スレッド以上では、三言語の差は小さくなります。16 スレッドでは Rust が最も遅い結果でした。並行の性能は、言語より、ロックの奪い合い方で決まります。

## メモリと起動

W2 を、新しいプロセスで 1 回だけ実行して、終わるまでの最大常駐メモリ（RSS、n=300,000、3 回の中央値）と、n=1,000 で起動〜終了までの時間を測りました。

| 言語 | ピーク RSS（MB、中央値） | 起動〜終了（n=1,000、秒） | 点（メモリ / 起動 / 平均） |
| :-- | ---: | ---: | :-- |
| Scala | 538 | 0.439 | 2.79 / 1.00 / 1.89 |
| Kotlin | 521 | 0.304 | 2.83 / 1.00 / 1.92 |
| Rust | 116 | 0.004 | 5.00 / 5.00 / 5.00 |

JVM（Scala・Kotlin）は、Rust の約 4.5 倍のメモリを使います。起動は、n=1,000 で、Rust が約 4 ミリ秒、Kotlin が 0.30 秒、Scala が 0.44 秒です。**この起動の差は、JVM の立ち上がりと、JIT 前のコードの実行時間を含みます**（ウォームアップ後の W2 は、n=1,000 で 160 µs と 96 µs の差です）。

## 採点（実行性能・メモリと起動）

採点式は、「2 倍遅いごとに 1 点減（最良が 5 点、下限 1）」です。W1 は 10,000 件、W2 は 30 万件、W4 は 100 ロット・1 万イベント、W5 は 4 スレッドで比べ、4 つの点の幾何平均を、実行性能の点にします（3 言語すべてに値がある最大の規模。第 7 章で再び使います）。

| ワークロード | Scala | Kotlin | Rust | 点（Scala / Kotlin / Rust） |
| :-- | ---: | ---: | ---: | :-- |
| W1 引当（ロット 10,000 件、µs） | 7,880,479 | 137 | 28.4 | 1.00 / 2.73 / 5.00 |
| W2 受注（注文 300,000 件、µs） | 291,958 | 98,603 | 43,677 | 2.26 / 3.83 / 5.00 |
| W4 イベント再生（100 ロット・1 万イベント、µs） | 2,954,762 | 6,684 | 394 | 1.00 / 1.00 / 5.00 |
| W5 並行の引当（4 スレッド、µs） | 28,692 | 26,322 | 30,422 | 4.88 / 5.00 / 4.79 |
| **実行性能（幾何平均）** | | | | **1.82 / 2.69 / 4.95** |

## この章の限界

- 平均時間だけです。p99 は取っていません。Scala の W1（10,000 件）は、1 回の実行が重いため、起動した JVM が 1 つ・計測 3 回で、誤差が大きい値です（±約 3.2 秒）
- 測れなかった値（Scala の W1 100,000 件・W4 1,000 ロット）は、「測れなかった」と書き、数字にしていません。採点では、測れた規模で比べています
- 4 コアのクラウドのノイズがあります。Scala の W1 の短い規模の開始時に、短い別の処理が重なりました。差が 2,000 倍あるので、結論には影響しませんが、記録しておきます
- ワークロードは 3 種類（引当・受注・イベント再生）と並行です。予定在庫の漸化式（W3）は、実装していません
- 速さの理由（なぜ Kotlin が Rust より遅いか）は、測っていません。仮説にとどめます
