# 第 9 章 Event Sourcing と楽観的排他：「atomic」という前提を実装で守る

第 8 章の SPIN は、「届け日変更や新規受注を、**割り込みなしの 1 回の判断**として行えば、二重引当は起きない」ことを示しました（`atomic` の構成）。ただし、これは**前提**です。実装がそれを守っていなければ、意味がありません。

この章では、前提を実装で守る方法を見ます。

- **イベントストア**と、複数のストリームの**期待バージョンを検査する追記**（楽観的排他、ADR 0009）
- **commandId の記録**による、再送の冪等性（INV-14）

## この章の地図

```plantuml
@startuml
title 同じ在庫を同時に引き当てる 2 つの注文（楽観的排他）

participant "注文 1" as A
participant "注文 2" as B
database "在庫のストリーム" as S

A -> S : 読む（バージョン 1）
B -> S : 読む（バージョン 1）
A -> S : 追記（期待バージョン 1）
B -> S : 追記（期待バージョン 1）
note over S : 追記を受け付ける条件は？\n結果は、この章の「予想する」で考えます
@enduml
```

| 概念 | コード（`application`） |
| :-- | :-- |
| 判断の結果（イベント）を残す | `EventStore.append` |
| 判断のもとにした状態が変わっていないかを確かめる | `Append` の期待バージョン（`expected`）と、`InMemoryEventStore.step` |
| 競合したら読み直して判断し直す | `CommandHandler.retrying`（最大 3 回） |
| 再送を二重に処理しない | commandId の記録（`processed`・`DuplicateCommand`） |
| イベントから状態を復元する | `Projections`（INV-13） |

> `application` は、`domain` の Decider を殻から呼ぶ層です。業務の規則は、おもに Decider にあります。ただし、届け日の変更回数の上限（A-35）と、過去の日への変更の拒否（A-30）は、この層の `CommandHandler` が持っています。この 2 つは、Stainless の証明の外で、例示テストだけが守っています。この層の本来の仕事は「読む → 判断 → 追記 → 競合なら再試行」だけを受け持ちます。**永続化ストア（DB）は扱いません**。ストアは、メモリの上の実装（`InMemoryEventStore`）です。

前提：第 8 章を読んでいること。

## 準備

```bash
cd apps/bouquet
sbt "application/test"
```

`Tests: succeeded 39, failed 0` と出れば準備完了です。筆者の環境では、`domain` の検証を含め、`gulp bouquet:ci` 全体で約 2 分でした。

> 並行のテストは、実行する環境のコア数に左右されることがあります。このプロジェクトの記録（`aidlc/spaces/default/knowledge/documents/bouquet/学びとガードレール.md`）には、2 コアの CI で、並行（購読）のテストが 20 分止まったことが書かれています（付録 A）。

## 予想する

答えはこの章の最後の「予想の答え合わせ」にあります。

1. 在庫 5 に対して、5 個ずつの受注 2 件を**同時に**出します。期待バージョンの検査があるとき、成功するのは何件でしょう
2. 検査がない（そのまま追記する）ストアでは、何件が成功するでしょう
3. 負けたほうは、どんなエラーを受け取るでしょう
4. 届け日変更の上限が 1 回だったとき（A-35 の暫定値）、同じコマンドを**再送**すると、二重に処理されるでしょうか
5. 変更の上限を 2 回に緩めると、再送はどうなるでしょう。commandId を記録すると、どうなるでしょう

## 考え方

### 判断の結果をイベントとして残す

Decider（第 3 章）は、状態とコマンドから、イベントの列を返します。Event Sourcing では、状態そのものではなく、**イベントを追記**して残します。状態は、イベント列を順に畳み込んで復元します（INV-13）。

### 楽観的排他

追記のときに、「判断のもとにした状態（ストリームのバージョン）が、いまも同じか」を確かめます。違えば、**何も書かずに競合を返し**、読み直して判断し直させます。ロックを取らないので「楽観的」です。第 8 章の `atomic`（途中に割り込ませない）と同じ効果を、割り込みを許したうえで**後から検出**して得ます。

受注と在庫は別のストリームなので、1 回の判断で変わる複数のストリームの期待バージョンを、**まとめて 1 回の更新で検査**します（ADR 0009）。

## プログラミング

### 1. イベントストアの約束

```scala
trait EventStore:

  /** ストリームのバージョン（イベント数）とイベント列。存在しなければ (0, 空)。 */
  def load(stream: StreamId): IO[(Int, List[StoredEvent])]

  /** commandId が処理済（追記に成功したことがある）か。判断の前に確認し、再送を二重に判断しないために使う（INV-14）。 */
  def processed(commandId: CommandId): IO[Boolean]

  /** appends のすべてのストリームの期待バージョンが一致するときだけ、まとめて追記する。
    * 1 つでも違えば VersionConflict で何も書かない。commandId が記録済なら DuplicateCommand で何も書かない。
    * 追記が成功したときだけ commandId を記録する。
    */
  def append(commandId: CommandId, appends: List[Append]): IO[Either[AppendError, Unit]]
```

`append` は、複数のストリームを一度に受け取ります。1 つでも期待バージョンが違えば、何も書きません。

### 2. 追記の 1 手

```scala
/** 純粋な 1 手：状態と結果を返す。 */
def step(commandId: CommandId, appends: List[Append])(s: State): (State, Either[AppendError, Unit]) =
  if s.commands.contains(commandId) then (s, Left(AppendError.DuplicateCommand(commandId)))
  else
    appends
      .collectFirst {
        case a if s.streams.getOrElse(a.stream, Vector.empty).size != a.expected =>
          AppendError.VersionConflict(a.stream, a.expected, s.streams.getOrElse(a.stream, Vector.empty).size)
      } match
      case Some(conflict) => (s, Left(conflict))
      case None           =>
        val streams = appends.foldLeft(s.streams) { (m, a) =>
          m.updated(a.stream, m.getOrElse(a.stream, Vector.empty) ++ a.events)
        }
        (State(streams, s.commands + commandId), Right(()))
```

`step` は、状態を受け取り、新しい状態と結果を返す**純粋な関数**です。`InMemoryEventStore` は、これを `Ref.modify`（検査と書き込みを割り込みなしで行う）に渡します。第 8 章の「判断が原子的」を、ここで守っています。

### 3. 競合したら読み直す

```scala
private def retrying(commandId: CommandId)(attempt: => IO[Result]): IO[Result] =
  def go(left: Int): IO[Result] =
    // 処理済の commandId は判断し直さない（INV-14）。追記の側でも検査しているので、すれ違っても二重にはならない
    store.processed(commandId).flatMap(done =>
      if done then IO.pure(Left(AppError.Duplicate(commandId))) else attempt
    ).flatMap {
      case Left(AppError.Conflict(_)) if left > 0 => go(left - 1)
      case other                                  => IO.pure(other)
    }
  go(maxRetries)

```

処理済の commandId は、判断し直しません。競合は、最大 3 回まで読み直してやり直します。

### 4. 同時に引き当てる（Green と Red）

2 つの注文が、**同じバージョンの在庫を読んでから**追記に進むように、読み取りを待ち合わせる仕掛け（`GatedStore`）で再現します。まず、楽観的排他のあるストアです。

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

次に、期待バージョンを見ずに追記するだけの仮実装（`NaiveStore`。検証報告書では C-06）です。

```scala
/** 排他の無い仮実装（期待バージョンを見ずに、そのまま追記する）。排他が無いと二重引当が起きることを示す。 */
final class NaiveStore(ref: Ref[IO, Map[StreamId, Vector[StoredEvent]]]) extends EventStore:
  def load(stream: StreamId): IO[(Int, List[StoredEvent])]                               =
    ref.get.map(_.getOrElse(stream, Vector.empty)).map(es => (es.size, es.toList))
  def processed(commandId: CommandId): IO[Boolean]                                       = IO.pure(false)
  def append(commandId: CommandId, appends: List[Append]): IO[Either[AppendError, Unit]] = ref.update(m =>
    appends.foldLeft(m)((acc, a) => acc.updated(a.stream, acc.getOrElse(a.stream, Vector.empty) ++ a.events))
  )
    .as(Right(()))

```

```scala
test("排他が無いと二重引当が起きる（SPIN の MODE=0 の反例の再現。変異テスト）") {
  val inner   = NaiveStore.create.unsafeRunSync()
  val latch   = CountDownLatch[IO](2).unsafeRunSync()
  val store   = new GatedStore(inner, StreamId.stock(item), latch)
  newHandler(inner).receiveLot(CommandId("lot"), lot(1, 5)).unsafeRunSync()
  val handler = newHandler(store)
  val results = List(
    handler.placeOrder(CommandId("c1"), place(1, quantity = 5)),
    handler.placeOrder(CommandId("c2"), place(2, quantity = 5))
  ).parSequence.unsafeRunSync()
  assert(results.count(_.isRight) == 2) // 両方成功してしまう
  assert(allocationEvents(inner) == 2)  // 在庫 5 に対して 5 の引当が 2 つ決まった（二重引当）
}

```

2 つのテストの結果です。

```text
$ sbt "application/testOnly bouquet.application.CommandHandlerSpec -- -z INV-10 -z 排他が無い"
（sbt の出力から、テストの結果の行だけを残した）
CommandHandlerSpec:
- INV-10: 同じ在庫を同時に引き当てる 2 つの受注は、片方だけが成功する（楽観的排他）
- 排他が無いと二重引当が起きる（SPIN の MODE=0 の反例の再現。変異テスト）
Tests: succeeded 2, failed 0, canceled 0, ignored 0, pending 0
All tests passed.
```

2 つめのテストは、「両方成功する（二重引当）」ことを**確かめる**テストです。第 8 章の S-01（新規受注と届け日変更の競合）と同じ種類の競合（古い読み取りにもとづく、二重の追記）を、新規受注どうしで再現しています。受注と届け日変更、届け日変更と出荷、出荷どうしの並行は、あとの「並行のテストを足す」で、それぞれ 1 つずつ確かめます。

### 並行のテストを足す

全体レビューで、並行の確かめが新規受注どうしだけだと指摘されたので、3 つのテストを足しました（`CommandHandlerSpec`）。どれも、2 つの処理が同じ流れを同じバージョンで読んでから追記に進むようにして（`GatedStore`）、競合を 1 回起こします。

| テスト | 確かめること |
| :-- | :-- |
| 受注 × 届け日変更 | どちらも成功し、引当済は数量の合計（5）と一致する |
| 届け日変更 × 出荷 | 出荷は成功し、変更は成功か `AlreadyShipped`。総量は数量だけ減り、引当済は 0 |
| 出荷 × 出荷 | 出荷されるのは 1 回で、もう一方は `AlreadyShipped`。総量は 1 回分だけ減る |

再試行の既定値（最初の 1 回と 3 回の再試行で、合わせて 4 回）を数えるテストも足しました。筆者が `maxRetries` の既定値を 0 にしたところ、この 4 つのテストと、既存の INV-10 のテストの、合わせて 5 件が落ちました。ただし、確かめる競合の起こり方は、テストごとに 1 通りです。起こり方のすべてを調べたわけではありません。

実装側の検査を外すと、楽観的排他のテストが落ちるかも確かめました。`InMemoryEventStore` の、期待バージョンの検査の条件を `false` にして（変異）実行します。

```text
$ sed -i ... InMemoryEventStore.scala   # 期待バージョンの検査 `case a if ... != a.expected` を `case a if false && ...` にする
$ sbt "application/testOnly bouquet.application.CommandHandlerSpec -- -z INV-10"
（sbt の出力から、テストの結果の行だけを残した）
CommandHandlerSpec:
- INV-10: 同じ在庫を同時に引き当てる 2 つの受注は、片方だけが成功する（楽観的排他） *** FAILED ***
  2 did not equal 1 (CommandHandlerSpec.scala:58)
Tests: succeeded 0, failed 1, canceled 0, ignored 0, pending 0
*** 1 TEST FAILED ***
```

成功が 2 件になり、テストが落ちました。検査は、このテストで守られています。

### 5. 再送を TLA+ で調べる

同じコマンドが、何度届いても、効果は高々 1 回でなければなりません（INV-14）。小さなモデル（`BouquetResend.tla`）で調べます。

```tla
\* コマンドが届いたときの処理。効果が起きる（受け付けられる）のは、domain の判断が通るとき
Deliver(c) ==
  LET o == c[1] IN
  IF Idempotent /\ c \in ledger
  THEN UNCHANGED <<st, changes, applied, ledger>>
  ELSE IF c[2] = "ship" /\ st[o] = "受注済"
       THEN /\ st' = [st EXCEPT ![o] = "出荷済"]
            /\ applied' = [applied EXCEPT ![c] = @ + 1]
            /\ ledger' = ledger \cup {c}
            /\ UNCHANGED changes
       ELSE IF c[2] = "change" /\ st[o] = "受注済" /\ changes[o] < MaxChanges
            THEN /\ changes' = [changes EXCEPT ![o] = @ + 1]
                 /\ applied' = [applied EXCEPT ![c] = @ + 1]
                 /\ ledger' = ledger \cup {c}
                 /\ UNCHANGED st
            ELSE UNCHANGED <<st, changes, applied, ledger>>   \* 拒否：何も起きない
```

```tla
\* INV-14：どのコマンドの効果も、起きるのは高々 1 回
AppliedAtMostOnce == \A c \in Cmds : applied[c] <= 1
```

`Idempotent` が真なら、処理済のコマンドの再送は何もしません。変更の上限（`MaxChanges`）は、現在の値の 3 回（A-35。2026-12-23 に、暫定の 1 回から 3 回に決まりました。`application` の `CommandHandler` が守ります）と、上限が 1 回だったときの想定の両方を調べます。

まず、上限が 1 回だったときの想定で、commandId の記録は**なし**（`Resend_Guarded`）。

```text
$ java -cp tla2tools.jar tlc2.TLC -deadlock -workers auto -config Resend_Guarded.cfg BouquetResend
（TLC の出力から、起動時の行（Java の設定・ファイルの読み込み・構文の処理・一時ファイルの場所）を省いた）
Finished computing initial states: 1 distinct state generated at 2026-12-22 03:50:09.
Model checking completed. No error has been found.
  Estimates of the probability that TLC did not check all reachable states
  because two distinct states had the same fingerprint:
  calculated (optimistic):  val = 1.0E-16
101 states generated, 25 distinct states found, 0 states left on queue.
The depth of the complete state graph search is 5.
The average outdegree of the complete state graph is 1 (minimum is 0, the maximum 4 and the 95th percentile is 3).
Finished in 00s at (2026-12-22 03:50:09)
```

**通りました。** 再送を記録していなくても、変更は 1 回まで（上限が 1 回のとき）、出荷は受注済のときだけ（Decider）という守りが、結果として再送を防いでいます。

次に、現在の上限（3 回）で、記録は**なし**（`Resend_Loose`。検証報告書の C-07）。

```text
$ java -cp tla2tools.jar tlc2.TLC -deadlock -workers auto -config Resend_Loose.cfg BouquetResend
（TLC の出力から、起動時の行（Java の設定・ファイルの読み込み・構文の処理・一時ファイルの場所）を省いた）
Finished computing initial states: 1 distinct state generated at 2026-12-23 10:21:31.
Error: Invariant AppliedAtMostOnce is violated.
Error: The behavior up to this point is:
State 1: <Initial predicate>
/\ changes = (o1 :> 0 @@ o2 :> 0)
/\ st = (o1 :> "受注済" @@ o2 :> "受注済")
/\ applied = ( <<o1, "ship">> :> 0 @@
  <<o1, "change">> :> 0 @@
  <<o2, "ship">> :> 0 @@
  <<o2, "change">> :> 0 )
/\ sent = {}
/\ ledger = {}

State 2: <Send(<<o1, "change">>) line 58, col 12 to line 58, col 66 of module BouquetResend>
/\ changes = (o1 :> 1 @@ o2 :> 0)
/\ st = (o1 :> "受注済" @@ o2 :> "受注済")
/\ applied = ( <<o1, "ship">> :> 0 @@
  <<o1, "change">> :> 1 @@
  <<o2, "ship">> :> 0 @@
  <<o2, "change">> :> 0 )
/\ sent = {<<o1, "change">>}
/\ ledger = {<<o1, "change">>}

State 3: <Resend(<<o1, "change">>) line 59, col 14 to line 59, col 58 of module BouquetResend>
/\ changes = (o1 :> 2 @@ o2 :> 0)
/\ st = (o1 :> "受注済" @@ o2 :> "受注済")
/\ applied = ( <<o1, "ship">> :> 0 @@
  <<o1, "change">> :> 2 @@
  <<o2, "ship">> :> 0 @@
  <<o2, "change">> :> 0 )
/\ sent = {<<o1, "change">>}
/\ ledger = {<<o1, "change">>}

51 states generated, 25 distinct states found, 8 states left on queue.
The depth of the complete state graph search is 5.
Finished in 00s at (2026-12-23 10:21:31)
Trace exploration spec path: ./BouquetResend_TTrace_1798021290.tla
```

`AppliedAtMostOnce` が破られました。同じ「変更」コマンドを送って、再送すると、**効果が 2 回**起きます（`applied` が 2）。

最後に、上限は 3 回のまま、commandId を記録する（`Resend_Idem`）。

```text
$ java -cp tla2tools.jar tlc2.TLC -deadlock -workers auto -config Resend_Idem.cfg BouquetResend
（TLC の出力から、起動時の行（Java の設定・ファイルの読み込み・構文の処理・一時ファイルの場所）を省いた）
Finished computing initial states: 1 distinct state generated at 2026-12-23 10:21:32.
Model checking completed. No error has been found.
  Estimates of the probability that TLC did not check all reachable states
  because two distinct states had the same fingerprint:
  calculated (optimistic):  val = 1.0E-16
101 states generated, 25 distinct states found, 0 states left on queue.
The depth of the complete state graph search is 5.
The average outdegree of the complete state graph is 1 (minimum is 0, the maximum 4 and the 95th percentile is 3).
Finished in 00s at (2026-12-23 10:21:32)
```

通りました。

つまり、上限が 1 回のうちは、変更回数の上限が、偶然、再送を防いでいました。2026-12-23 に上限を 3 回に決めたので、いまは**上限は再送を防げず、commandId の記録が唯一の守り**です。実装は記録を持つので、二重には処理されません（次の節）。

### 6. commandId の記録を実装で守る

`CommandHandler` は、判断の前に `processed` を確かめ（上の `retrying`）、ストアも、追記のときに、記録済の commandId を拒否します（`DuplicateCommand`）。

```scala
test("INV-14: 同じ commandId の再送は DuplicateCommand で、何も書かれない") {
  val store = newStore
  store.append(CommandId("c1"), List(Append(a, 0, List(ev(1))))).unsafeRunSync()
  val r     = store.append(CommandId("c1"), List(Append(a, 1, List(ev(1))))).unsafeRunSync()
  assert(r == Left(AppendError.DuplicateCommand(CommandId("c1"))))
  assert(store.load(a).unsafeRunSync() == (1, List(ev(1))))
}

```

殻の側の性質テストは、次のとおりです。

```scala
test("INV-14: 各コマンドを何度再送しても、イベント列は 1 回ずつ送った場合と同じ。再送は Duplicate か、最初と同じ拒否") {
  forAll(Gen.choose(0, 12).flatMap(n => Gen.listOfN(n, commands)), Gen.choose(1, 3)) { (seq, resends) =>
    val once  = freshStore
    val many  = freshStore
    val hOnce = newHandler(once)
    val hMany = newHandler(many)
    seq.zipWithIndex.foreach { case (cmd, i) =>
      val id    = CommandId(s"c$i")
      val first = cmd(id)(hOnce).unsafeRunSync()
      val r0    = cmd(id)(hMany).unsafeRunSync()
      assert(r0 == first)
      (1 to resends).foreach { _ =>
        val again = cmd(id)(hMany).unsafeRunSync()
        again match
          case Left(AppError.Duplicate(d)) => assert(d == id && first.isRight)
          case other                       => assert(first.isLeft && other == first)
      }
    }
    assert(snapshot(many) == snapshot(once))
  }
}
```

ストアの重複の検査を外す変更（`if false && ...`）を入れて、どのテストが落ちるかを確かめました。

```text
$ sed -i ... InMemoryEventStore.scala   # 処理済の commandId の検査 `if s.commands.contains(commandId)` を `if false && ...` にする
$ sbt "application/testOnly bouquet.application.IdempotencySpec"
（sbt の出力から、テストの結果の行だけを残した）
IdempotencySpec:
- INV-14: 各コマンドを何度再送しても、イベント列は 1 回ずつ送った場合と同じ。再送は Duplicate か、最初と同じ拒否
Tests: succeeded 1, failed 0, canceled 0, ignored 0, pending 0
All tests passed.

$ sbt "application/test"   # 同じ変更のまま、application のテスト全部
（失敗した 1 件と、件数の行だけを残した）
EventStoreSpec:
- INV-14: 同じ commandId の再送は DuplicateCommand で、何も書かれない *** FAILED ***
  Right(<(), the Unit value>) did not equal Left(DuplicateCommand(CommandId("c1"))) (EventStoreSpec.scala:57)
Tests: succeeded 34, failed 1, canceled 0, ignored 0, pending 0
*** 1 TEST FAILED ***
```

**`IdempotencySpec` は落ちませんでした**。ハンドラが判断の前に `processed` を確かめるので、ストアの検査を外しても、再送はハンドラで止まります。落ちたのは、ストアを直接呼ぶ `EventStoreSpec` のテストだけです。2 つの層（ハンドラとストア）の検査を、それぞれのテストが守っています。

### 7. イベントから状態を復元する（INV-13）

```scala
test("INV-13: ストアのイベントから復元した状態は、domain の replay と一致する（受注・在庫）") {
  forAll(sequences) { seq =>
    val store  = freshStore
    run(store, seq)
    orderIds.foreach { id =>
      val events = store.load(StreamId.order(id)).unsafeRunSync()._2
      val domain = events.collect { case StoredEvent.OrderEv(e) => e }
      assert(OrderDecider.applicable(OrderState.Initial, SList(domain*)))
      assert(Projections.order(events) == OrderDecider.replay(OrderState.Initial, SList(domain*)))
    }
    val events = stockEvents(store)
    val domain = events.collect { case StoredEvent.StockEv(e) => e }
    assert(Projections.stock(events) == InventoryDecider.replay(Stock(SList[Lot]()), SList(domain*)))
  }
}

```

ストアに残ったイベントから `Projections` で復元した状態は、`domain` の `replay` と一致します。ScalaCheck で、ランダムなコマンド列について確かめています。

### 予想の答え合わせ

| 予想 | 答え |
| :-- | :-- |
| 1 | 1 件。もう 1 件は競合のあと、読み直して在庫不足で拒否される（第 4 節の最初の出力。`results.count(_.isRight) == 1` のテストが通る） |
| 2 | 2 件。両方成功して、在庫 5 に 5 の引当が 2 つ決まる（二重引当） |
| 3 | 在庫不足の拒否（`StockRejected`）。競合のエラー（`Conflict`）は、再試行が 3 回続いたときだけ |
| 4 | 上限が 1 回なら、二重にならない。変更回数の上限などの守りで防がれる（`Resend_Guarded` が通る）。現在の 3 回では防げない（`Resend_Loose` が破られる） |
| 5 | 上限が 3 回で記録がなければ、効果が 2 回起きる（`Resend_Loose` が破られる）。commandId を記録すれば通る（`Resend_Idem`） |

TLC の状態数は、第 6 章で測ったとおり、実行のたびに変わることがあります。この章の `Resend_Loose` は、筆者が 3 回実行して、生成した状態数が 41・39・51 でした。反例の長さを確かめた 2 回は、どちらも 3 つの状態でした。

## 規則で言うと

| 項目 | 保証すること | 保証しないこと |
| :-- | :-- | :-- |
| INV-10 | インメモリのストアで、2 つの注文が同じ在庫を同時に引き当てても、成功は 1 件。外すとテストが落ちる | 永続化ストア（DB）。複数のプロセス。同時のテストは、競合の起こり方を 1 通りに固めた例示（新規受注どうし、受注 × 届け日変更、届け日変更 × 出荷、出荷 × 出荷）だけ。起こり方のすべては調べていない |
| INV-14 | commandId の記録で、再送を二重に処理しない。TLA+ は 2 受注・上限 1〜2 回 | 再送の間に別のコマンドが入る全順序（TLA+ のモデルの範囲だけ） |
| INV-13 | ランダムなコマンド列で、復元が `replay` と一致する | イベントの形式の変更（スキーマの進化） |
| モデルと実装 | 反例は、実装の追記・再送の設計に反映された | TLA+ から Decider への変換は**人が行う**。写し間違いはこの検査の外 |

**このモデルが成り立たない場面**：このストアは、メモリの上の `Ref.modify` で、検査と書き込みを割り込みなしで行います。実際の DB では、これを**トランザクションや条件つき書き込み**で実現します。同じ検査を、同じ仕様テスト（`EventStoreSpec`）で流して確かめる必要があります。

## 練習問題

1. `CommandHandler` の `maxRetries` を 0 にして、「同時に引き当てる」テストを実行すると、負けたほうのエラーは何になるでしょう。予想してから実行してください（確かめたら元に戻します）
2. 第 6 節で、`IdempotencySpec` が、ストアの重複検査を外した変更を見逃しました。この見逃しは、問題でしょうか。ハンドラの検査と、ストアの検査を、両方残す理由を考えてください
3. `Resend_Loose` の `MaxChanges` を 2 にすると、反例の長さは変わるでしょうか。予想してから実行してください

<details>
<summary>ヒント</summary>

1. 筆者が測ったところ、INV-10 の同時のテストが落ち（`application` は 34 件成功・1 件失敗）、負けたほうのエラーは `Conflict(VersionConflict(StreamId("stock-1"), 1, 2))` でした。再試行がないので、競合のまま返ります。なお、「3 回再試行したあと Conflict を返す」テストは、ハンドラを別に作るので、この変更では落ちません。つまり、デフォルトの回数（3 回）そのものを守るテストは、ありません
2. 見逃しは、2 つの層が重なっているために起きています。ハンドラの検査は、`processed` と `append` の間に、別のリクエストが同じ commandId で割り込むときの守りには足りません（確認してから書くまでに間がある）。ストアの検査は、その間を埋めます。筆者は、この割り込みを再現するテストを書いていません
3. 筆者が測ったところ、`MaxChanges = 2` でも `3` でも、反例は 3 つの状態のままでした（`Send` のあと `Resend` で、効果が 2 回になります）。上限を増やしても、長さは変わりません。効果が 2 回起きた時点で、`AppliedAtMostOnce` が破られるためです

</details>

## まとめ

- 第 8 章の `atomic` という前提を、**期待バージョンを検査する追記**で守りました。外すとテストが落ちます
- 排他がないストアでは、二重引当が実装の層でも起きます（第 8 章の S-01 と同じ種類の競合を、新規受注どうしで再現。ほかの組み合わせは、成功する側を確かめるテストです）
- 再送は、上限が 1 回のうちは上限の守りで防がれていましたが、上限を 3 回にした現在は、commandId の記録だけが守りです
- ハンドラとストアの検査は、別々のテストが守っています。片方のテストだけでは、もう片方の変更を見逃します
- 保証は、インメモリのストアの範囲です

次の第 10 章では、ここまでの結果を、検証報告書に書きます。「何が保証されないか」を、どう書くかが主題です。
