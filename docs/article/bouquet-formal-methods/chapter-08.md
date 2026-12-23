# 第 8 章 SPIN で同時に動く処理の競合を調べる

第 6 章の TLA+ のモデルは、届け日変更を**1 つの動作**として書きました（引当を戻して、引き当て直すまでが 1 ステップ）。実際のシステムでは、これは「読む → 判断する → 書く」に分かれ、**その間に別の処理が入る**かもしれません。

この章では、分かれたときに何が起きるかを、**SPIN** で調べます。SPIN は、複数のプロセスが同時に動く動きを、すべての順序で試すモデル検査器です。

## この章の地図

```plantuml
@startuml
title この章のモデル（3 つのプロセスと、共有する在庫）

rectangle "共有する状態" as S {
  card "avail[]\n（ロットの残り）"
  card "resvA[] / resvB[]\n（受注 A・B の引当）"
  card "stA\n（受注 A の状態）"
}

rectangle "PlaceB\n新規受注 B を受け付ける" as P1
rectangle "ChangeA\n受注 A の届け日を変える" as P2
rectangle "ShipA\n受注 A を出荷する" as P3

P1 --> S : 読む → 書く
P2 --> S : 読む → 書く
P3 --> S : 書く
@enduml
```

| 概念 | Promela のモデル（`Reserve.pml`） |
| :-- | :-- |
| 共有する状態 | `avail`・`resvA`・`resvB`・`stA`・`dateA` |
| プロセス | `PlaceB`（新規受注）、`ChangeA`（届け日変更）、`ShipA`（出荷。`-DSHIP` で足す） |
| 守る約束 | INV-10（二重に引き当てない）、INV-08（出荷済の届け日は変わらない）、INV-15（行き詰まらない） |
| 守り方（`-DMODE`） | 0：排他なし、1：操作全体を `atomic`、2：ロットのロックを同じ順で取る、3：逆順で取る |

前提：第 6 章を読んでいること。Promela を読んだことがなくても読めるように書きます。

> この章の反例には、`S-01`〜`S-03` の番号を付けます。第 6・7 章の `C-01`〜`C-05` は TLC の反例です。検証報告書の `C-06`（実装の `NaiveStore`）は第 9 章の実装の反例、`C-07`（`Resend_Loose`）は第 9 章の TLC の反例です。

## 準備

`spin` をインストールして（Ubuntu なら `apt-get install spin`）、付属のスクリプトを実行します。構成ごとに、期待どおりの結果（通る・反例が出る）かを照合します。反例が出る構成は、SPIN が最初に出す違反の行（`assertion violated (…)` か `invalid end state`）が、期待した破れ方かも照合します。

```bash
apps/bouquet/verification/run-spin.sh
```

8 行がすべて `OK` で終われば準備完了です。

## 予想する

答えはこの章の最後の「予想の答え合わせ」にあります。

1. 新規受注と届け日変更を、**排他なしで**同時に動かすと、どの約束が破られるでしょう
2. そこに**出荷**を足すと、別の約束も破られるでしょうか
3. 各操作を丸ごと `atomic`（途中に割り込まれない）にすると、どうなるでしょう
4. ロットにロックをかけると、通るでしょうか。ロックを取る**順序**が処理ごとに逆だと、どうなるでしょう
5. SPIN が「反例なし」と言ったとき、保証されるのはどこまででしょう

## 考え方

### プロセスと、すべての順序

Promela では、動きを**プロセス**で書きます。SPIN は、プロセスの文を 1 つずつ、**あらゆる順序で**交互に実行して、約束が破られる順序がないかを調べます。約束は、`assert(...)` で書きます。

### 調べる約束

```promela
#define NL 2                      /* ロットの数 */

byte total[NL];                   /* ロットの数量（各 1） */
byte avail[NL];                   /* まだ引き当てられていない数量 */
byte resvA[NL];                   /* 受注 A の引当（出荷後は消費済として残す） */
byte resvB[NL];                   /* 受注 B の引当 */
byte stA = 0;                     /* 受注 A の状態：0 受注済、1 出荷済 */
byte dateA = 1;                   /* 受注 A の届け日 */
bit lockL[NL];                    /* ロットのロック */
bit lockA;                        /* 受注 A のロック */
```

```promela
/* INV-10：ロットの数量は、引当と残りに過不足なく分かれる */
inline conserved() {
  assert(avail[0] + resvA[0] + resvB[0] == total[0]);
  assert(avail[1] + resvA[1] + resvB[1] == total[1])
}
```

`conserved()` は INV-10 です。「ロットの数量は、残りと、2 つの受注の引当に、過不足なく分かれる」ことを、書き込みのたびに確かめます。

### ロックの道具

```promela
inline lock_l(i)   { atomic { !lockL[i] -> lockL[i] = 1 } }
inline unlock_l(i) { lockL[i] = 0 }
inline lock_a()    { atomic { !lockA -> lockA = 1 } }
inline unlock_a()  { lockA = 0 }
```

`lock_l(i)` は、ロット `i` のロックが空くのを待って、取ります。

## プログラミング

### 1. 2 つのプロセスを、排他なしで書く

新規受注（`PlaceB`）は、「残りを読む → 使えるロットを選ぶ → 書く」です。

```promela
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
```

届け日変更（`ChangeA`）は、「受注済か確かめる → 残りを読む → 引当を戻して、引き当て直す」です。

```promela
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
```

2 つとも、`#if MODE` で、守り方を切り替えられるようにしてあります。これを動かすのが、`init` です。

```promela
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
```

### 2. 排他なしで調べる（Red、S-01）

`MODE=0`（排他なし）で実行します。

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

INV-10 を確かめる `assert` が破られました。道筋（反例）を、読みます。

1. `ChangeA` が、ロットの残り（`avail`）を**読みます**（手順 17〜34）
2. そこへ `PlaceB` が割り込んで、残りのロット 1 を引き当てます（手順 35〜49）
3. `ChangeA` が、**さっき読んだ古い値**で `avail` を書き戻します（手順 50）。`PlaceB` が引き当てたロット 1 の分が、残りに戻ってしまいます

ロット 1 は、残りにも、`PlaceB` の引当にも載ります。数量が合わなくなります（INV-10）。「読んでから書くまでの間に、別の処理が書いた」ことが、見落とされました。

### 3. 出荷を足すと、別の約束が破られる（Red、S-02）

`ShipA`（出荷）を足して（`-DSHIP`）、同じく排他なしで実行します。`ShipA` の中身は、`apps/bouquet/verification/spin/Reserve.pml` の `proctype ShipA` です（受注 A が受注済のときだけ、出荷済にします）。

```text
$ spin -DSHIP -DMODE=0 -run Reserve.pml
（SPIN の出力から、検証器の設定の表を省いた）
pan:1: assertion violated (stA==0) (at depth 38)
State-vector 44 byte, depth reached 43, errors: 1
       85 states, stored
       88 transitions (= stored+matched)
$ spin -t -p -DSHIP -DMODE=0 Reserve.pml
（反例の道筋。実行した文を、プロセスごとにまとめた。手順の番号は、SPIN の出力のまま）
手順  1〜13 :init:   最後の実行：150 行 (run PlaceB())
手順 14〜15 PlaceB   最後の実行：55 行 ((k<=(2-1)))
手順 16〜17 :init:   最後の実行：153 行 (run ShipA())
手順 18〜18 ShipA    最後の実行：136 行 ((stA==0))
手順 19〜21 ChangeA  最後の実行：93 行 ((k<=(2-1)))
手順 22〜22 ShipA    最後の実行：136 行 stA = 1
手順 24〜39 ChangeA  最後の実行：33 行 assert((((avail[1]+resvA[1])+resvB[1])==total[1]))
spin: Reserve.pml:100, Error: assertion violated
spin: text of failed assertion: assert((stA==0))
spin: trail ends after 39 steps
```

今度は、`assert(stA == 0)`、つまり INV-08 が破られました。

1. `ChangeA` が「受注済だ」と**確かめます**（手順 19）
2. `ShipA` が割り込んで、受注 A を**出荷済にします**（手順 22）
3. `ChangeA` は、確かめた結果を信じて、届け日を書き換えようとします。そこで、`stA == 0` が破られます

「確かめた」ことと、「書く」ことの間に、状態が変わりました。

### 4. 操作全体を `atomic` にする（Green）

`MODE=1`（各プロセスの操作を丸ごと `atomic`）です。結果は、この章の最後の表（`ch8_run_spin.txt`）の `原子的` の行です。**破られません**。出荷を足した構成も通ります。

これは、第 6 章のモデルが「1 つの動作」としていたことを、**守る必要がある前提**として確かめたことになります。実装で守る方法は、イベントストアに書き込むとき、集約の版（バージョン）を確かめる**楽観的排他**です（ADR 0008、0009。第 9 章で扱います）。

> `atomic` で通ることが示すのは、「**1 回の判断を、割り込みなしで行えば**、約束が守られる」ことです。実装が、それを満たしていることまでは示しません。

### 5. ロットにロックをかける

`MODE=2` は、ロットのロックを、**同じ順序**（ロット 0 → 1）で取ります。結果は、表の `ロック順序そろえる` の行です。**通ります**（出荷つきも）。

### 6. ロックを逆順に取る（Red、S-03）

`MODE=3` は、`ChangeA` だけが、ロットを**逆順**（1 → 0）で取ります。

```text
$ spin -DMODE=3 -run Reserve.pml
（SPIN の出力から、検証器の設定の表を省いた）
pan:1: invalid end state (at depth 16)
State-vector 48 byte, depth reached 65, errors: 1
       95 states, stored
      103 transitions (= stored+matched)
$ spin -t -p -DMODE=3 Reserve.pml
（反例の道筋。実行した文を、プロセスごとにまとめた。手順の番号は、SPIN の出力のまま）
手順  1〜14 :init:   最後の実行：151 行 (run ChangeA())
手順 15〜16 ChangeA  最後の実行：38 行 lockL[1] = 1
手順 17〜17 PlaceB   最後の実行：38 行 lockL[0] = 1
spin: trail ends after 17 steps
```

今度は、約束の `assert` ではなく、`invalid end state`（行き詰まり。INV-15）です。

1. `ChangeA` が、ロット 1 のロックを取ります
2. `PlaceB` が、ロット 0 のロックを取ります
3. `ChangeA` はロット 0 を、`PlaceB` はロット 1 を待ちます。**互いに相手の持つロックを待って、どちらも進みません**

ロックで守れば、二重引当は防げます。ただし、取る順序をそろえないと、行き詰まります。

### 予想の答え合わせ

8 つの構成の結果です。

```text
$ apps/bouquet/verification/run-spin.sh
OK   排他なし                 期待=fail 実際=fail  74 states, stored
OK   原子的                    期待=pass 実際=pass  25 states, stored
OK   ロック順序そろえる  期待=pass 実際=pass  157 states, stored
OK   ロック逆順              期待=fail 実際=fail  95 states, stored
OK   出荷つき排他なし     期待=fail 実際=fail  85 states, stored
OK   出荷つき原子的        期待=pass 実際=pass  39 states, stored
OK   出荷つきロック順序そろえる 期待=pass 実際=pass  407 states, stored
OK   出荷つきロック逆順  期待=fail 実際=fail  84 states, stored
```

| 予想 | 答え |
| :-- | :-- |
| 1 | INV-10 が破られる。読んでから書くまでの間に、別の処理が書く（S-01） |
| 2 | INV-08 も破られる。確かめたあとに出荷される（S-02） |
| 3 | 破られない。出荷を足した構成も通る |
| 4 | 順序をそろえたロックは通る。逆順を混ぜると行き詰まる（S-03） |
| 5 | このモデル（ロット 2・受注 2・プロセス 2〜3）の、すべての順序で、約束が守られること。それ以外は何も言わない |

表の状態数は、`run-spin.sh` と、`spin -run` を直接実行したときで、筆者が測った 8 構成のすべてで同じでした。SPIN は 1 つの流れで探索するので、TLC（第 6 章）と違い、実行のたびには変わりません。ただし、SPIN が見つける反例は、**最短とは限りません**（深さ優先で探索します）。

## 規則で言うと

| 項目 | 保証すること | 保証しないこと |
| :-- | :-- | :-- |
| INV-08・10・15 | モデルの範囲のすべての順序で、約束が守られる（または、破られる順序が 1 つ見つかる） | 範囲の外（ロットや受注が増える。同じ操作を同時に複数動かす。3 つ以上のロック） |
| `atomic` の構成 | 1 回の判断が割り込まれなければ、守られる | 実装が割り込まれないこと（これは、実装の側で守る） |
| ロックの構成 | 順序をそろえれば、守られて、行き詰まらない | 実際のロックの実装。タイムアウトやロックの種類 |

**このモデルが成り立たない場面**：このモデルは、ロットが 2 つ、受注が 2 件、各ロットの数量が 1 の、とても小さい世界です。反例が見つかる（Red）ことには強い意味があります。1 つでも順序があれば、その設計は誤りだからです。反対に、**通る（Green）ことは、範囲の中でしか言えません**。同じ受注の届け日変更を同時に 2 つ動かす場合などは、調べていません。

## 練習問題

1. `init` に `run PlaceB();` をもう 1 行足して、`PlaceB` を 2 つ動かします。`MODE=1`（`atomic`）では、通るでしょうか。予想してから実行してください（実行したら元に戻します）
2. `MODE=2` の `ChangeA` から `lock_a()` と `unlock_a()` を外すと、`SHIP` ありの構成はどうなるでしょう。予想してから実行してください
3. 表では、`atomic` の構成の状態数（25）が、ロックの構成（157）より少ないのはなぜでしょう

<details>
<summary>ヒント</summary>

1. 筆者は測っていません。`atomic` は、プロセスの操作を丸ごと 1 つの動作にします。同じプロセスを 2 つ動かしても、それぞれの操作は、割り込まれません
2. 筆者は測っていません。出荷（`ShipA`）が、受注 A のロックを取っているのは、どの約束を守るためかを考えてください
3. `atomic` は、操作の途中の状態を、他のプロセスから見えなくします。見える途中の状態が少ないほど、調べる状態が減ります。ロックは、取る・放すの各段で、他のプロセスが割り込めます

</details>

## まとめ

- SPIN で、同時に動く処理の競合を調べました
- 排他なしだと、二重引当（INV-10）と、出荷済の届け日の変更（INV-08）が見つかりました
- 操作全体を `atomic` にすると通ります。実装では、楽観的排他で、この前提を守ります
- ロットをロックすると通りますが、取る順序が逆の処理が混ざると、行き詰まります（INV-15）
- 通ることは、範囲の中でしか言えません

次の第 9 章では、ここまでの前提を、Event Sourcing と楽観的排他の実装で、どう守るかを見ます。
