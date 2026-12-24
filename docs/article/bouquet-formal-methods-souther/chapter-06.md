# 第 6 章 外の世界は Java：実装を書かない behavior と、境界の外にある比較

現在の日付、保存されている版、処理済みのコマンド。これらは、モデルの中では分かりません。Scala 編は、第 7〜9 章で、Event Sourcing の保存、楽観的排他、再送を、`cats-effect` の `CommandHandler` と TLA+・SPIN で扱いました。

Souther の答えは、はっきりしています。**外の世界は、書かない。Java が実装する**。この章は、その書き方と、**書かないことで何が測れなくなるか**を確かめます。そして、生成されたクラスを、Java から呼びます。

## この章の地図

| 要求 | Scala 編 | この章の Souther |
| :-- | :-- | :-- |
| 楽観的排他（INV-10 の実装側） | `InMemoryEventStore` の期待バージョン | `checkVersion`（保存されている版を、`storedVersion` から受け取る） |
| INV-14 再送で二重に処理されない | commandId の記録（TLA+・例示） | `checkResend`（処理済みかを、`wasProcessed` から受け取る） |
| A-30・A-35 届け日の変更 | `CommandHandler` が現在日と回数を検査 | `checkChange`（現在日を `currentDay` から受け取る。上限は 3 回） |
| INV-13 同じ列から同じ状態 | ScalaCheck | 第 3 章の `replay`。**外に依存しないので、同じ入力は同じ結果** |
| INV-10・15 並行 | SPIN・並行テスト | **対象外**。Souther にスレッドはない。Scala 編を参照 |

前提：第 1〜5 章を読んでいること。

## 準備

```bash
cd getting-started-formal-methods
souther examples $(find apps/bouquet-souther -name '*.sou' | sort) --strict
apps/bouquet-souther/run-java.sh
```

`examples` の結果の、`bouquet.port` の部分と最後の 2 行は、次のとおりです。

```text
bouquet.port                                             measurement: complete
  currentDay               injected      rows 0    pending 0
  storedVersion            injected      rows 0    pending 0
  wasProcessed             injected      rows 0    pending 0
  checkVersion             implemented   rows 4    pending 0
  checkResend              implemented   rows 3    pending 0
  checkChange              implemented   rows 6    pending 0
...
27 behaviors: 24 implemented, 0 unimplemented, 3 injected; 0 rows waiting for a `let`.
adequacy: satisfied
```

`run-java.sh` の出力は、次のとおりです。

```text
changes=0 -> Allowed[]
changes=2 -> Allowed[]
changes=3 -> TooManyChanges[]
changes=5 -> TooManyChanges[]
past ship date -> ShipDateInPast[]
changes=-1 -> Err[error=invariant violated on bouquet.port.Changes]
```

## 予想する

答えはこの章の最後の「予想の答え合わせ」にあります。

1. 現在日に頼る `checkChange` の例を、`with currentDay = ...` なしで書くと、何が起きるでしょう
2. 実装を書かない behavior（`currentDay` など）は、`souther examples` の報告で、何と書かれるでしょう
3. `checkVersion` の `actual == expected` を `actual <= expected` に変えても、`--strict` は通るでしょうか
4. Java から `Changes` に `-1` を渡すと、何が返るでしょう
5. 並行する 2 つの保存が、同じ版を期待したとき、どちらが負けるかを、Souther で示せるでしょうか

## 考え方

### 実装を書かない behavior は、Java が実装する

`let` を書かない behavior は、「外から与えられる」ものです。型（入力と出力）だけを書きます。

```souther
// 外の世界。実装を書かない behavior は、Java が実装する（注入される）
behavior currentDay : () -> Date

data Version = Int
    invariant value >= 0

behavior storedVersion : (id: OrderId) -> Version

data CommandId = Int
    invariant value >= 1

behavior wasProcessed : (id: CommandId) -> Bool
```

`currentDay` は現在日、`storedVersion` は保存されている版、`wasProcessed` は処理済みかを返します。**Souther のモデルは、時計も、保存先も、持ちません**。出力の型（`Version` など）には `invariant` があるので、Java が返す値も、型の検査を通ります。

> これは、Scala 編の「Decider は純粋で、副作用は `CommandHandler` が持つ」と、同じ分け方です。違いは、Souther では、**境界が言語の仕組みとして決まっている**ことです。モデルの中から、外の世界に触る方法は、実装を書かない behavior しかありません。

### `depends on` で、必要なものを名指しする

外の世界を使う behavior は、`depends on` に名前を書きます。その名前が、`let` の**最後の引数**になります。

```souther
// 楽観的排他：期待する版が、保存されている版と同じときだけ、次の版へ進める
data Saved =
    { next: Version
    }
data VersionConflict =
    { expected: Version
    , actual: Version
    }

behavior checkVersion : (id: OrderId, expected: Version) -> Saved | VersionConflict
    constructs Saved, VersionConflict, Version
    depends on storedVersion

let checkVersion (id, expected, storedVersion) = {
    let actual = storedVersion(id)
    guard actual == expected else VersionConflict { expected = expected, actual = actual }
    Saved { next = Version(expected.value + 1) }
}
```

`storedVersion(id)` で保存されている版を読み、期待する版と同じときだけ、次の版（`expected + 1`）を返します。違えば `VersionConflict` です（楽観的排他）。

## プログラミング

### 1. 例では、外の世界を差し替える

`with` を書かずに例を書くと、止まります。

```text
-- EXAMPLE  E1908 ----------------------------port.sou:122:7

122|     | "the shipping day is today"
           ^

`checkChange` depends on `currentDay`, but no fake was supplied for it.
Hint: Add `with currentDay = ...` on the row, or a `fake currentDay` table.
```

E1908：「`currentDay` に頼るのに、代わりの値（fake）がない」と言われます。**モデルは、外の世界の代わりを、例の中で用意する**ことを求めます。1 行だけの代わりは `with`、入力によって答えが変わる代わりは `fake` の表です。

```souther
// INV-14: 処理済みのコマンドが再送されても、判断し直さない
data New
data Duplicate

behavior checkResend : (id: CommandId) -> New | Duplicate
    depends on wasProcessed

let checkResend (id, wasProcessed) = {
    guard wasProcessed(id) else New
    Duplicate
}
```

```souther
fake wasProcessed
    | (CommandId(7)) -> true
    | _              -> false

example checkVersion
    | "the stored version is the expected one"
        : (OrderId(1), Version(2)) with storedVersion = Version(2)
        -> Saved { next = Version(3) }
    | "the first version"
        : (OrderId(1), Version(0)) with storedVersion = Version(0)
        -> Saved { next = Version(1) }
    | "someone saved first"
        : (OrderId(1), Version(2)) with storedVersion = Version(3)
        -> VersionConflict { expected = Version(2), actual = Version(3) }
    | "the stored version is older than expected"
        : (OrderId(1), Version(2)) with storedVersion = Version(1)
        -> VersionConflict { expected = Version(2), actual = Version(1) }

example checkResend
    | "a command seen before"   : (CommandId(7)) -> Duplicate
    | "a new command"           : (CommandId(8)) -> New
    | "the smallest command id" : (CommandId(1)) -> New

example checkChange
    | "a change with room left"
        : (Date("2026-12-26"), Changes(0)) with currentDay = Date("2026-12-24")
        -> Allowed
    | "the last change allowed"
        : (Date("2026-12-26"), Changes(2)) with currentDay = Date("2026-12-24")
        -> Allowed
    | "the shipping day is today"
        : (Date("2026-12-24"), Changes(0)) with currentDay = Date("2026-12-24")
        -> Allowed
    | "the shipping day has passed"
        : (Date("2026-12-23"), Changes(0)) with currentDay = Date("2026-12-24")
        -> ShipDateInPast
    | "the limit is reached"
        : (Date("2026-12-26"), Changes(3)) with currentDay = Date("2026-12-24")
        -> TooManyChanges
    | "past the limit"
        : (Date("2026-12-26"), Changes(5)) with currentDay = Date("2026-12-24")
        -> TooManyChanges
```

`fake wasProcessed` は、「コマンド 7 は処理済み、それ以外は未処理」という表です。`checkResend` の例は、この表を使います。`_` の行は、「どれにも当たらないとき」です。

### 2. 報告は、外の世界を「読めない」と言う

```text
  currentDay               injected      rows 0    pending 0
  storedVersion            injected      rows 0    pending 0
  wasProcessed             injected      rows 0    pending 0
  checkVersion             implemented   rows 3    pending 0
      · stop not resolved: 52:18; whether a run stops in something it works out is not determined: it is none of the operations this compiler tells apart; a run may stop at the call of storedVersion at 52:18; storedVersion has no body in the model to read
      · stop not resolved: 54:43; whether a run stops in expected + 1 is not determined: a condition on the way is not a comparison of whole numbers of the input, so no input is checked against it; a run that gets there stops in expected + 1 where expected is at least 9223372036854775807, and it is not shown that any such run e
  checkResend              implemented   rows 3    pending 0
      · stop not resolved: 67:11; whether a run stops in something it works out is not determined: it is none of the operations this compiler tells apart; a run may stop at the call of wasProcessed at 67:11; wasProcessed has no body in the model to read
  checkChange              implemented   rows 6    pending 0
      · stop not resolved: 88:23; whether a run stops in something it works out is not determined: it is none of the operations this compiler tells apart; a run may stop at the call of currentDay at 88:23; currentDay has no body in the model to read
adequacy: satisfied
```

見るところは 3 つです。

- 実装を書かない behavior は、`injected`、`rows 0` と出ます。例を書く先がありません
- `stop not resolved ... may stop at the call of storedVersion`：**外の呼び出しは、止まるかもしれない**と言います。「`storedVersion` は、モデルの中に本体がない」からです。プラットフォームの失敗（DB が落ちるなど）は、Java が例外を投げて、Souther は通すだけです
- `expected + 1` が止まるかを、「決められない」と言います。`expected` が `Int` の上限（9223372036854775807）のとき、あふれて止まります。**そんな版が実際に来るかは、示されていません**。上限を `invariant` に書けば、この報告は消えます。この連載では、書きませんでした

### 3. 外の値との比較は、境界が測られない

`checkVersion` の比較（`actual == expected`）を、`<=` に変えます。

```text
$ souther examples ... --strict
15 behaviors: 12 implemented, 0 unimplemented, 3 injected; 0 rows waiting for a `let`.
adequacy: satisfied
(終了コード 0)
```

`--strict` が、**通ります**（終了コード 0）。`actual` は外から来た値です。コンパイラは「この比較の境界は、モデルの中の値で決まらない」と見て、`borders 0` と報告します。第 5 章のように、`!` では教えてくれません。

**境界の行は、人が書くしかありません。** 「保存されている版が、期待より古い」の行を足します。

```text
-- EXAMPLE  E1905 ---------------------------port.sou:111:12

111|         -> VersionConflict { expected = Version(2), actual = Version(1) }
                ^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^

This example does not hold.

It is:
    Saved { next = Version(3) }
But it needs to be:
    VersionConflict { actual = Version(1), expected = Version(2) }
Hint: At $ the row states VersionConflict, but the behavior returned Saved.
Hint: the stored version is older than expected
```

今度は、例が落ちます（E1905）。`checkChange` の「出荷日が今日」と「出荷日が過ぎた」の行も、同じ理由で、手で書いた行です。**外の世界に頼る比較は、測定が届かない**ことを、覚えておいてください。

### 4. 生成されたクラスを、Java から呼ぶ

実装を書かない behavior は、**抽象クラス**として生成されます。Java で継承し、`apply` を実装します。

```java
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
```

`bind` が、`depends on` の分を渡して、判定の behavior を作ります。`Changes.__construct` は、`invariant` を検査して、`Result` を返します。

`apps/bouquet-souther/run-java.sh` は、3 つのことをします。`souther compile` で `.class` を作る。`javac` で `Main` をコンパイルする。`java` で動かす。**実行時ライブラリは、`souther` の実行ファイル自体に含まれます**。`souther` の実行ファイルを、クラスパスに置くだけです。Maven は使いません。

> `souther backend` が Maven Central から取る「別の実装先」は、使いませんでした。この環境は Maven Central に届かないためで、試していません。

### 5. 並行は、扱えない

2 つの保存が同じ版を期待したときに、どちらが負けるかは、**保存が原子的であること**に頼ります。`checkVersion` が言えるのは、「読んだ版が期待と違えば、衝突と返す」ことだけです。「読んでから書くまでの間に、他が書かない」は、保存の実装（Java 側）の責任です。Souther には、スレッドも、可変状態も、ありません。デッドロック（INV-15）と二重引当（INV-10）は、**Scala 編の SPIN と TLA+ を参照してください**。

### 予想の答え合わせ

| 予想 | 答え |
| :-- | :-- |
| 1 | E1908。「`currentDay` に頼るのに、fake がない」。`with` を足すか、`fake` の表を書く |
| 2 | `injected`、`rows 0`。例を書く先がない。止まるかどうかは「決められない」 |
| 3 | **通る**（終了コード 0）。外から来た値との比較は、境界が測られない（`borders 0`）。手で書いた行が、変異を見つける |
| 4 | `Err[error=invariant violated on bouquet.port.Changes]`。例外ではなく、`Result` の `Err` |
| 5 | 示せない。スレッドがなく、保存の原子性は Java 側の責任。TLA+・SPIN は Scala 編 |

## 規則で言うと

| 項目 | Souther が保証すること | 保証しないこと |
| :-- | :-- | :-- |
| 外の世界との境界 | 実装を書かない behavior だけが、外に触る。出力の型の `invariant` が、Java の返す値を検査する | Java の実装が正しいこと。例外（プラットフォームの失敗）が起きないこと |
| 楽観的排他の判定 | 期待と保存された版が違えば、`VersionConflict` を返す例 | **読んでから書くまでの間に、他が書かないこと**（並行） |
| 再送の判定 | 処理済みなら、`Duplicate` を返す例 | 処理済みの記録を、保存すること |
| 変更回数の上限 | 3 回までは通り、4 回目は拒む例（`changes < 3` の線に、ON と OUT の行） | 上限の値が業務に合っていること（A-35 は人が決めた） |
| 外の値との比較 | 手で書いた行が通ること | **比較の境界が、測られること**（`borders 0`） |

**Stainless との違い**：Scala 編は、`CommandHandler` と `Decider` を、型と証明で分けました。上限の検査は、**証明の外**にありました。Souther は、**外の世界を言語の仕組みで分け**、外の呼び出しを「止まるかもしれない」と報告します。ただし、外の値との比較は、**Scala 編の `ensuring` にも、Souther の `--strict` にも、届きません**。人が行を書くか、別の手段（テスト・TLA+）に頼ります。

## 練習問題

1. `checkChange` の `shipDate >= currentDay()` を `shipDate > currentDay()` に変えてください。何行が落ちますか
2. `fake wasProcessed` の `_` の行を消して、`souther examples` を実行してください。何が起きますか
3. `Main.java` の `FixedDay` を、`2026-12-27` に変えて、`run-java.sh` を動かしてください。出力は、どう変わりますか

<details>
<summary>ヒント</summary>

1. 「出荷日が今日」の 1 行が落ちます（E1905）。出荷日が今日のときは、変更を許す仕様だからです。この境界は、`--strict` の `!` では出ません。手で書いた行が見つけます
2. 「a new command」の行（コマンド 8）が、E1909 で止まります（「`wasProcessed` に、この入力の答えがない」）。`fake` は、尋ねられた入力すべてに答える必要があります
3. 出荷日（2026-12-26）が過去になるので、変更回数にかかわらず、すべて `ShipDateInPast` になります。最後の `changes=-1` は、`Err` のままです（`invariant` は、現在日と関係がないからです）

</details>

## まとめ

- 外の世界（現在日・保存・処理済みの記録）は、**実装を書かない behavior** にしました。Java が継承して実装します
- 例では、`with` と `fake` で、外の世界を差し替えます。差し替えがないと、E1908 です
- 報告は、外の呼び出しを「止まるかもしれない」と言います。外から来た値との比較は、**境界が測られません**
- 生成されたクラスは、`souther` の実行ファイルだけで、Java から呼べました。`invariant` に反する値は、`Err` で返ります
- 並行（INV-10・15）は、Souther の対象外です。**言えないことを、言わない**のが、この章の結論です

次の第 7 章では、17 の要求 ID を、Stainless・Souther・TLA+/SPIN の 3 つの手段で並べて、**保証されないこと**まで含めた比較報告書を作ります。
