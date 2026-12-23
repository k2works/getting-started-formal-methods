---- MODULE BouquetResend ----
\* Bolt 7：コマンドの再送（INV-14）。同じコマンドが何度届いても、1 回だけ処理される。
\* 受注の状態と届け日変更の回数だけを持つ小さなモデル（Bouquet.tla の部分。単品・在庫は扱わない）。
\* Idempotent = TRUE のとき、処理済のコマンド（ledger）の再送は何もしない。
\* MaxChanges = 3 は現在の実装の上限（A-35。2026-12-23 に 1 回から 3 回へ）。1 回は、上限が 1 回だったときの想定（Resend_Guarded）。
\* 1 回のときは、変更の再送が上限に防がれて二重にならなかった。3 回では上限は再送を防げず、commandId の記録（Idempotent）が唯一の守りになる。
EXTENDS Naturals, FiniteSets

CONSTANTS
  Orders,        \* 受注の集合
  MaxChanges,    \* 受注 1 件あたりの届け日変更の上限（A-35）
  Idempotent     \* TRUE：処理済のコマンドの再送は何もしない（commandId の記録）

VARIABLES
  st,            \* st[o] ∈ {"受注済", "出荷済"}
  changes,       \* 届け日を変更した回数
  applied,       \* applied[c]：コマンド c の効果が起きた回数
  ledger,        \* 処理済のコマンド（Event Store の commandId の記録）
  sent           \* 少なくとも 1 回は送られたコマンド（再送できるのはこれだけ）

vars == <<st, changes, applied, ledger, sent>>

Cmds == Orders \X {"ship", "change"}

TypeOK ==
  /\ st \in [Orders -> {"受注済", "出荷済"}]
  /\ changes \in [Orders -> 0..(MaxChanges + 1)]
  /\ applied \in [Cmds -> 0..3]
  /\ ledger \subseteq Cmds
  /\ sent \subseteq Cmds

Init ==
  /\ st = [o \in Orders |-> "受注済"]
  /\ changes = [o \in Orders |-> 0]
  /\ applied = [c \in Cmds |-> 0]
  /\ ledger = {}
  /\ sent = {}

\* article:begin deliver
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
\* article:end deliver

Send(c) == /\ c \notin sent /\ sent' = sent \cup {c} /\ Deliver(c)
Resend(c) == /\ c \in sent /\ UNCHANGED sent /\ Deliver(c)

Next == \E c \in Cmds : Send(c) \/ Resend(c)

Spec == Init /\ [][Next]_vars

\* article:begin applied-once
\* INV-14：どのコマンドの効果も、起きるのは高々 1 回
AppliedAtMostOnce == \A c \in Cmds : applied[c] <= 1
\* article:end applied-once

====
