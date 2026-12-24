# 第 9 章 Event Sourcing と楽観的排他：期待バージョンが、二重引当を防ぐ

第 8 章は、`@Synchronized` で、1 つの在庫の二重引当を防ぎました。ところが、実際の注文は、**受注と在庫の 2 種類のストリームを、1 回の判断で変えます**。ロックを、ストリームの数だけ取ると、行き詰まりの危険が増えます（S-03）。この章は、別の道を取ります。**期待バージョンつきの追記**（楽観的排他）です。読んだときのバージョンを覚えておき、追記のときに「まだ同じか」を確かめ、違えば何も書かずに、最初から読み直します。この章には、変更回数の上限（A-35）も出てきます。第 7 章で「Decider は回数を数えない」と書いたものを、ここ（殻）に置きます。

| 要求 | 内容 |
| :-- | :-- |
| INV-10 | 二重引当をしない（ストリームをまたいでも） |
| INV-14 | 同じコマンドの再送で、二重に処理しない |
| A-35 | 届け日の変更は、3 回まで（Scala 版でユーザーが決定） |

## この章の地図

| 概念 | コード |
| :-- | :-- |
| ストリーム・イベント・追記 | `Types.kt`（`StreamId`、`StoredEvent`、`Append`） |
| ストア | `EventStore`、`InMemoryEventStore` |
| 現在の状態の復元 | `Projections` |
| 読む → 判断 → 追記 → 再試行 | `CommandHandler` |
| テスト | `CommandHandlerSpec`、`EventStoreSpec`、`OptimisticLockSpec`（Lincheck） |

前提：第 4 章・第 6 章・第 8 章を読んでいること。Gradle の別モジュール `application` に置いています。

## 準備

```bash
cd apps/bouquet-kotlin
./gradlew :application:test
```

## 予想する

1. 2 つの注文が、同じ最後の 1 個を同時に引き当てようとします。期待バージョンつきのストアでは、片方の追記は、どうなりますか
2. 競合した注文は、そのまま失敗しますか。それとも、最初から読み直しますか。読み直したら、結果は何ですか
3. 同じ `commandId` で、注文を 2 回送ると、何が起きますか
4. 届け日を 4 回変えようとすると、4 回目は、どこで拒否されますか。Decider ですか、殻ですか
5. 期待バージョンを検査しないストアでは、Lincheck の**既定の**シナリオ（第 8 章の設定なし）で、二重引当は見つかりますか

## 考え方

### イベントの列が、状態の正本

ストアには、状態ではなく、**イベントの列**を置きます（INV-13：同じ列からは、同じ状態を復元できる）。現在の状態は、列を先頭から `evolve` で畳み込んで復元します（`Projections`）。バージョンは、列の長さです。

### 読む → 判断 → 追記 → 競合なら再試行

判断（Decider）は純粋で、ストアに触りません。ハンドラが、ストアから読み、Decider に渡し、結果のイベントを、**読んだときのバージョンつきで**追記します。

```kotlin
interface EventStore {
    /** ストリームのバージョン（イベント数）とイベント列。なければ (0, 空)。 */
    fun load(stream: StreamId): Pair<Int, List<StoredEvent>>

    /** commandId が処理済か。判断の前に確かめ、再送を二重に判断しないために使う（INV-14）。 */
    fun processed(commandId: CommandId): Boolean

    /**
     * appends のすべてのストリームの期待バージョンが一致するときだけ、まとめて追記する。
     * 1 つでも違えば VersionConflict で、何も書かない。commandId が記録済なら DuplicateCommand で、何も書かない。
     */
    fun append(commandId: CommandId, appends: List<Append>): Either<AppendError, Unit>
}
```

追記の検査と書き込みは、1 回の排他の中で行います。1 つでもバージョンが違えば、何も書きません。

```kotlin
/** 純粋な 1 手：状態と結果を返す。 */
fun step(commandId: CommandId, appends: List<Append>, s: State): Pair<State, Either<AppendError, Unit>> {
    if (commandId in s.commands) return s to AppendError.DuplicateCommand(commandId).left()
    for (a in appends) {
        val actual = (s.streams[a.stream] ?: emptyList()).size
        if (actual != a.expected) return s to AppendError.VersionConflict(a.stream, a.expected, actual).left()
    }
    var streams = s.streams
    for (a in appends) streams = streams + (a.stream to ((streams[a.stream] ?: emptyList()) + a.events))
    return State(streams, s.commands + commandId) to Unit.right()
}
```

## プログラミング

### 1. 受注を受け付ける（Red → Green）

Red は、ハンドラの 3 つのコマンドを `TODO()` にして、テストを書いたところから始めました。

```text
CommandHandlerSpec > 在庫があれば、受注を受け付け、受注と在庫のストリームに、1 回で追記する FAILED
CommandHandlerSpec > 在庫が足りなければ、拒否し、何も追記しない FAILED
CommandHandlerSpec > 構成のない商品は、拒否する FAILED
CommandHandlerSpec > INV-14: 同じ commandId の再送は、二重に処理しない FAILED
CommandHandlerSpec > 届け日変更：足りるなら、旧引当を解放して引き当て直し、届け日が変わる FAILED
CommandHandlerSpec > 届け日変更：変更後の出荷日に足りなければ、拒否し、何も追記しない（TLA+ C-02） FAILED
CommandHandlerSpec > A-35: 届け日の変更は 3 回まで。4 回目は、上限で拒否する（C-05 の対策） FAILED
CommandHandlerSpec > 受付されていない受注の変更は、Decider の拒否（NotPlaced）をそのまま返す FAILED
[application] Tests: succeeded 3, failed 8
（CommandHandler の 3 つのコマンドを TODO() にした状態。EventStoreSpec の 3 件は、ストアだけで通る）
```

ストアだけのテスト（`EventStoreSpec`）は通り、ハンドラのテストだけが落ちています。

```kotlin
fun placeOrder(commandId: CommandId, command: OrderCommand.PlaceOrder): Result = retrying(commandId) {
    val composition = catalog[command.product] ?: return@retrying AppError.UnknownProduct(command.product).left()
    val lines = Composition.requiredItems(composition, command.quantity).fold(
        { return@retrying AppError.ProductRejected(it).left() },
        { it },
    )
    val (orderVersion, orderEvents) = store.load(StreamId.OfOrder(command.orderId))
    val shipDay = Shipping.shipDate(command.deliveryDate).day
    val plan = OrderDecider.decide(Projections.order(orderEvents), command)
        .orderRejected()
        .flatMap { events ->
            allocations(loadStocks(lines), command.orderId, shipDay, release = false).map { stockAppends ->
                listOf(Append(StreamId.OfOrder(command.orderId), orderVersion, events.map(::OrderEv))) + stockAppends
            }
        }
    run(commandId, plan)
}
```

受注のストリームと、単品ごとの在庫のストリームを、**1 回の追記にまとめます**。どれか 1 つでも、バージョンが違えば、全部が書かれません。在庫が足りなければ、Decider が拒否し、何も追記されません。

### 2. 競合したら、読み直す

```kotlin
/** 処理済なら Duplicate。競合のときだけ、上限まで最初から読み直して再試行する。 */
private fun retrying(commandId: CommandId, attempt: () -> Result): Result {
    var left = maxRetries
    while (true) {
        // 処理済の commandId は判断し直さない（INV-14）。追記の側でも検査しているので、すれ違っても二重にはならない
        val result = if (store.processed(commandId)) AppError.Duplicate(commandId).left() else attempt()
        if (result is Either.Left && result.value is AppError.Conflict && left > 0) left-- else return result
    }
}
```

競合したときだけ、上限（3 回）まで、最初から読み直します。読み直すと、先に追記された引当が見えるので、足りなければ、今度は Decider が拒否します。処理済の `commandId` は、判断し直しません（INV-14）。

### 3. 届け日変更の回数の上限は、殻に置く（A-35）

```kotlin
/** 届け日変更：旧い引当を解放してから、新しい出荷日で引き当て直す。回数の上限（A-35）は、ここで検査する。 */
fun changeDeliveryDate(commandId: CommandId, orderId: OrderId, newDate: DeliveryDate): Result = retrying(commandId) {
    val (version, events) = store.load(StreamId.OfOrder(orderId))
    val state = Projections.order(events)
    if (state !is OrderState.Placed) {
        // 受付済でなければ、Decider が NotPlaced・AlreadyShipped などを返す（在庫は見ない）
        val plan = OrderDecider.decide(state, OrderCommand.ChangeDeliveryDate(orderId, newDate, false))
            .orderRejected()
            .map { listOf(Append(StreamId.OfOrder(orderId), version, it.map(::OrderEv))) }
        return@retrying run(commandId, plan)
    }
    val changes = events.count { it is OrderEv && it.event is OrderEvent.DeliveryDateChanged }
    if (changes >= maxDeliveryChanges) return@retrying AppError.ChangeLimitReached(orderId, maxDeliveryChanges).left()
    val composition = catalog[state.order.product] ?: return@retrying AppError.UnknownProduct(state.order.product).left()
    val lines = Composition.requiredItems(composition, state.order.quantity).fold(
        { return@retrying AppError.ProductRejected(it).left() },
        { it },
    )
    val newShip = Shipping.shipDate(newDate).day
    val reallocations = allocations(loadStocks(lines), orderId, newShip, release = true)
    // 足りるか（stockEnough）は、在庫の Decider が引当を認めるかで導出する
    val command = OrderCommand.ChangeDeliveryDate(orderId, newDate, reallocations.isRight())
    val plan = OrderDecider.decide(state, command)
        .orderRejected()
        .flatMap { orderEvents ->
            reallocations.map { stockAppends ->
                listOf(Append(StreamId.OfOrder(orderId), version, orderEvents.map(::OrderEv))) + stockAppends
            }
        }
    run(commandId, plan)
}
```

変更の回数は、受注のストリームの `DeliveryDateChanged` を数えれば分かります。上限に達したら、Decider に渡す前に、`ChangeLimitReached` で拒否します。第 7 章の C-05（変更を繰り返して、出荷を延ばし続ける）の入口は、これで 3 回で止まります（例示のテストで確認）。L-01 が成り立つことは、この実装では言えないままです。

上限を Decider に置かなかったのは、Decider が持つ状態（`Order`）に、変更の回数がないからです。回数を持たせると、`Order` の不変条件と、証明が増えます。Scala 版は、殻に置く道を選びました。Kotlin 版も、それに合わせています（上限を Decider に移すなら、新しい ADR が要ります）。

足りるか（`stockEnough`）は、在庫の Decider が、引当を認めるかで導きます。足りなければ、受注の Decider が `InsufficientStock` で拒否します（TLA+ の C-02）。

### 4. 期待バージョンを外すと、二重引当が起きる（Lincheck）

期待バージョンを検査しないストア（`UncheckedEventStore`）を作り、第 8 章と同じ設定で、Lincheck に渡します。

```kotlin
private fun options() = ModelCheckingOptions().threads(2).actorsPerThread(1).actorsBefore(0).actorsAfter(0)
    .iterations(20).invocationsPerIteration(1000)
```

```kotlin
test("期待バージョンを検査しないストアは、二重引当をする。Lincheck が見つける") {
    val e = shouldThrow<LincheckAssertionError> { options().check(UncheckedStoreTest::class.java) }
    e.message!! shouldContain "orderA"
}
```

期待バージョンを検査するストアは、同じシナリオで通ります。競合した注文は、読み直して、在庫がなくて拒否されます。

```kotlin
test("期待バージョンを検査するストアなら、同じシナリオで、二重引当をしない（競合した方は再試行して、在庫なしで拒否される）") {
    options().check(CheckedStoreTest::class.java)
}
```

第 8 章の教訓は、ここでも効きます。この「通る」は、逐次のテスト（`CommandHandlerSpec`）と対です。

### 5. 再試行と上限は、壊して確かめた

レビューで、最初のテストは、再試行の条件を壊しても通ると指摘されました。再試行は、追記の試行回数を数えるストア（最初の数回を競合にする）で確かめます（`RetrySpec`）。

```text
$ （再試行の条件を `left > 0` から `false` に変えた）
RetrySpec > 競合したら、最初から読み直して再試行し、成功する FAILED
RetrySpec > 競合が続けば、上限（maxRetries + 1 回の試行）で、Conflict を返す FAILED
[application] Tests: succeeded 14, failed 2
> Task :application:test FAILED
BUILD FAILED in 1m 15s

$ （上限の検査を `changes >= maxDeliveryChanges` から `false` に変えた）
CommandHandlerSpec > A-35: 届け日の変更は 3 回まで。4 回目は、上限で拒否する（C-05 の対策） FAILED
[application] Tests: succeeded 15, failed 1
> Task :application:test FAILED
BUILD FAILED in 1m 10s
（どちらも、元に戻すと、application の 16 件が成功する）
```

再試行を外すと、再試行のテスト 2 件が落ち、上限（A-35）の検査を外すと、上限のテストが落ちます。

### 既知の制限

この章の `application` は、Scala 版より小さく、次の制限があります（報告書にも書きました）。

- 届け日変更の解放は、`InventoryDecider` を通さず、殻が `StockReleased` を直接作ります。「業務ルールは Decider にだけある」に、例外があります。直すなら、解放も Decider の判断を通します（設計の変更なので、判断が要ります）
- 解放する単品は、受付のときの構成ではなく、**いまの商品構成（`catalog`）**から決めます。構成を変えて作り直すと、解放が漏れます。構成は変わらない、という前提です
- テストの商品は、単品 1 つだけです。複数の単品にまたがる受注は、試していません
- 出荷（`ship`）、読み取りモデル、現在日の検査は、写していません

## 予想の答え合わせ

| 問い | 答え |
| :-- | :-- |
| 1 | `VersionConflict` で、何も書かれない |
| 2 | 最初から読み直す（上限 3 回）。読み直すと、在庫がないので、`StockRejected` |
| 3 | 2 回目は `Duplicate`。二重に処理されない |
| 4 | 殻（`CommandHandler`）で、`ChangeLimitReached` |
| 5 | 既定では見つからない（前後の逐次の操作が、在庫を先に使ってしまう）。第 8 章と同じく、前後の逐次を 0 にすると見つかる |

## 規則で言うと

| 保証 | 水準 |
| :-- | :-- |
| 期待バージョンが合わなければ、何も書かない | Kotest（`EventStoreSpec`） |
| 同時の 2 注文で、二重引当をしない | Lincheck（2 スレッド、1 操作ずつ、探した範囲）。**証明ではない** |
| 再送で二重に処理しない | Kotest（例示）。モデル検査は、Scala 版の TLC の結果を引用 |
| 変更回数の上限 | Kotest（殻）。Decider は数えない |

## 練習問題

1. `maxRetries` を 0 にすると、片方の注文は、何を返しますか。試してください
2. 受注の追記に失敗したとき、在庫のストリームだけが書かれる状況は、起きますか。なぜですか
3. 上限を Decider に移す案の利点と、増えるものを、1 つずつ挙げてください

## まとめ

- ストアには、状態ではなく、イベントの列を置く
- 複数のストリームは、期待バージョンつきで、1 回に追記する。1 つでも古ければ、全部書かない
- 競合は、読み直して再試行する。読み直せば、先の結果が見える
- 変更回数の上限は、殻に置く。Decider は数えない
- 二重引当の防止は、Lincheck で、探した範囲だけ確かめた
