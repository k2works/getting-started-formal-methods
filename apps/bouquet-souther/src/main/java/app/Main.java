package app;

import bouquet.port.$Behavior;
import bouquet.port.Changes;
import java.time.LocalDate;
import souther.runtime.Result;

// article:begin java-main
public class Main {
    // 現在日は、Java が実装する。Souther のモデルは、時計を持たない
    static final class FixedDay extends $Behavior.CurrentDay {
        private final LocalDate day;

        FixedDay(LocalDate day) {
            this.day = day;
        }

        @Override
        public LocalDate apply() {
            return day;
        }
    }

    // 変更回数を作る。invariant（0 以上）に反すると、Err が返る
    static Changes changes(long n) {
        return ((Result.Ok<Changes, ?>) Changes.__construct(n)).value();
    }

    public static void main(String[] args) {
        var check = $Behavior.CheckChange.bind(new FixedDay(LocalDate.of(2026, 12, 24)));
        var shipDate = LocalDate.of(2026, 12, 26);
        for (long n : new long[] {0, 2, 3, 5}) {
            System.out.println("changes=" + n + " -> " + check.apply(shipDate, changes(n)));
        }
        System.out.println("past ship date -> " + check.apply(LocalDate.of(2026, 12, 23), changes(0)));
        System.out.println("changes=-1 -> " + Changes.__construct(-1));
    }
}
// article:end java-main
