//! 第 8 章：同じロットを同時に引き当てる処理の競合（INV-10）。
//!
//! ドメインの `Stock`（第 4 章）は、1 回の判断が 1 つのスレッドの中で終わる前提で証明した。
//! ここでは、その判断を「読む → 判断する → 書く」に分け、間に別のスレッドが入ると何が起きるかを、
//! loom ですべての切り替え順について調べる。モデルは SPIN の `Reserve.pml` と同じ（ロット 1 個または 2 個）。

#[cfg(test)]
mod race {
    use loom::sync::atomic::{AtomicUsize, Ordering};
    use loom::sync::{Arc, Mutex};
    use loom::thread;

    // article:begin unlocked
    /// 残りが 1 以上なら 1 つ引き当てる。**読む → 判断する → 書く**が、別々の原子操作になっている
    fn allocate_unlocked(avail: &AtomicUsize, granted: &AtomicUsize) {
        if avail.load(Ordering::SeqCst) >= 1 {
            avail.fetch_sub(1, Ordering::SeqCst);
            granted.fetch_add(1, Ordering::SeqCst);
        }
    }
    // article:end unlocked

    // article:begin unlocked_test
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
    // article:end unlocked_test

    // article:begin locked
    /// 残りと引当を 1 つの `Mutex` で守る。判断と書き込みが、ほかのスレッドから分けられない
    fn allocate_locked(stock: &Mutex<(usize, usize)>) {
        let mut s = stock.lock().unwrap();
        if s.0 >= 1 {
            s.0 -= 1;
            s.1 += 1;
        }
    }
    // article:end locked

    // article:begin locked_test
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
    // article:end locked_test


    // article:begin split_lock
    /// `Mutex` を使っていても、**読む**ときと**書く**ときで取り直すと、間に別のスレッドが入る
    fn allocate_with_split_lock(stock: &Mutex<(usize, usize)>) {
        let enough = stock.lock().unwrap().0 >= 1;
        if enough {
            let mut s = stock.lock().unwrap();
            s.0 = s.0.saturating_sub(1); // 0 を割らないだけ。誤りは「引当が 2 になる」ことに現れる
            s.1 += 1;
        }
    }
    // article:end split_lock

    // article:begin split_lock_test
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
    // article:end split_lock_test

    // article:begin ordered
    /// ロットが 2 つ。受注の判断は、**ロット 0 → ロット 1 の順**にロックを取る
    fn take_both_in_order(l0: &Mutex<usize>, l1: &Mutex<usize>) {
        let mut a = l0.lock().unwrap();
        let mut b = l1.lock().unwrap();
        if *a >= 1 && *b >= 1 {
            *a -= 1;
            *b -= 1;
        }
    }
    // article:end ordered

    // article:begin ordered_test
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
    // article:end ordered_test

    // article:begin reverse_test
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
    // article:end reverse_test
}

/// 第 9 章：同じ版から読んだ 2 つの書き手が、同じストリームへ追記する（楽観的排他）。
#[cfg(test)]
mod store_race {
    use bouquet_application::append_if_version;
    use loom::sync::atomic::{AtomicUsize, Ordering};
    use loom::sync::{Arc, Mutex};
    use loom::thread;

    // article:begin versioned
    /// 版を照合して追記する。照合と追記は、1 回のロックの中（`append_if_version` は Verus が証明した関数）
    fn versioned_append(log: &Mutex<Vec<u32>>, expected: usize, event: u32) -> bool {
        let mut events = log.lock().unwrap();
        append_if_version(&mut events, expected, &mut vec![event]).is_ok()
    }
    // article:end versioned

    // article:begin versioned_test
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
    // article:end versioned_test

    // article:begin blind_test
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
    // article:end blind_test
}
