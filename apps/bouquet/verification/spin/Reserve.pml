/*
 * Bolt 6：新規受注（P1）と届け日変更（P2）、出荷（P3）が同じロットを同時に引き当てる状況。
 * INV-10（二重引当なし）、INV-08（出荷済は届け日を変えない）、INV-15（デッドロックなし）を検査する。
 *
 * MODE（spin -DMODE=n）
 *   0  排他なし（反例を見つける）
 *   1  操作全体を atomic にする（Decider の 1 回の判断が原子的であることに相当）
 *   2  受注とロットのロットを、同じ順序（0 → 1）で取る
 *   3  ロットを逆順（1 → 0）で取る P2 を混ぜる（デッドロックの反例）
 * SHIP を定義すると P3（出荷）を足す。
 */
#ifndef MODE
#define MODE 0
#endif

// article:begin globals
#define NL 2                      /* ロットの数 */

byte total[NL];                   /* ロットの数量（各 1） */
byte avail[NL];                   /* まだ引き当てられていない数量 */
byte resvA[NL];                   /* 受注 A の引当（出荷後は消費済として残す） */
byte resvB[NL];                   /* 受注 B の引当 */
byte stA = 0;                     /* 受注 A の状態：0 受注済、1 出荷済 */
byte dateA = 1;                   /* 受注 A の届け日 */
bit lockL[NL];                    /* ロットのロック */
bit lockA;                        /* 受注 A のロック */
// article:end globals

// article:begin conserved
/* INV-10：ロットの数量は、引当と残りに過不足なく分かれる */
inline conserved() {
  assert(avail[0] + resvA[0] + resvB[0] == total[0]);
  assert(avail[1] + resvA[1] + resvB[1] == total[1])
}
// article:end conserved

// article:begin locks
inline lock_l(i)   { atomic { !lockL[i] -> lockL[i] = 1 } }
inline unlock_l(i) { lockL[i] = 0 }
inline lock_a()    { atomic { !lockA -> lockA = 1 } }
inline unlock_a()  { lockA = 0 }
// article:end locks

// article:begin place-b
/* P1：新規受注 B を受け付け、使えるロットを 1 つ引き当てる */
proctype PlaceB() {
  byte s[NL];
  byte k, pick = 255;
#if MODE == 1
  atomic {
#endif
#if MODE >= 2
  lock_l(0); lock_l(1);
#endif
  for (k : 0 .. NL - 1) { s[k] = avail[k] }           /* 読む */
  for (k : 0 .. NL - 1) { if :: pick == 255 && s[k] >= 1 -> pick = k :: else -> skip fi }
  if
  :: pick != 255 ->
       d_step {                                       /* 書く（読んだ値から計算する） */
         avail[pick] = s[pick] - 1;
         resvB[pick] = resvB[pick] + 1;
         conserved()
       }
  :: else -> skip
  fi
#if MODE >= 2
  unlock_l(1); unlock_l(0);
#endif
#if MODE == 1
  }
#endif
}
// article:end place-b

// article:begin change-a
/* P2：受注 A の届け日を変更する。引当を戻して、変更後の出荷日に使えるロットを引き当て直す */
proctype ChangeA() {
  byte s[NL];
  byte k, pick = 255;
#if MODE == 1
  atomic {
#endif
#if MODE >= 2
  lock_a();
#if MODE == 3
  lock_l(1); lock_l(0);                               /* 逆順 */
#else
  lock_l(0); lock_l(1);
#endif
#endif
  if
  :: stA == 0 ->                                      /* 受注済のときだけ（INV-08）：確認 */
       for (k : 0 .. NL - 1) { s[k] = avail[k] }      /* 読む */
       for (k : 0 .. NL - 1) {
         if :: pick == 255 && s[k] + resvA[k] >= 1 -> pick = k :: else -> skip fi
       }
       if
       :: pick != 255 ->
            d_step {                                  /* 書く：引当を付け替え、届け日を更新 */
              assert(stA == 0);                       /* INV-08：出荷済の届け日は変えない */
              for (k : 0 .. NL - 1) {
                avail[k] = s[k] + resvA[k];
                resvA[k] = 0
              }
              avail[pick] = avail[pick] - 1;
              resvA[pick] = 1;
              dateA = 2;
              conserved()
            }
       :: else -> skip
       fi
  :: else -> skip
  fi
#if MODE >= 2
#if MODE == 3
  unlock_l(0); unlock_l(1);
#else
  unlock_l(1); unlock_l(0);
#endif
  unlock_a();
#endif
#if MODE == 1
  }
#endif
}
// article:end change-a

/* P3：受注 A を出荷する */
proctype ShipA() {
#if MODE == 1
  atomic {
#endif
#if MODE >= 2
  lock_a();
#endif
  if :: stA == 0 -> stA = 1 :: else -> skip fi
#if MODE >= 2
  unlock_a();
#endif
#if MODE == 1
  }
#endif
}

// article:begin init-process
init {
  byte k;
  for (k : 0 .. NL - 1) { total[k] = 1; avail[k] = 1 }
  avail[0] = 0; resvA[0] = 1;                         /* 受注 A は最初にロット 0 を引き当てている */
  run PlaceB();
  run ChangeA();
#ifdef SHIP
  run ShipA();
#endif
  (_nr_pr == 1);                                      /* 全プロセスの終了を待つ */
  conserved()
}
// article:end init-process
