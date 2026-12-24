# 第 1 章 環境と最初のモデル：出荷日は届け日の前日

最初の約束事 INV-02「出荷日は届け日の前日である」を、Souther で書きます。1 つの behavior、2 つの例です。小さな題材で、**例を先に書き、報告を読み、壊して失敗を見て、直して通す**流れを体験します。この章の見せ場は、書いていない境界を**報告が見つけてくれる**ことです。Scala 編では、Stainless が `BigInt` の日数に対して証明しました。Souther は、`Date` の端で計算が止まることを指摘します。

## この章の地図

```plantuml
@startuml
title 第 1 章で作るもの

rectangle "bouquet.ship（ship.sou）" {
  [DeliveryDate\ninvariant: 2000-01-01 以降] as D
  [shipDateOf\nINV-02] as S
  [example 3 行] as E
}
D --> S
S <-- E
@enduml
```

| 概念 | コード |
| :-- | :-- |
| 要求 INV-02（出典 BR-02） | `shipDateOf` と、その `example` |
| 届け日 | `DeliveryDate`（`Date` に下限の `invariant`） |

前提：プログラミングの基本が読めること。Souther と Java は前提にしません。

## 準備

先に次を入れておきます（この章の実行結果は、この版で取りました）。

| 道具 | 版 | 用途 |
| :-- | :-- | :-- |
| JDK | 25（Temurin 25+36） | Souther の実行 |
| Souther | 0.5.1 | コンパイラと `souther examples` |

Souther は、GitHub Release の単一の実行ファイルです。

```bash
curl -L -o souther https://github.com/souther-lang/souther/releases/download/v0.5.1/souther
chmod +x souther
```

リポジトリを複製して、例と十分性の報告を実行します。

```bash
git clone https://github.com/k2works/getting-started-formal-methods.git
cd getting-started-formal-methods
souther examples apps/bouquet-souther/src/main/souther/bouquet/ship.sou --strict
```

期待する結果の最後の 2 行は、次のとおりです。

```text
1 behavior: 1 implemented, 0 unimplemented, 0 injected; 0 rows waiting for a `let`.
adequacy: satisfied
```

> 落とし穴があります。Souther の起動スクリプトは、初回の実行でクラス・データの保存（`~/.cache/souther/<版>.jsa`）を作ります。**`souther --version` や `souther api` のような、コンパイルまで届かないコマンドを最初に実行して保存が作られた環境で、`souther examples` が `IncompatibleLibraryError`（`internal compiler error`）で止まる**ことがありました（実行するディレクトリによって起きたり起きなかったりしました）。そのときは `~/.cache/souther` を消して、`souther examples` からやり直してください。付録 A に詳しく書きます。

## 予想する

手を動かす前に、次を紙に書いてください。答えは、この章の最後の「予想の答え合わせ」にあります。

1. 届け日が 2026-12-25 のとき、出荷日は何日ですか
2. 届け日が 2027-01-01 のとき、出荷日は何日ですか
3. 例だけを書いて、実装（`let`）をまだ書いていないとき、`souther examples` は成功でしょうか、失敗でしょうか
4. 実装の `-1` をうっかり `+1` に書き換えたとします。ビルドは、どの時点で、何を言って止まるでしょう
5. 届け日の型を、ただの `Date` にしたとき、`souther examples` は何かを指摘するでしょうか。指摘するなら、何についてでしょう
6. 届け日に 1999-12-31 を渡すと、どうなるでしょう

## 考え方

### 約束事を、例と構造で言う

BR-02 は「出荷日 = 届け日の前日」です。Souther では、これを**入力と答えの組（例）**で言い、実装は `Date.addDays(-1, …)` という 1 行です。Scala 編は「出荷日の日数 + 1 = 届け日の日数」という**性質**を証明しました。Souther の例は、性質ではなく具体的な組です。そのかわり、**どの入力の区分を例が踏んでいないか**を、コンパイラが一覧します。

### 値の範囲は、型（`data`）に持たせる

Souther の `Date` には端があります。計算が端を越えるとき、その実行は止まります。この「止まりうる」ことを、`souther examples` の `stops` が指摘します。直し方は、**届け日の型に、業務の下限を持たせる**ことです。`invariant` は、値が作られるたびに検査されます。

> 仮定 A-S1：届け日は 2000-01-01 以降である（花束の受注は 2000 年より前にない）。業務の値なので、要件が変わればここを変えます。

### 例を先に書く

TDD と同じく、実装より先に例を書きます。実装がない間、例は「実装待ち」と報告されます。

## プログラミング

### 1. 例を先に書く（Red）

最初は、`Date` をそのまま受け取る形で書きます（この節と次の節のコードは、この時点の形を手で載せています。最終形は 4 で、実装から差し込みます）。

```souther
behavior shipDateOf : (delivery: Date) -> Date

example shipDateOf
    | "the day before delivery" : (Date("2026-12-25")) -> Date("2026-12-24")
    | "across a month end" : (Date("2027-01-01")) -> Date("2026-12-31")
```

実装を書かずに実行すると、次のとおりです。

```text
bouquet.ship                                             measurement: complete
  shipDateOf               injected      rows 2    pending 2
    signature   not applicable (this behavior's output is not a sum)
    partition   not applicable (the rules of this behavior divide no position)
      · divided no way: delivery
    border      not applicable (the rules of this behavior draw no line)
    branch      not applicable (this behavior has no body)
    replacement not applicable (this behavior has no body)

1 behavior: 0 implemented, 0 unimplemented, 1 injected; 2 rows waiting for a `let`.
adequacy: satisfied
```

`injected` は「実装がない behavior」、`pending 2` は「実装を待つ例が 2 行」の意味です。**失敗ではなく、待っている状態として報告されます。** `--strict` も、これでは落ちません。Red を見るには、この行を読みます。

### 2. わざと間違えて、例が落ちるのを見る

実装を、当日（`addDays(0, …)`）にしてみます。

```text
-- EXAMPLE  E1905 -------------------------same_day.sou:8:59

8|     | "the day before delivery" : (Date("2026-12-25")) -> Date("2026-12-24")
                                                             ^^^^^^^^^^^^^^^^^^

This example does not hold.

It is:
    Date("2026-12-25")
But it needs to be:
    Date("2026-12-24")
Hint: the day before delivery

-- EXAMPLE  E1905 -------------------------same_day.sou:9:54
```

`+1`（`addDays(1, …)`）にすると、次のとおりです。

```text
-- EXAMPLE  E1905 ----------------------------plus1.sou:8:59

8|     | "the day before delivery" : (Date("2026-12-25")) -> Date("2026-12-24")
                                                             ^^^^^^^^^^^^^^^^^^

This example does not hold.

It is:
    Date("2026-12-26")
But it needs to be:
    Date("2026-12-24")
Hint: the day before delivery

-- EXAMPLE  E1905 ----------------------------plus1.sou:9:54
```

どちらも、**例が成り立たないことが、コンパイルの失敗（E1905）として止まります**。Scala 編のように反例を探すのではなく、書いた例が答えと食い違うことで気づきます。

### 3. 最小の実装で通し（Green）、報告を読む

実装は、1 行です（この時点の形）。

```souther
let shipDateOf (delivery) = Date.addDays(-1, delivery)
```

報告を読むと、次のとおりです。

```text
bouquet.ship                                             measurement: complete
  shipDateOf               implemented   rows 2    pending 0
    signature   not applicable (this behavior's output is not a sum)
    partition   not applicable (the rules of this behavior divide no position)
      · divided no way: delivery
    border      not applicable (the rules of this behavior draw no line)
    stops       may stop 1   not resolved 0
      · may stop a run: 5:29 — a run with delivery = -365243219162 gets here and stops in delivery - 1; every run that gets here stops in delivery - 1 where delivery is at most -365243219162
          · no data holds `delivery`, whose type is `Date`: introducing a data of `Date` that declares `invariant value >= Date("-999999999-01-02")`, and taking `delivery` as it, keeps every run from taking a number past its type there; a bound one step further out lets in a run that does, and the value to declare is the one the domain has
    branch      not applicable (this body owes no arm)
    decision    rules 1   taken 1
    replacement 2/2

1 behavior: 1 implemented, 0 unimplemented, 0 injected; 0 rows waiting for a `let`.
adequacy: satisfied
```

例は通り、`adequacy: satisfied` です。**それでも `stops` が、1 つ指摘しています。** 届け日が `Date` の下端（`-999999999-01-01`）そのものだと、`delivery - 1` は `Date` が持てる範囲を越え、実行が止まります。そして「`Date` を取る `data` を導入し、`invariant` で下限を宣言すれば、止まる実行を除ける」と、直し方まで言います。**提案された値は、機械が出した最小の境界で、業務の値ではありません。** 業務が持つ値（A-S1 の 2000-01-01）を宣言します。

### 4. 業務の下限を、型に持たせる

```souther
// 仮定 A-S1: 届け日は 2000-01-01 以降（花束の受注は 2000 年より前にない）
data DeliveryDate = Date
    invariant value >= Date("2000-01-01")
```

`shipDateOf` は `DeliveryDate` を受け取ります。シグネチャと実装は、次の形になります。

```souther
// 出荷日（INV-02）: 届け日の前日
behavior shipDateOf : (delivery: DeliveryDate) -> Date
```

```souther
let shipDateOf (delivery) = Date.addDays(-1, delivery.value)
```

例は `DeliveryDate(Date("…"))` で書きます。これで `stops` の指摘は消えます。ところが、別の指摘が出ます。

```text
bouquet.ship                                             measurement: complete
  shipDateOf               implemented   rows 2    pending 0
    signature   not applicable (this behavior's output is not a sum)
    partition   not applicable (the rules of this behavior divide no position)
    border      borders 0   obligations 0/0
    branch      not applicable (this body owes no arm)
    decision    rules 1   taken 1
    replacement 2/2
  declarations   borders 1   obligations 1/2
      · no OFF point is owed at value = 2000-01-01 (invariant DeliveryDate #1): excluded — no value can stand there
      · no OUT point is owed at value = 2000-01-01 (invariant DeliveryDate #1): excluded — no value can stand there
  DeliveryDate
      ! no row is at the ON point value = 2000-01-01 (invariant DeliveryDate #1)

1 behavior: 1 implemented, 0 unimplemented, 0 injected; 0 rows waiting for a `let`.
adequacy: not satisfied
1 gap marked `!`: what a strict build refuses over.
```

`adequacy: not satisfied`。**`invariant` が引いた線（2000-01-01）の上に、例の行がありません。** 線の上は、`>=` を `>` と取り違えると、結果が変わる唯一の入力です。ここに例を足します。

```souther
example shipDateOf
    | "the day before delivery"  : (DeliveryDate(Date("2026-12-25"))) -> Date("2026-12-24")
    | "across a month end"       : (DeliveryDate(Date("2027-01-01"))) -> Date("2026-12-31")
    | "the lowest delivery date" : (DeliveryDate(Date("2000-01-01"))) -> Date("1999-12-31")
```

3 行目が、下限そのものの例です。最終形の報告は、次のとおりです。

```text
bouquet.ship                                             measurement: complete
  shipDateOf               implemented   rows 3    pending 0
    signature   not applicable (this behavior's output is not a sum)
    partition   not applicable (the rules of this behavior divide no position)
    border      borders 0   obligations 0/0
    branch      not applicable (this body owes no arm)
    decision    rules 1   taken 1
    replacement 3/3
  declarations   borders 1   obligations 2/2
      · no OFF point is owed at value = 2000-01-01 (invariant DeliveryDate #1): excluded — no value can stand there
      · no OUT point is owed at value = 2000-01-01 (invariant DeliveryDate #1): excluded — no value can stand there

1 behavior: 1 implemented, 0 unimplemented, 0 injected; 0 rows waiting for a `let`.
adequacy: satisfied
```

`--strict` も通ります（終了コード 0）。

### 5. 範囲外の入力は、境界で拒まれる

`souther run` で、コマンドラインから behavior を動かせます。

```bash
souther run apps/bouquet-souther/src/main/souther/bouquet/ship.sou --behavior shipDateOf --input '"2026-12-25"'
souther run apps/bouquet-souther/src/main/souther/bouquet/ship.sou --behavior shipDateOf --input '"1999-12-31"'
```

```text
"2026-12-24"
input #1 could not be decoded — (root): invariant violated on bouquet.ship.DeliveryDate
```

下限より前の日付は、**`shipDateOf` に届く前に、入力の復号で拒まれます**（`invariant violated on bouquet.ship.DeliveryDate`）。

### 予想の答え合わせ

| 予想 | 答え |
| :-- | :-- |
| 1 | 2026-12-24 |
| 2 | 2026-12-31（月と年をまたぐ） |
| 3 | 失敗ではない。`injected`・`pending 2` と報告され、`adequacy` は `satisfied`。`--strict` も落ちない |
| 4 | **コンパイルの失敗**（E1905「この例は成り立たない」）。例が答えと食い違った行を示す |
| 5 | 指摘する。`stops`：下端（`-999999999-01-01`）の届け日で、`delivery - 1` が止まる。直し方（下限の `invariant`）も添える |
| 6 | 入力の復号で拒まれる（`invariant violated`）。`shipDateOf` は動かない |

## 規則で言うと

| 項目 | Souther が保証すること | 保証しないこと |
| :-- | :-- | :-- |
| 例 | 書いた例が、ビルドのたびに実行され、成り立つこと | 書いていない入力の答え |
| 十分性 | ルールが引いた線（`invariant` の下限など）の上と近くに、例の行があること。無ければ `!` で一覧する | 「ルールが正しい」こと |
| `stops` | 計算が止まりうる入力の範囲を、見つけて報告すること | 止まらないことの**証明**（`not resolved` のときは、分からないと言う） |
| 型 | `DeliveryDate` を作るたびに、下限が検査されること | 下限の値そのものが業務に合っていること（A-S1） |
| 暦 | `Date` の算術（`addDays`）が暦のとおりに動くこと（言語の仕様） | 休業日の前倒しはしない（仮定 A-1） |

**Stainless との違い**：Scala 編は「どんな入力でも、出荷日の日数 + 1 = 届け日の日数」を**証明**しました。Souther は、3 行の例と、**例が踏んでいない線がないこと**を示します。たとえば、`addDays(-1, …)` を `addDays(-2, …)` に変えても、例が 3 行ある限り、ビルドは例で落ちます。しかし、**例の行が少なければ**落ちない間違いもあります。それを先に指摘するのが、十分性の測定です（第 5 章で見ます）。

## 練習問題

1. 実装を `Date.addDays(-2, …)` に変えて、`souther examples` を実行してください。何件の例が落ちますか
2. A-S1 の下限を `2000-01-01` から `2020-01-01` に変えると、何が起きますか。例の行は、どう直しますか
3. `DeliveryDate` の `invariant` を消し、`shipDateOf` の引数を `Date` に戻すと、`stops` の指摘が出ます。その提案値と、A-S1 の値の違いを説明してください

<details>
<summary>ヒント</summary>

1. 3 行とも落ちます（E1905）。コマンドの出力で、落ちた行を確かめてください
2. 下限の `invariant` だけを変えて、例の行の日付を（下限の行も含めて）`2020-01-01` に変えても、答えを変えないと、その行が E1905 で止まります（筆者が確かめました）。下限の行の答えは、新しい下限の前日にします。その後、`--strict` が通るまで、報告を読みます
3. 提案値は、機械が「その値より先に止まる実行がない」と計算した最小の境界です。A-S1 は、業務が持つ値です。業務の値を宣言するのが、Souther の勧める形です

</details>

## まとめ

- 約束事（INV-02）を、**例と型の `invariant`** で書きました。壊すと、例が成り立たないことがコンパイルの失敗になります。Scala 編の「反例」にあたります
- `stops` が、自分の設計の穴（`Date` の端）を、**書いていない境界として**見つけ、`invariant` の宣言という直し方まで言いました。十分性の測定は、`invariant` が引いた線の上の例の行も要求しました
- 保証が及ぶのは、**書いた例と、報告が一覧にした区分まで**です。「どんな入力でも」とは言いません。仮定 A-S1（下限）と A-1（休業日なし）は、業務の確認が要ります

次の第 2 章では、数量や ID を値オブジェクトにし、`invariant` と**構築の経路を閉じる**仕組み（`constructs`）を見ます。Scala 編の第 2 章の `Either` と、何が同じで何が違うかを比べます。
