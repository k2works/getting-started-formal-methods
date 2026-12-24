#!/usr/bin/env bash
# TLC で Bouquet.tla を検査する。構成ごとに期待する結果（pass：反例なし、fail：反例あり）と照合する。
# 使い方: apps/bouquet/verification/run-tla.sh [構成名...]（省略時は全構成）
set -u
cd "$(dirname "$0")/tla"
JAR="${TLA2TOOLS_JAR:-../.cache/tla2tools.jar}"
if [ ! -f "$JAR" ]; then
  mkdir -p "$(dirname "$JAR")"
  curl -sL -o "$JAR" https://github.com/tlaplus/tlaplus/releases/latest/download/tla2tools.jar
fi
# 構成名:期待する結果[:モジュール名（省略時は Bouquet）]
# 期待する結果は pass、または fail=性質名[,性質名...]（TLC が最初に出す Error 行に、その性質名がすべて含まれること）
# 実装と同じ MaxChanges = 3（A-35）なのは Bouquet・Bouquet_L・Resend_Loose・Resend_Idem（Resend_Guarded は、上限が 1 回だったときの想定）。反例用・代替案（Alt*、*_No*、*_Unlimited）は、比較しやすく、状態数を増やさないよう MaxChanges = 1 のまま。
CASES="Bouquet:pass Bouquet_L:pass Bouquet_NoStateCheck:fail=ShippedDateFixed Bouquet_NoStockCheck:fail=ReservedEnough \
Bouquet_L_Unlimited:fail=OrderEventuallyShipped,PurchaseEventuallyArrives Bouquet_L_NoFair:fail=OrderEventuallyShipped,PurchaseEventuallyArrives Bouquet_L_NoTickGuard:fail=OrderEventuallyShipped \
Alt3_Cancel_L01:fail=OrderEventuallyShipped Alt3_Closed:pass Alt5_L01:fail=OrderEventuallyShipped Alt5_L02:fail=PurchaseEventuallyArrives Alt5_NoGuard_L01:fail=OrderEventuallyShipped \
Alt9_L01:pass Alt9_L02:pass Alt9_NoRest_L01:fail=OrderEventuallyShipped Alt9_NoRest_L02:fail=PurchaseEventuallyArrives \
Resend_Guarded:pass:BouquetResend Resend_Loose:fail=AppliedAtMostOnce:BouquetResend Resend_Idem:pass:BouquetResend"
[ $# -gt 0 ] && CASES="$(for n in "$@"; do for c in $CASES; do [ "${c%%:*}" = "$n" ] && echo "$c"; done; done)"
status=0
for c in $CASES; do
  IFS=: read -r name expect module <<< "$c"; module="${module:-Bouquet}"
  out="$(java -Dfile.encoding=UTF-8 -cp "$JAR" tlc2.TLC -deadlock -workers auto -config "$name.cfg" "$module" 2>&1)"
  if echo "$out" | grep -q "No error has been found"; then actual=pass
  elif echo "$out" | grep -q "^Error:"; then actual=fail
  else actual=error; fi
  kind="${expect%%=*}"; note=""
  if [ "$actual" = fail ] && [ "$kind" != "$expect" ]; then
    viol="$(echo "$out" | grep -m1 '^Error:')"
    IFS=, read -ra props <<< "${expect#*=}"
    for pr in "${props[@]}"; do case "$viol" in *"$pr"*) ;; *) note="違反が違う: ${viol}" ;; esac; done
  fi
  mark=OK; { [ "$actual" = "$kind" ] && [ -z "$note" ]; } || { mark=NG; status=1; }
  printf '%-4s %-24s 期待=%s 実際=%s  %s\n' "$mark" "$name" "$expect" "$actual${note:+ ($note)}" \
    "$(echo "$out" | grep -E 'distinct states found' | tail -1 | sed 's/ states left.*//')"
done
rm -rf states ./*_TTrace_*
exit $status
