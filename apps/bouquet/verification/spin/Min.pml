/* Bolt 6 ステップ 1 のスパイク：SPIN の動作確認。二重引当の最小形（排他なし）。 */
int available = 1;
int reserved = 0;

proctype Reserve() {
  int seen;
  seen = available;        /* 読む */
  if
  :: seen >= 1 -> available = seen - 1; reserved = reserved + 1  /* 書く */
  :: else -> skip
  fi
}

init { run Reserve(); run Reserve(); (_nr_pr == 1) -> assert(reserved <= 1) }
