# 第 9 章 イベントストアと楽観的排他：「判断全体を割り込ませない」を実装で守る

第 8 章で、二重引当を防ぐには「判断全体を 1 回で守る」必要があると確かめました。ロックで守る方法もありますが、イベントを保存する仕組み（Event Sourcing）では、もう一つの方法があります。**書くときに、判断のもとにした版（バージョン）がいまも同じかを確かめる**方法です。これを**楽観的排他**と呼びます。

この章では、application 層を、Rust で作ります。

- **INV-14**：同じ commandId のコマンドは、二重に処理されない
- **A-35**：届け日の変更は、1 件につき 3 回まで（k2works が 2026-12-23 に決めた）
- **A-30**：変更後の出荷日が、現在日より前なら拒む

> この章の application は、**受注の 1 ストリームに絞った写し**です。Scala 版は、受注と単品ごとの在庫を別のストリームにして、1 回の判断で変わる分を 1 回の追記にまとめます（ADR 0009）。Rust 版には、まだ在庫のストリームがありません。複数のストリームをまたぐ原子性は、この連載の Rust 版では調べていません。

## この章の地図

```plantuml
@startuml
title 読む → 判断する → 追記する（版が違えば、読み直す）

participant "CommandHandler" as H
participant "InMemoryEventStore" as S
participant "decide（domain）" as D

H -> S : load(受注) → (版, イベント列)
H -> D : decide(状態, コマンド)
D --> H : 新しいイベント
H -> S : append(commandId, 受注, 期待する版, イベント)
S --> H : 成功 / 版の競合 / 処理済
note right of H : 競合なら、最初から読み直す（上限 3 回）
@enduml
```

| 概念 | コード |
| :-- | :-- |
| 版の照合（楽観的排他） | `append_if_version`（Verus が証明） |
| イベントストア | `InMemoryEventStore`（検査と追記を 1 つの `Mutex` の中で行う） |
| 再送の防止（INV-14） | `processed`・`DuplicateCommand` |
| 変更回数の上限（A-35）・現在日（A-30） | `CommandHandler::change_delivery_date`（`decide` の外） |

前提：第 3 章（`decide`・`evolve`）と第 8 章（loom）を読んでいること。

## 準備

```bash
cd getting-started-formal-methods/apps/bouquet-rust
cargo test
cargo kani
verus --crate-type=lib application/src/store.rs
```

```text
test result: ok. 74 passed; 0 failed; ...
Complete - 7 successfully verified harnesses, 0 failures, 7 total.
verification results:: 5 verified, 0 errors
```

## 予想する

答えはこの章の最後の「予想の答え合わせ」にあります。

1. 「期待する版が合うときだけ追記する」を、Verus で証明できますか。どんな形の約束になりますか
2. 2 つの書き手が、同じ版から追記したら、何が起きますか。版の照合をなくすと、loom は何を見つけますか
3. 変更回数の上限を、`decide` ではなく `CommandHandler` に置くのは、なぜですか
4. 同じ commandId が再送されたら、どうなりますか
5. 版の競合が何度も続いたら、どうなりますか

## 考え方

### 判断の結果を、イベントとして残す

`decide` は、コマンドから新しいイベントを返します。保存するのは、**状態ではなく、イベント**です。状態は、イベントを順に `evolve` に流して復元します（第 3 章の `replay`）。ストリーム（この章では受注 1 件分）の**版**は、イベントの数です。

### 楽観的排他

判断は、「版 n まで読んだ」状態をもとにします。書くときに、ストリームの版がまだ n なら、判断のもとは古くなっていません。追記できます。n でなければ、別の書き手が先に書いたので、**何も書かず**に、読み直してやり直します。

ロックは、判断の間ずっと他の書き手を止めますが、楽観的排他は止めません。**書く一瞬だけ**、版を照合します。

### 上限は、`decide` の外に置く

届け日の変更が何回目かは、イベントの履歴を数えないと分かりません。`decide` は、現在の状態とコマンドだけを見る関数（第 3 章）で、履歴の回数を持ちません。上限は、履歴を読む `CommandHandler` が検査します（Scala 版と同じです）。

## プログラミング

### 1. 版の照合を証明する

```rust
/// 期待する版が合うときだけ、イベントを追記する（楽観的排他）。版は、ストリームのイベント数。
pub fn append_if_version<T>(events: &mut Vec<T>, expected: usize, new_events: &mut Vec<T>) -> (r: Result<(), AppendError>)
    ensures
        r is Ok <==> old(events)@.len() == expected,
        r is Ok ==> final(events)@ == old(events)@ + old(new_events)@,
        r is Err ==> final(events)@ == old(events)@,
{
    let actual = events.len();
    if actual == expected {
        events.append(new_events);
        Ok(())
    } else {
        Err(AppendError::VersionConflict { expected, actual })
    }
}
```

事後条件は 3 行です。

- 成功するのは、**いまの版が期待する版と等しいとき、かつそのときだけ**（`<==>`）
- 成功したら、イベント列は、元の列に新しいイベントを足したもの
- 失敗したら、イベント列は**変わらない**（何も書かない）

```text
verification results:: 5 verified, 0 errors
```

イベントの型 `T` に依らない（ジェネリック）ので、証明は、どんなイベントにも効きます。

**証明が本当に効くか**を確かめます。照合の条件を、わざと `true` に変えます。

```text
error: postcondition not satisfied
   |           ^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^ failed this postcondition
verification results:: 4 verified, 1 errors
error: aborting due to 1 previous error
```

Verus が、事後条件を満たさないと言います（変更は元に戻しました）。テストでは、1 本だけが落ちました。

```text
test handler::tests::a_conflict_that_never_clears_is_returned_after_the_retries ... FAILED
test result: FAILED. 6 passed; 1 failed; 0 ignored; 0 measured; 0 filtered out; finished in 0.00s
```

### 2. イベントストア

```rust
/// インメモリのイベントストア。検査と追記を、1 つの `Mutex` の中で 1 回に行う（楽観的排他）。
pub struct InMemoryEventStore<E> {
    state: Mutex<State<E>>,
}

impl<E: Clone> Default for InMemoryEventStore<E> {
    fn default() -> Self {
        Self::new()
    }
}

impl<E: Clone> InMemoryEventStore<E> {
    pub fn new() -> Self {
        InMemoryEventStore { state: Mutex::new(State { streams: HashMap::new(), commands: HashSet::new() }) }
    }

    /// ストリームの版（イベント数）とイベント列。なければ (0, 空)
    pub fn load(&self, stream: StreamId) -> (usize, Vec<E>) {
        let s = self.state.lock().unwrap();
        let events = s.streams.get(&stream).cloned().unwrap_or_default();
        (events.len(), events)
    }

    /// commandId が処理済（追記に成功したことがある）か。判断の前に確かめて、再送を二重に判断しない
    pub fn processed(&self, command_id: &CommandId) -> bool {
        self.state.lock().unwrap().commands.contains(command_id)
    }

    /// 期待する版が合うときだけ追記する。commandId が記録済なら何も書かない。成功したときだけ commandId を記録する
    pub fn append(
        &self,
        command_id: &CommandId,
        stream: StreamId,
        expected: usize,
        mut events: Vec<E>,
    ) -> Result<(), StoreError> {
        let mut s = self.state.lock().unwrap();
        if s.commands.contains(command_id) {
            return Err(StoreError::DuplicateCommand(command_id.clone()));
        }
        let target = s.streams.entry(stream).or_default();
        match append_if_version(target, expected, &mut events) {
            Ok(()) => {
                s.commands.insert(command_id.clone());
                Ok(())
            }
            Err(AppendError::VersionConflict { expected, actual }) => {
                Err(StoreError::VersionConflict { expected, actual })
            }
        }
    }
}
```

検査（`commands` の確認、版の照合）と追記を、**1 つの `Mutex` の中で 1 回に**行います。照合と追記の間に、ほかの書き手が入れません。commandId は、追記に成功したときだけ記録します。

### 3. CommandHandler と、競合の再試行

```rust
/// 処理済なら `Duplicate`。版の競合のときだけ、上限まで最初から読み直して再試行する。
fn retrying(
    &self,
    command_id: CommandId,
    order_id: u64,
    prepare: impl Fn(OrderState, usize) -> Result<OrderCommand, AppError>,
) -> Result<(), AppError> {
    let stream = StreamId(order_id);
    let mut attempt = 0;
    loop {
        // 処理済の commandId は判断し直さない（INV-14）。追記の側でも検査しているので、すれ違っても二重にはならない
        if self.store.processed(&command_id) {
            return Err(AppError::Duplicate(command_id));
        }
        let (version, events) = self.store.load(stream);
        if let Some(hook) = &self.after_load {
            hook(attempt);
        }
        let state = events.iter().fold(OrderState::Initial, |s, e| evolve(s, *e));
        let changes = events.iter().filter(|e| matches!(e, OrderEvent::DeliveryDateChanged { .. })).count();
        let command = prepare(state, changes)?;
        let new_events = decide(state, command).map_err(AppError::OrderRejected)?;
        match self.store.append(&command_id, stream, version, new_events) {
            Ok(()) => return Ok(()),
            Err(StoreError::DuplicateCommand(id)) => return Err(AppError::Duplicate(id)),
            Err(StoreError::VersionConflict { expected, actual }) => {
                if attempt >= self.max_retries {
                    return Err(AppError::Conflict { expected, actual });
                }
                attempt += 1;
            }
        }
    }
}
```

処理済の commandId は、判断し直しません（INV-14）。版が合わなかったときだけ、最初から読み直して、上限（3 回）まで再試行します。

別の書き手が、読んだ直後に割り込む場面を、テストで作ります。

```rust
/// 読んだ直後に、別の書き手が同じストリームへ追記する。1 回目の追記は版が合わず、読み直して通る
#[test]
fn a_conflict_is_retried_from_a_fresh_read() {
    let mut h = CommandHandler::new();
    h.place_order(cid("c0"), place(1, 100)).unwrap();
    h.place_order(cid("other"), place(2, 100)).unwrap();
    let interloper = Arc::new(Mutex::new(Some(())));
    let store = h.store();
    let hook: Hook = Box::new(move |_attempt| {
        if interloper.lock().unwrap().take().is_some() {
            // 別の書き手が、受注 1 に変更を 1 回書き込む（1 回目の読みを古くする）
            let (v, _) = store.load(StreamId(1));
            let ev = OrderEvent::DeliveryDateChanged { order_id: 1, new_date: 150, new_ship_date: 149 };
            store.append(&cid("interloper"), StreamId(1), v, vec![ev]).unwrap();
        }
    });
    h.after_load = Some(hook);
    let r = h.change_delivery_date(cid("c1"), 1, 160, true, 1);
    assert_eq!(r, Ok(()), "読み直して、再試行で通る");
    assert_eq!(versions(&h, 1), 3, "受付 1 + 別の書き手 1 + 自分 1");
}
```

1 回目の追記は版が合わず、2 回目の試行で通ります。受付 1 つ、別の書き手の変更 1 つ、自分の変更 1 つで、版は 3 です。

### 4. 変更回数の上限（Red → Green）

```rust
/// 届け日変更。足りるか（`stock_enough`）は、呼び出し側が持ち込む（INV-11。在庫のストリームは、この版にはない）。
/// 現在日（A-30）と回数の上限（A-35）は、`decide` の外のここで検査する。
pub fn change_delivery_date(
    &self,
    command_id: CommandId,
    order_id: u64,
    new_date: i64,
    stock_enough: bool,
    today: i64,
) -> Result<(), AppError> {
    self.retrying(command_id, order_id, |state, changes| {
        if matches!(state, OrderState::Placed(_)) {
            if changes >= MAX_DELIVERY_CHANGES {
                return Err(AppError::ChangeLimitReached { order_id, limit: MAX_DELIVERY_CHANGES });
            }
            if let Some(ship_date) = new_date.checked_sub(1) {
                if ship_date < today {
                    return Err(AppError::ShipDateInPast { order_id, ship_date, today });
                }
            }
        }
        Ok(OrderCommand::ChangeDeliveryDate { order_id, new_date, stock_enough })
    })
}
```

```rust
#[test]
fn the_fourth_change_of_the_delivery_date_is_refused() {
    let h = CommandHandler::new();
    h.place_order(cid("c0"), place(1, 100)).unwrap();
    for (i, date) in [101, 102, 103].into_iter().enumerate() {
        let r = h.change_delivery_date(cid(&format!("c{}", i + 1)), 1, date, true, 1);
        assert_eq!(r, Ok(()), "{} 回目は通る", i + 1);
    }
    let r = h.change_delivery_date(cid("c4"), 1, 104, true, 1);
    assert_eq!(r, Err(AppError::ChangeLimitReached { order_id: 1, limit: 3 }));
    assert_eq!(versions(&h, 1), 4, "拒んだので、書いていない");
}
```

3 回目までは通り、4 回目は `ChangeLimitReached` で拒まれ、何も書かれません。上限の検査を外すと（`if false && …`）、テストは落ちます。

```text
test handler::tests::the_fourth_change_of_the_delivery_date_is_refused ... FAILED
  left: Ok(())
 right: Err(ChangeLimitReached { order_id: 1, limit: 3 })
test result: FAILED. 6 passed; 1 failed; 0 ignored; 0 measured; 0 filtered out; finished in 0.00s
```

### 5. 同時の書き手を、loom で調べる

第 8 章の loom で、**同じ版（0）から読んだ 2 つの書き手**が追記する場面を調べます。

```rust
/// 版を照合して追記する。照合と追記は、1 回のロックの中（`append_if_version` は Verus が証明した関数）
fn versioned_append(log: &Mutex<Vec<u32>>, expected: usize, event: u32) -> bool {
    let mut events = log.lock().unwrap();
    append_if_version(&mut events, expected, &mut vec![event]).is_ok()
}
```

```rust
/// 2 つの書き手が、どちらも「版 0」を読んでから追記する。成功するのは 1 つだけ
#[test]
fn two_writers_from_the_same_version_succeed_only_once() {
    loom::model(|| {
        let log = Arc::new(Mutex::new(Vec::<u32>::new()));
        let wins = Arc::new(AtomicUsize::new(0));
        let handles: Vec<_> = (0..2u32)
            .map(|id| {
                let (l, w) = (log.clone(), wins.clone());
                thread::spawn(move || {
                    if versioned_append(&l, 0, id) {
                        w.fetch_add(1, Ordering::SeqCst);
                    }
                })
            })
            .collect();
        for h in handles {
            h.join().unwrap();
        }
        assert_eq!(wins.load(Ordering::SeqCst), 1, "成功は 1 つだけ");
        assert_eq!(log.lock().unwrap().len(), 1, "イベントは 1 つだけ");
    });
}
```

どの切り替え順でも、成功するのは 1 つだけです。照合なしの追記（Red）は、2 つとも成功し、loom が見つけます。

```rust
/// 版を照合しない追記（Red）。同じ版から読んだ 2 つの書き手が、どちらも成功してしまう
#[test]
#[should_panic(expected = "double append")]
fn two_writers_without_a_version_check_both_succeed() {
    loom::model(|| {
        let log = Arc::new(Mutex::new(Vec::<u32>::new()));
        let wins = Arc::new(AtomicUsize::new(0));
        let handles: Vec<_> = (0..2u32)
            .map(|id| {
                let (l, w) = (log.clone(), wins.clone());
                thread::spawn(move || {
                    l.lock().unwrap().push(id);
                    w.fetch_add(1, Ordering::SeqCst);
                })
            })
            .collect();
        for h in handles {
            h.join().unwrap();
        }
        assert!(wins.load(Ordering::SeqCst) <= 1, "double append");
    });
}
```

```text
running 2 tests
test store_race::two_writers_without_a_version_check_both_succeed - should panic ... ok
test store_race::two_writers_from_the_same_version_succeed_only_once ... ok
test result: ok. 2 passed; 0 failed; 0 ignored; 0 measured; 5 filtered out; finished in 0.01s
```

> loom が調べるのは、`append_if_version`（Verus が証明した関数）を **loom の `Mutex`** で包んだ形です。`InMemoryEventStore` が使う `std::sync::Mutex` ではありません。**Verus の証明は 1 回の追記の中**を、**loom は 2 つの書き手の組み合わせ**を調べ、役割が違います。

### 予想の答え合わせ

1. **できます**。「成功 ⇔ いまの版 = 期待する版」「成功なら足したもの」「失敗なら変わらない」の 3 行で書けます
2. 同じ版からの 2 つの追記は、**1 つだけが成功**し、もう 1 つは版の競合になります。照合をなくすと、loom は「2 つとも成功する順序」を見つけます
3. 回数は、**履歴を数えないと分からない**からです。`decide` は現在の状態だけを見ます
4. `Duplicate` で拒まれ、何も書かれません（INV-14）。判断の前の確認と、追記の側の確認の両方があるので、すれ違っても二重になりません
5. 3 回まで読み直して、それでも競合なら、`Conflict` を返します。呼び出し側が判断します

## 規則で言うと

| 約束 | 守る手段 | 保証すること | 保証しないこと |
| :-- | :-- | :-- | :-- |
| 版の照合（INV-10 に対応する、書き込みの側の守り） | `append_if_version`（Verus） | 版が合うときだけ追記する。失敗なら変えない | `std::sync::Mutex` の下の `InMemoryEventStore` 全体。複数のストリーム |
| 同時の書き手 | loom | 同じ版から読んだ 2 つの書き手の、成功は 1 つ | 3 つ以上の書き手。本番のコードそのもの |
| INV-14 再送 | `processed` と `DuplicateCommand` | 処理済の commandId は、追記されない（テスト） | TLC による再送のモデル（Scala 版の `Resend_*` は、Rust 版では動かしていない） |
| A-35 上限 3 回 | `CommandHandler`（テスト） | 4 回目の変更は拒まれる | 上限が TLC のモデルと同じ値であること（モデルは 3 と 1 の構成がある） |

## 練習問題

1. `append_if_version` の事後条件から、「失敗なら変わらない」の行を消すと、Verus は何と言いますか。実装は変えずに、確かめてください
2. `retrying` の `max_retries` を 0 にすると、`a_conflict_is_retried_from_a_fresh_read` は、どう変わりますか。予想してから実行してください
3. `InMemoryEventStore::append` で、commandId の記録を、追記が**成功する前**に行うように書き換えると、何が壊れますか。テストを 1 本書いて、確かめてください
4. 在庫のストリームを足すと、版の照合は、どう変わりますか。Scala 版の `Append` の型（複数のストリーム）と比べて、答えてください

## まとめ

- 楽観的排他は、書く一瞬だけ版を照合します。判断のもとが古ければ、何も書かず、読み直します
- 版の照合は、Verus で証明できます（ジェネリックなので、どんなイベントにも効きます）。2 つの書き手の組み合わせは、loom で調べます
- 変更回数の上限は、履歴を数える `CommandHandler` が持ちます。`decide` は、現在の状態だけを見ます
- この章の写しは、受注の 1 ストリームだけです。在庫をまたぐ原子性は、調べていません
