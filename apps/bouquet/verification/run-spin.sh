#!/usr/bin/env bash
# SPIN で spin/Reserve.pml を検査する。構成ごとに期待する結果（pass：違反なし、fail：違反あり）と照合する。
# 使い方: apps/bouquet/verification/run-spin.sh
set -u
cd "$(dirname "$0")/spin"
# 構成名|定義|期待する結果[:破れ方]（fail のとき、SPIN が最初に出す違反の行に含まれるべき文字列）
CASES=(
  "排他なし|-DMODE=0|fail:total[1]"
  "原子的|-DMODE=1|pass"
  "ロック順序そろえる|-DMODE=2|pass"
  "ロック逆順|-DMODE=3|fail:invalid end state"
  "出荷つき排他なし|-DSHIP -DMODE=0|fail:stA==0"
  "出荷つき原子的|-DSHIP -DMODE=1|pass"
  "出荷つきロック順序そろえる|-DSHIP -DMODE=2|pass"
  "出荷つきロック逆順|-DSHIP -DMODE=3|fail:invalid end state"
)
status=0
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
for c in "${CASES[@]}"; do
  IFS='|' read -r name defs expect <<< "$c"
  cp Reserve.pml "$tmp/"
  out="$(cd "$tmp" && spin $defs -run Reserve.pml 2>&1)"
  if echo "$out" | grep -q "errors: 0"; then actual=pass
  elif echo "$out" | grep -qE "errors: [1-9]"; then actual=fail
  else actual=error; fi
  # 期待が fail:<文字列> のとき、違反の行（pan:1: で始まる最初の行）に文字列が含まれることも確かめる
  want="${expect#fail:}"; kind="${expect%%:*}"; note=""
  if [ "$actual" = fail ] && [ "$want" != "$expect" ]; then
    viol="$(echo "$out" | grep -m1 '^pan:1:')"
    case "$viol" in *"$want"*) ;; *) note="違反が違う: ${viol:-なし}" ;; esac
  fi
  mark=OK; { [ "$actual" = "$kind" ] && [ -z "$note" ]; } || { mark=NG; status=1; }
  printf '%-4s %-28s 期待=%s 実際=%s  %s\n' "$mark" "$name" "$expect" "$actual${note:+ ($note)}" \
    "$(echo "$out" | grep -E 'states, stored' | head -1 | sed 's/^ *//')"
done
exit $status
