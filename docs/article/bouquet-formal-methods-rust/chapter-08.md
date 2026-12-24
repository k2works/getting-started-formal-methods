# 第 8 章 SPIN と loom で、同時に動く処理の競合を調べる

第 3 章までの Decider は、「1 回の判断が、割り込まれずに終わる」ことを前提にしていました。実際のシステムでは、判断は「読む → 判断する → 書く」に分かれ、**その間に別の処理が入る**かもしれません。この章では、分かれたときに何が起きるかを、**SPIN**（モデルの検査）と **loom**（Rust のコードの検査）で調べます。

- **INV-10**：同じロットを二重に引き当てない
- **INV-08**：出荷済の受注の届け日は変わらない
- **INV-15**：処理が行き詰まらない（デッドロックしない）

SPIN のモデルは、Scala 版の第 8 章と**同じファイル**（`apps/bouquet/verification/spin/Reserve.pml`）です。この章で新しく書くのは、**同じ競合を Rust のコードで起こして、loom に見つけさせる**部分です。

## この章の地図

```plantuml
@startuml
title この章で並べる 2 つの道具

rectangle "SPIN\n（Reserve.pml）" as S {
  card "モデルを書く\nプロセスの文を、あらゆる順序で試す"
}
rectangle "loom\n（concurrency クレート）" as L {
  card "Rust のコードを書く\nスレッドの切り替えを、あらゆる順序で試す"
}

S --> L : 同じ競合を\n別の言葉で書き直す
@enduml
```

| 概念 | SPIN（モデル） | loom（Rust のコード） |
| :-- | :-- | :-- |
| 排他なしの競合（INV-10） | `-DMODE=0` | `allocate_unlocked` |
| 判断全体を割り込ませない | `-DMODE=1`（`atomic`） | `allocate_locked`（`Mutex`） |
| ロックの順序をそろえる | `-DMODE=2` | `take_both_in_order` |
| ロックを逆順に取る（INV-15） | `-DMODE=3` | `reverse_lock_order_deadlocks` |

前提：第 3 章（Decider）と第 4 章（在庫）を読んでいること。Promela は読めなくても読めるように書きます。

## 準備

SPIN は、Ubuntu のパッケージにも PyPI にもありません。筆者の環境では、ソースを取得して `make` で作りました（`gcc` と `bison` が要ります）。

```bash
curl -sL -o spin.zip https://codeload.github.com/nimble-code/Spin/zip/refs/heads/master
unzip -q spin.zip && cd Spin-master/Src && make
export PATH="$PWD:$PATH"        # spin -V が動けばよい（筆者の版は 6.5.4）
cd ../..
apps/bouquet/verification/run-spin.sh
```

8 行がすべて `OK` で終われば準備完了です。次に、loom のテストを動かします。

```bash
cd apps/bouquet-rust
cargo test -p bouquet-concurrency
```

## 予想する

答えはこの章の最後の「予想の答え合わせ」にあります。

1. 数量 1 のロットを、2 つのスレッドが**排他なしで**引き当てると、loom は見つけますか
2. `Mutex` を使えば安全ですか。読むときと書くときで、`Mutex` を**取り直す**と、どうなりますか
3. Rust は、データ競合を型で防ぎます。この競合は、防がれますか
4. ロックを取る順序が逆のスレッドがいると、loom は何と言いますか。`should_panic` で受けられますか
5. SPIN も loom も「見つからない」と言ったとき、保証されるのはどこまでですか

## 考え方

### 型が防ぐもの、防がないもの

Rust は、複数のスレッドが同じ値を**同期なしで**書き換えるデータ競合を、コンパイルの段階で拒みます。`AtomicUsize` や `Mutex` を使えば、個々の読み書きは安全です。

ただし、約束 INV-10 は、「残りを読む」「足りるか判断する」「引き当てる」という**3 つの操作のつながり**についての約束です。個々の操作が安全でも、つながりが割り込まれれば破れます。型は、この種の競合（check-then-act）を防ぎません。

### loom は何をするか

loom は、`loom::thread`・`loom::sync` の部品を使って書いたコードを、**スレッドの切り替え順のすべて**で実行します（標準ライブラリの `std::thread` ではなく、同じ形の部品に置き換えます）。どれか 1 つの順序で `assert` が破れれば、そのテストは失敗します。SPIN と同じ考えですが、モデルではなく、**Rust のコードそのもの**を調べます。

> loom が調べるのは、**loom の部品で書いた**コードです。本番のコードが `std::sync::Mutex` を使っているなら、同じ形を loom の部品で書き直す必要があります。この章の `concurrency` クレートは、本番のコードではなく、**競合の形を再現した実験用のコード**です。第 4 章の `Stock` を、そのまま調べているわけではありません。

## プログラミング

### 1. 排他なしで、同じロットを 2 回引き当てる（Red）

まず、SPIN の `-DMODE=0` に相当するコードです。残りを**読み**、足りれば**引き当て**ます。それぞれは原子操作ですが、つなぎ目に割り込めます。

```rust
/// 残りが 1 以上なら 1 つ引き当てる。**読む → 判断する → 書く**が、別々の原子操作になっている
fn allocate_unlocked(avail: &AtomicUsize, granted: &AtomicUsize) {
    if avail.load(Ordering::SeqCst) >= 1 {
        avail.fetch_sub(1, Ordering::SeqCst);
        granted.fetch_add(1, Ordering::SeqCst);
    }
}
```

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

2 つのスレッドが、どちらも「残りは 1 以上」と読んでから引き当てる順序があるので、引当が 2 になります。`loom::model` は、その順序を見つけて `double allocation` で止めます。

SPIN の反例（`-DMODE=0`）は、「読んでから書くまでの間に、別の処理が書いた」順序でした。loom は、同じ順序を、Rust のコードで見つけています。

### 2. `Mutex` で判断全体を守る（Green）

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

```rust
#[test]
fn two_threads_with_a_lock_allocate_the_lot_once() {
    loom::model(|| {
        let stock = Arc::new(Mutex::new((1usize, 0usize)));
        let handles: Vec<_> = (0..2)
            .map(|_| {
                let s = stock.clone();
                thread::spawn(move || allocate_locked(&s))
            })
            .collect();
        for h in handles {
            h.join().unwrap();
        }
        let s = stock.lock().unwrap();
        assert_eq!(s.1, 1, "引き当たるのは 1 回だけ");
        assert_eq!(s.0 + s.1, 1, "残りと引当の合計は、ロットの数量のまま");
    });
}
```

`lock()` の間は、ほかのスレッドが同じ値に触れません。判断と書き込みが 1 つにまとまり、SPIN の `atomic`（`-DMODE=1`）と同じ役目を果たします。

### 3. `Mutex` を取り直すと、守れない（Red）

`Mutex` を使えば安全、という理解は不正確です。**どの範囲を 1 回のロックで守るか**が肝心です。

```rust
/// `Mutex` を使っていても、**読む**ときと**書く**ときで取り直すと、間に別のスレッドが入る
fn allocate_with_split_lock(stock: &Mutex<(usize, usize)>) {
    let enough = stock.lock().unwrap().0 >= 1;
    if enough {
        let mut s = stock.lock().unwrap();
        s.0 = s.0.saturating_sub(1); // 0 を割らないだけ。誤りは「引当が 2 になる」ことに現れる
        s.1 += 1;
    }
}
```

```rust
/// 2 つのスレッドが、どちらも「足りる」と見て引き当てる
#[test]
#[should_panic(expected = "double allocation")]
fn a_lock_taken_twice_does_not_protect_the_decision() {
    loom::model(|| {
        let stock = Arc::new(Mutex::new((1usize, 0usize)));
        let handles: Vec<_> = (0..2)
            .map(|_| {
                let s = stock.clone();
                thread::spawn(move || allocate_with_split_lock(&s))
            })
            .collect();
        for h in handles {
            h.join().unwrap();
        }
        assert!(stock.lock().unwrap().1 <= 1, "double allocation");
    });
}
```

読むときと書くときで別々にロックを取るので、間に別のスレッドが入ります。`Mutex` を使っていても、loom は `double allocation` を見つけます。

### 4. ロットが 2 つのとき、ロックの順序をそろえる（Green）

SPIN の `-DMODE=2` に相当します。受注の判断が 2 つのロットを同時に押さえるとき、**取る順序をそろえます**。

```rust
/// ロットが 2 つ。受注の判断は、**ロット 0 → ロット 1 の順**にロックを取る
fn take_both_in_order(l0: &Mutex<usize>, l1: &Mutex<usize>) {
    let mut a = l0.lock().unwrap();
    let mut b = l1.lock().unwrap();
    if *a >= 1 && *b >= 1 {
        *a -= 1;
        *b -= 1;
    }
}
```

```rust
#[test]
fn two_threads_taking_the_locks_in_the_same_order_never_deadlock() {
    loom::model(|| {
        let l0 = Arc::new(Mutex::new(1usize));
        let l1 = Arc::new(Mutex::new(1usize));
        let (a0, a1) = (l0.clone(), l1.clone());
        let t = thread::spawn(move || take_both_in_order(&a0, &a1));
        take_both_in_order(&l0, &l1);
        t.join().unwrap();
        assert_eq!(*l0.lock().unwrap(), 0);
        assert_eq!(*l1.lock().unwrap(), 0);
    });
}
```

### 5. 逆の順序で取ると、行き詰まる（Red）

片方のスレッドが逆の順序で取る場合です（SPIN の `-DMODE=3`）。

```rust
/// 片方のスレッドが、逆の順（ロット 1 → ロット 0）で取る。loom は行き詰まりを `deadlock` として報告する。
/// ガードを持ったまま panic すると、破棄のときに panic が重なってプロセスが異常終了（SIGABRT）する。
/// `should_panic` では受けられないので、`#[ignore]` にして単独で実行し、出力を保存する。
#[test]
#[ignore = "loom の deadlock 報告でプロセスが異常終了する。cargo test -- --ignored reverse で単独実行する"]
fn reverse_lock_order_deadlocks() {
    loom::model(|| {
        let l0 = Arc::new(Mutex::new(1usize));
        let l1 = Arc::new(Mutex::new(1usize));
        let (a0, a1) = (l0.clone(), l1.clone());
        let t = thread::spawn(move || take_both_in_order(&a0, &a1));
        {
            let _b = l1.lock().unwrap();
            let _a = l0.lock().unwrap();
        }
        t.join().unwrap();
    });
}
```

このテストは、普通の `cargo test` では動かしません。loom は行き詰まりを `deadlock` と報告しますが、そのとき、スレッドがロットのガードを持ったまま panic するので、破棄の際に panic が重なり、**プロセスごと異常終了（SIGABRT）**します。`should_panic` では受けられません。単独で動かして、出力を読みます。

```bash
cargo test -p bouquet-concurrency -- --ignored reverse
```

```text
running 1 test
deadlock; threads = [(Id(0), Blocked(Location(None))), (Id(1), Blocked(Location(None)))]
thread caused non-unwinding panic. aborting.
  process didn't exit successfully: target/debug/deps/bouquet_concurrency-xxxx --ignored reverse` (signal: 6, SIGABRT: process abort signal)
```

`deadlock; threads = [...]` の行が、行き詰まりの報告です（2 つのスレッドが、どちらも `Blocked`）。SPIN の反例（`invalid end state`、INV-15）と同じ形の問題を、Rust のコードで見つけました。

### 予想の答え合わせ

通常のテストの結果です（行き詰まりのテストは `ignored`）。

```text
running 5 tests
test race::reverse_lock_order_deadlocks ... ignored, loom の deadlock 報告でプロセスが異常終了する。cargo test -- --ignored reverse で単独実行する
test race::two_threads_without_a_lock_allocate_the_same_lot_twice - should panic ... ok
test race::two_threads_taking_the_locks_in_the_same_order_never_deadlock ... ok
test race::a_lock_taken_twice_does_not_protect_the_decision - should panic ... ok
test race::two_threads_with_a_lock_allocate_the_lot_once ... ok
test result: ok. 4 passed; 0 failed; 1 ignored; 0 measured; 0 filtered out; finished in 0.01s
```

SPIN の 8 構成の結果は、次のとおりです。

```text
OK   排他なし                 期待=fail:total[1] 実際=fail  74 states, stored
OK   原子的                    期待=pass 実際=pass  25 states, stored
OK   ロック順序そろえる  期待=pass 実際=pass  157 states, stored
OK   ロック逆順              期待=fail:invalid end state 実際=fail  95 states, stored
OK   出荷つき排他なし     期待=fail:stA==0 実際=fail  85 states, stored
OK   出荷つき原子的        期待=pass 実際=pass  39 states, stored
OK   出荷つきロック順序そろえる 期待=pass 実際=pass  407 states, stored
OK   出荷つきロック逆順  期待=fail:invalid end state 実際=fail  84 states, stored
```

1. **見つけます**。排他なしの `allocate_unlocked` は、`double allocation` で止まります
2. **`Mutex` だけでは足りません**。判断全体を 1 回のロットで守れば通りますが、読むときと書くときで取り直すと、loom は見つけます
3. **防がれません**。個々の読み書きは安全でも、つながりへの割り込みは、型が見ません
4. loom は `deadlock; threads = [...]` と報告しますが、プロセスが異常終了するので、`should_panic` では受けられません。`#[ignore]` にして単独で動かします
5. 次の節にまとめます

## 見つからないことが、保証すること

| 道具 | 見つからないとき、保証されること | 保証されないこと |
| :-- | :-- | :-- |
| SPIN | モデルの**ロット 2 個・プロセス 2〜3 個**の範囲で、あらゆる順序で約束が守られる | 実装が、モデルと同じ動きをすること。ロットや受注が増えた場合 |
| loom | **loom の部品で書いた**この形のコードが、スレッド 2 つのあらゆる切り替え順で守られる | 本番のコードそのもの。スレッドが増えた場合。loom が扱わない部品（`std` のまま使うもの）の動き |
| Rust の型 | データ競合がない | check-then-act の競合がない（この章で見たとおり） |

実装で「判断全体を割り込ませない」ために、この連載は**楽観的排他**（イベントストアに書くときに、集約の版を確かめる）を選びます（Scala 版の第 9 章。ADR 0008）。ロックではなく、書き込み時の版の照合です。Rust 版のイベントストアは、まだありません（第 9 章で扱う予定で、計画の段階です）。

## 規則で言うと

| 約束 | 守る手段 | この章で調べたこと |
| :-- | :-- | :-- |
| INV-10 二重に引き当てない | 判断全体を 1 回のロックで守る（実装では版の照合） | 排他なし・ロックの取り直しは破れ、1 回のロックなら通る |
| INV-15 行き詰まらない | ロットを取る順序をそろえる | 逆順は `deadlock`（SPIN は `invalid end state`） |
| INV-08 出荷済の届け日は変わらない | 判断全体を割り込ませない | SPIN で、出荷を足すと排他なしは破れ、`atomic` は通る |

## 練習問題

1. `allocate_with_split_lock` の `saturating_sub` を、通常の `-=` に直すと、何が起きますか。loom のテストは、どう変わりますか（**ヒント**：残りが 0 のときの引き算）
2. `take_both_in_order` を、2 つのスレッドとも逆順（ロット 1 → 0）に取るように変えると、行き詰まりますか。理由も答えてください
3. スレッドを 3 つに増やすと、loom の実行時間は変わりますか。自分の環境で測ってください（この連載は、測っていません）
4. SPIN の `-DMODE=2` と、`take_both_in_order` は、同じ約束を調べていますか。違う点を 2 つ挙げてください

## まとめ

- Rust の型は、データ競合を防ぎます。「読む → 判断する → 書く」のつながりへの割り込みは、防ぎません
- loom は、Rust のコードの切り替え順をすべて試し、SPIN が見つけた競合と同じ形を見つけます。見つけるのは、loom の部品で書いた形に限ります
- `Mutex` を使っていても、取り直すと守れません。**判断全体を 1 回のロックで**守ります
- ロットを取る順序をそろえないと、行き詰まります。loom の行き詰まりの報告は、プロセスを異常終了させるので、単独で動かして出力を読みます
- イベントストアの版の照合（楽観的排他）は、この連載では、まだ扱っていません。Rust 版の計画では、第 9 章です
