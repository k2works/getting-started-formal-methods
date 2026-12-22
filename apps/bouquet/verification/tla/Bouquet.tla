---- MODULE Bouquet ----
\* Bolt 6：受注 → 出荷、発注 → 入荷、届け日変更のモデル。INV-08・09・10・11、L-01・L-02。
\* 単品は 1 種に簡略化している（未検証範囲。docs/design/bouquet/verification_models.md）。
\* 未確定事項 3・5・9 の選択肢は、AllowCancel・AcceptShort・Split のフラグで切り替えて比べる。
EXTENDS Naturals

CONSTANTS
  Orders,        \* 受注の集合
  Lots,          \* ロット（= 発注）の集合。ロット 1 つに発注 1 つが対応する
  MaxDay,        \* 日数（1..MaxDay）
  Need,          \* Need[o]：受注 o が必要とする単品の数量
  Total,         \* Total[l]：ロット l の数量
  Expect,        \* Expect[l]：ロット l の入荷予定日（0 は最初から在庫）
  CheckState,    \* TRUE：届け日変更は受注済だけ（INV-08）。Red 用に FALSE にできる
  CheckStock,    \* TRUE：変更後の出荷日に足りる場合だけ確定（INV-11）
  GuardTick,     \* TRUE：出荷日が来た受注済がある間は日を進めない（A-33）
  Unlimited,     \* TRUE：届け日変更の回数に上限がない
  MaxChanges,    \* 受注 1 件あたりの届け日変更の上限（Unlimited が FALSE のとき。A-35）
  AllowCancel,   \* TRUE：受注済の受注を取り消せる（未確定事項 3）
  AcceptShort,   \* TRUE：在庫が足りなくても受け付け、後から補う（未確定事項 5）
  Split          \* TRUE：入荷を 2 回に分ける（未確定事項 9）

VARIABLES
  st,            \* st[o] ∈ {"未受付", "受注済", "出荷済", "取消済"}
  dd,            \* dd[o]：届け日（未受付は 0）
  alloc,         \* alloc[o][l]：受注 o がロット l から引き当てた数量
  avail,         \* avail[l]：まだ引き当てられていない数量（入荷予定を含む）
  po,            \* po[l] ∈ {"発注済", "一部入荷", "入荷済"}
  arrived,       \* arrived[l]：実際に入荷した数量
  today,         \* 現在日
  shipCount,     \* 出荷された回数
  changes        \* 届け日を変更した回数（Unlimited のときは数えない）

vars == <<st, dd, alloc, avail, po, arrived, today, shipCount, changes>>

RECURSIVE SumOver(_, _)
SumOver(f, S) == IF S = {} THEN 0
                 ELSE LET x == CHOOSE x \in S : TRUE IN f[x] + SumOver(f, S \ {x})
Sum(f) == SumOver(f, DOMAIN f)

\* ロット l から出荷済の受注が使った数量
ShippedUse(l) == Sum([x \in Orders |-> IF st[x] = "出荷済" THEN alloc[x][l] ELSE 0])

TypeOK ==
  /\ st \in [Orders -> {"未受付", "受注済", "出荷済", "取消済"}]
  /\ dd \in [Orders -> 0..(MaxDay + 1)]
  /\ alloc \in [Orders -> [Lots -> 0..2]]
  /\ avail \in [Lots -> 0..2]
  /\ po \in [Lots -> {"発注済", "一部入荷", "入荷済"}]
  /\ arrived \in [Lots -> 0..2]
  /\ today \in 1..MaxDay
  /\ shipCount \in [Orders -> 0..2]
  /\ changes \in [Orders -> 0..MaxChanges]

Init ==
  /\ st = [o \in Orders |-> "未受付"]
  /\ dd = [o \in Orders |-> 0]
  /\ alloc = [o \in Orders |-> [l \in Lots |-> 0]]
  /\ avail = Total
  /\ po = [l \in Lots |-> IF Expect[l] = 0 THEN "入荷済" ELSE "発注済"]
  /\ arrived = [l \in Lots |-> IF Expect[l] = 0 THEN Total[l] ELSE 0]
  /\ today = 1
  /\ shipCount = [o \in Orders |-> 0]
  /\ changes = [o \in Orders |-> 0]

\* article:begin alloc
\* 出荷日 d-1 に使えるロットから、必要数量を引き当てる方法（予定在庫を含む）。
\* AcceptShort のときは必要数量に満たなくても受け付ける。
Alloc(o, d, av) ==
  { a \in [Lots -> 0..Need[o]] :
      /\ IF AcceptShort THEN Sum(a) <= Need[o] ELSE Sum(a) = Need[o]
      /\ \A l \in Lots : a[l] <= av[l] /\ (a[l] > 0 => Expect[l] <= d - 1) }
\* article:end alloc

PlaceOrder(o) ==
  /\ st[o] = "未受付"
  /\ \E d \in 2..(MaxDay + 1) : \E a \in Alloc(o, d, avail) :
       /\ d - 1 >= today
       /\ st' = [st EXCEPT ![o] = "受注済"]
       /\ dd' = [dd EXCEPT ![o] = d]
       /\ alloc' = [alloc EXCEPT ![o] = a]
       /\ avail' = [l \in Lots |-> avail[l] - a[l]]
  /\ UNCHANGED <<po, arrived, today, shipCount, changes>>

\* 受け付けた後に足りない分を補う（AcceptShort のとき）
Cover(o) ==
  /\ AcceptShort
  /\ st[o] = "受注済"
  /\ Sum(alloc[o]) < Need[o]
  /\ \E a \in [Lots -> 0..Need[o]] :
       /\ Sum(a) > 0
       /\ Sum(a) + Sum(alloc[o]) <= Need[o]
       /\ \A l \in Lots : a[l] <= avail[l] /\ (a[l] > 0 => Expect[l] <= dd[o] - 1)
       /\ alloc' = [alloc EXCEPT ![o] = [l \in Lots |-> alloc[o][l] + a[l]]]
       /\ avail' = [l \in Lots |-> avail[l] - a[l]]
  /\ UNCHANGED <<st, dd, po, arrived, today, shipCount, changes>>

\* article:begin change-date
\* 届け日変更：引当を戻して、変更後の出荷日で引き当て直す（TLA+ では 1 ステップ）
ChangeDate(o) ==
  /\ IF CheckState THEN st[o] = "受注済" ELSE st[o] \in {"受注済", "出荷済"}
  /\ \E d \in 2..(MaxDay + 1) :
       /\ d - 1 >= today                       \* A-30
       /\ d # dd[o]
       /\ (Unlimited \/ changes[o] < MaxChanges)
       /\ IF CheckStock
          THEN \E a \in Alloc(o, d, [l \in Lots |-> avail[l] + alloc[o][l]]) :
                 /\ alloc' = [alloc EXCEPT ![o] = a]
                 /\ avail' = [l \in Lots |-> avail[l] + alloc[o][l] - a[l]]
          ELSE /\ alloc' = alloc
               /\ avail' = avail
       /\ dd' = [dd EXCEPT ![o] = d]
  /\ changes' = IF Unlimited THEN changes ELSE [changes EXCEPT ![o] = @ + 1]
  /\ UNCHANGED <<st, po, arrived, today, shipCount>>
\* article:end change-date

\* 取消（AllowCancel のとき）：引当を戻す
Cancel(o) ==
  /\ AllowCancel
  /\ st[o] = "受注済"
  /\ st' = [st EXCEPT ![o] = "取消済"]
  /\ avail' = [l \in Lots |-> avail[l] + alloc[o][l]]
  /\ alloc' = [alloc EXCEPT ![o] = [l \in Lots |-> 0]]
  /\ UNCHANGED <<dd, po, arrived, today, shipCount, changes>>

\* article:begin ship
Ship(o) ==
  /\ st[o] = "受注済"
  /\ today = dd[o] - 1
  /\ Sum(alloc[o]) = Need[o]
  /\ \A l \in Lots : alloc[o][l] <= arrived[l] - ShippedUse(l)
  /\ st' = [st EXCEPT ![o] = "出荷済"]
  /\ shipCount' = [shipCount EXCEPT ![o] = @ + 1]
  /\ UNCHANGED <<dd, alloc, avail, po, arrived, today, changes>>
\* article:end ship

Arrive(l) ==
  /\ po[l] = "発注済"
  /\ today >= Expect[l]
  /\ IF Split /\ Total[l] > 1
     THEN /\ po' = [po EXCEPT ![l] = "一部入荷"]
          /\ arrived' = [arrived EXCEPT ![l] = 1]
     ELSE /\ po' = [po EXCEPT ![l] = "入荷済"]
          /\ arrived' = [arrived EXCEPT ![l] = Total[l]]
  /\ UNCHANGED <<st, dd, alloc, avail, today, shipCount, changes>>

ArriveRest(l) ==
  /\ po[l] = "一部入荷"
  /\ po' = [po EXCEPT ![l] = "入荷済"]
  /\ arrived' = [arrived EXCEPT ![l] = Total[l]]
  /\ UNCHANGED <<st, dd, alloc, avail, today, shipCount, changes>>

\* article:begin tick
Tick ==
  /\ today < MaxDay
  /\ GuardTick => ~(\E o \in Orders : st[o] = "受注済" /\ dd[o] - 1 <= today)
  /\ today' = today + 1
  /\ UNCHANGED <<st, dd, alloc, avail, po, arrived, shipCount, changes>>
\* article:end tick

ShipAny       == \E o \in Orders : Ship(o)
ArriveAny     == \E l \in Lots : Arrive(l)
ArriveRestAny == \E l \in Lots : ArriveRest(l)

\* article:begin next
Next ==
  \/ \E o \in Orders : PlaceOrder(o) \/ ChangeDate(o) \/ Cover(o) \/ Cancel(o)
  \/ ShipAny \/ ArriveAny \/ ArriveRestAny \/ Tick
\* article:end next

\* 探索する範囲（cfg の `<-` で CONSTANTS に差し替える）
NeedDef   == [o \in Orders |-> IF o = "o3" THEN 2 ELSE 1]
TotalDef  == [l \in Lots |-> 2]
ExpectDef == [l \in Lots |-> IF l = "l1" THEN 0 ELSE IF l = "l2" THEN 2 ELSE 3]

\* article:begin fairness
Fairness ==
  /\ WF_vars(Tick) /\ WF_vars(ShipAny) /\ WF_vars(ArriveAny) /\ WF_vars(ArriveRestAny)
  /\ \A o \in Orders : WF_vars(Cover(o))
\* article:end fairness
\* 残りの入荷が公平でない（仕入先が残りを届けない）場合
FairnessNoRest ==
  /\ WF_vars(Tick) /\ WF_vars(ShipAny) /\ WF_vars(ArriveAny)
  /\ \A o \in Orders : WF_vars(Cover(o))

\* article:begin spec
Spec           == Init /\ [][Next]_vars /\ Fairness
SpecNoFair     == Init /\ [][Next]_vars
SpecNoFairRest == Init /\ [][Next]_vars /\ FairnessNoRest
\* article:end spec

\* ---- 検査する性質 ----
\* INV-09：同じ受注は 2 回出荷されない
ShippedAtMostOnce == \A o \in Orders : shipCount[o] <= 1

\* article:begin shipped-date-fixed
\* INV-08：出荷済の受注の届け日は変わらない（動作の性質）
ShippedDateFixed == [][\A o \in Orders : st[o] = "出荷済" => dd'[o] = dd[o]]_vars
\* article:end shipped-date-fixed

\* INV-10：ロットの数量は、引当（出荷済の消費を含む）と残りに過不足なく分かれ、二重に引き当てない
NoDoubleAllocation ==
  \A l \in Lots :
    /\ avail[l] >= 0
    /\ avail[l] + Sum([o \in Orders |-> alloc[o][l]]) = Total[l]

\* article:begin reserved-enough
\* INV-11：受注済の受注は、現在の届け日の出荷日に使えるロットだけで引き当てている。
\* AcceptShort でないとき、必要数量ちょうどを引き当てている。
ReservedEnough ==
  \A o \in Orders :
    st[o] = "受注済" =>
      /\ (AcceptShort \/ Sum(alloc[o]) = Need[o])
      /\ \A l \in Lots : alloc[o][l] > 0 => Expect[l] <= dd[o] - 1
\* article:end reserved-enough

\* 取り消した受注は出荷されず、引当を持たない（未確定事項 3）
CancelledNeverShipped ==
  \A o \in Orders : st[o] = "取消済" => shipCount[o] = 0 /\ Sum(alloc[o]) = 0

\* 出荷で使った数量は、実際に入荷した数量を超えない（未確定事項 9）
ShippedWithinArrived == \A l \in Lots : ShippedUse(l) <= arrived[l]

\* article:begin order-eventually-shipped
\* L-01：受注済はいずれ出荷済になる
OrderEventuallyShipped == \A o \in Orders : (st[o] = "受注済") ~> (st[o] = "出荷済")
\* article:end order-eventually-shipped
\* L-01'：取消を認める場合は、出荷済か取消済になる
OrderEventuallyClosed == \A o \in Orders : (st[o] = "受注済") ~> (st[o] \in {"出荷済", "取消済"})
\* article:begin purchase-eventually-arrives
\* L-02：発注済はいずれ入荷済になる
PurchaseEventuallyArrives == \A l \in Lots : (po[l] = "発注済") ~> (po[l] = "入荷済")
\* article:end purchase-eventually-arrives
====
