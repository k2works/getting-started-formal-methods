---- MODULE OrderMin ----
\* Bolt 6 ステップ 1 のスパイク：受注 1 件の状態遷移（受注済 → 出荷済）と INV-09。
EXTENDS Naturals, FiniteSets

CONSTANTS Orders          \* 受注の集合

VARIABLES orderState, shipCount   \* 状態と、出荷された回数

vars == <<orderState, shipCount>>

TypeOK ==
  /\ orderState \in [Orders -> {"受注済", "出荷済"}]
  /\ shipCount \in [Orders -> Nat]

Init ==
  /\ orderState = [o \in Orders |-> "受注済"]
  /\ shipCount = [o \in Orders |-> 0]

\* 受注済だけが出荷できる（INV-09）
Ship(o) ==
  /\ orderState[o] = "受注済"
  /\ orderState' = [orderState EXCEPT ![o] = "出荷済"]
  /\ shipCount' = [shipCount EXCEPT ![o] = @ + 1]

Next == \E o \in Orders : Ship(o)

Spec == Init /\ [][Next]_vars /\ WF_vars(Next)

\* INV-09：同じ受注は 2 回出荷されない
ShippedAtMostOnce == \A o \in Orders : shipCount[o] <= 1

\* L-01 の原型（日付なし）：受注済はいずれ出荷済になる
EventuallyShipped == \A o \in Orders : orderState[o] = "受注済" ~> orderState[o] = "出荷済"
====
