# Souther 導入ガイド：業務ルールを例で守り、例の抜けを数える

業務ルールを書く言語 [Souther](https://github.com/souther-lang/souther) を、既存のプロジェクトの**業務ルールの層**に足すための手引きです。先に、はっきり書きます。**Souther は証明器ではありません。** 全入力についての証明も、モデル検査もしません。保証するのは、型の `invariant`（構築時の検査）、`match` の網羅、そして**例（`example`）をビルドのたびに実行し、ルールから導いた境界のうち、どの例も踏んでいないものを一覧する**ことです。

この章の事実は、連載の[Souther 編](../bouquet-formal-methods-souther/index.md)の保存結果から引いています。「4. 最初の 1 時間」の手順は、このガイドのために、JDK 25 と `souther` を新しく取得して実行しました（出力は `results/` に保存してあります）。Souther は 0.x の言語で、**この章は版 0.5.1 の事実です**。版が上がると、変わることがあります。

[導入ガイド（言語別）の入口](index.md)に戻る

## 1. 向く場面・向かない場面

| 向く | 向かない |
| :-- | :-- |
| 業務ルールを、例で読める形に残し、毎回のビルドで、例の抜け（境界の行）を数えたい | 「どんな入力でも」の証明が要る（Souther は証明器ではありません） |
| 結果を裸の和にして、`match` が全ケースを覆わないとコンパイルが通らないようにしたい | スレッド・可変状態・非同期・例外（Souther にありません）。並行・活性は、TLA+・SPIN で調べる |
| 計算が止まる場所（`Date` の端など）を、すぐ指摘してほしい | 外の世界（データベース・外部サービス）。Java から呼ぶか、`depends on` と `fake` で境界を書く |

## 2. 導入前の確認

- **JDK 25 が要ります。** 実行時のライブラリは `souther` の実行ファイルに含まれます。Maven は、連載では使っていません（付録 A 落とし穴 5）
- Souther は、**「業務ルールを例で守る」層**です。ほかの手段（証明・モデル検査）と並べて使います。連載の選び方は、[第 7 章](../bouquet-formal-methods-souther/chapter-07.md)の 3 つの質問です
- 十分性が `satisfied` でも、**「ルールが正しい」とは言えません**。例が足りていることと、ルールが事業の望むものであることは、別です

## 3. 環境構築

| 道具 | 版 | 用途 |
| :-- | :-- | :-- |
| JDK | 25（Temurin 25+36） | Souther の実行 |
| Souther | 0.5.1 | コンパイラと `souther examples` |

どちらも、GitHub Release の直 URL で取れました（API には届かない環境でした）。

```bash
curl -L -o souther https://github.com/souther-lang/souther/releases/download/v0.5.1/souther
chmod +x souther
# JDK 25 は、adoptium/temurin25-binaries の GitHub Release から取得し、JAVA_HOME と PATH を設定する
```

取得した `souther` の SHA-256 は、Release の `SHA256SUMS` と照合します（このガイドの確認でも、一致しました）。

**最初のコマンドは、`souther examples` にします。** `souther --version` のように、コンパイルに届かないコマンドが先にクラス・データの保存（`~/.cache/souther/<版>.jsa`）を作ると、後の `souther examples` が `IncompatibleLibraryError` で止まることがあります（付録 A 落とし穴 3）。そのときは `~/.cache/souther` を消して、`examples` からやり直します。

連載の記録では、behavior は 27 件、例は 118 件（保留 0・不成立 0）、十分性は satisfied でした。

## 4. 最初の 1 時間：出荷日は届け日の前日（INV-02）

1 つのファイル `ship.sou` に、型と、1 つの behavior と、例を書きます。先頭の行は、モジュールの宣言です。

```souther
module bouquet.ship exposing ( DeliveryDate, shipDateOf )
```

届け日の型に、業務の下限を持たせます。`Date` には端があり、計算が端を越えると実行が止まります。`souther examples` の `stops` が、その場所を指摘します。直し方は、型に下限を持たせることです（仮定：届け日は 2000-01-01 以降。業務の値なので、変わりうります）。

```souther
// 仮定 A-S1: 届け日は 2000-01-01 以降（花束の受注は 2000 年より前にない）
data DeliveryDate = Date
    invariant value >= Date("2000-01-01")
```

```souther
// 出荷日（INV-02）: 届け日の前日
behavior shipDateOf : (delivery: DeliveryDate) -> Date
```

```souther
let shipDateOf (delivery) = Date.addDays(-1, delivery.value)
```

```souther
example shipDateOf
    | "the day before delivery"  : (DeliveryDate(Date("2026-12-25"))) -> Date("2026-12-24")
    | "across a month end"       : (DeliveryDate(Date("2027-01-01"))) -> Date("2026-12-31")
    | "the lowest delivery date" : (DeliveryDate(Date("2000-01-01"))) -> Date("1999-12-31")
```

実行します。

```bash
souther examples ship.sou --strict
```

通ります（実測：JDK と `souther` を取得したあと、約 4 秒）。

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

**例だけを書いて、実装（`let`）を消すと、失敗ではなく「実装待ち」と報告されます**（`injected`、`pending 3`）。`--strict` でも、これは落ちません。Red を見るには、この行を読みます（実測の末尾です）。

```text
bouquet.ship                                             measurement: complete
  shipDateOf               injected      rows 3    pending 3
    signature   not applicable (this behavior's output is not a sum)
    partition   not applicable (the rules of this behavior divide no position)
    border      borders 0   obligations 0/0
    branch      not applicable (this behavior has no body)
    replacement not applicable (this behavior has no body)
  declarations   borders 1   obligations 2/2
      · no OFF point is owed at value = 2000-01-01 (invariant DeliveryDate #1): excluded — no value can stand there
      · no OUT point is owed at value = 2000-01-01 (invariant DeliveryDate #1): excluded — no value can stand there

1 behavior: 0 implemented, 0 unimplemented, 1 injected; 3 rows waiting for a `let`.
adequacy: satisfied
```

実装の `addDays(-1, …)` を `addDays(1, …)` に書き換えると、**例が成り立たないことが、コンパイルの失敗（E1905）として止まります**（実測。終了コードは 1。先頭の部分です）。

```text
-- EXAMPLE  E1905 ---------------------------plus1.sou:20:74

20|     | "the day before delivery"  : (DeliveryDate(Date("2026-12-25"))) -> Date("2026-12-24")
                                                                             ^^^^^^^^^^^^^^^^^^

This example does not hold.

It is:
    Date("2026-12-26")
But it needs to be:
    Date("2026-12-24")
Hint: the day before delivery

-- EXAMPLE  E1905 ---------------------------plus1.sou:21:74

21|     | "across a month end"       : (DeliveryDate(Date("2027-01-01"))) -> Date("2026-12-31")
                                                                             ^^^^^^^^^^^^^^^^^^

This example does not hold.

It is:
    Date("2027-01-02")
```

`-1` に戻すと通ります。**この往復が、導入の最初の成果**です。

## 5. 段階的な導入

| 段 | 道具 | 何が分かるか | 次へ進む目安 |
| :-- | :-- | :-- | :-- |
| 1 | `data` の `invariant` | あらゆる構築で、値の条件を検査する。確実な違反は E2010、破れうるなら警告 E2011 | 操作の結果を型で書きたくなった |
| 2 | 裸の和と `match` | 業務の結果を型にし、`match` が全ケースを覆わないとコンパイルが通らない | 具体的な入出力を、例で固めたくなった |
| 3 | `example` と十分性の測定 | 例を毎回実行し、境界の行の抜け（`!`）を一覧する | 例が境界を踏んでいるか、変異で確かめたくなった |
| 4 | `--strict`・変異 | 抜けが残るとビルドを止める。`>=` を `>` に変えても通り抜ける例を見つける | 外の世界を書きたくなった |
| 5 | `depends on`・`fake`・Java | 外の世界を `fake` で置き換えて例にし、Java から生成クラスを呼ぶ | — |

## 6. 既存コードへの入れ方

- **業務ルールの層から。** 連載では、`product`・`order`・`stock`・`purchase`・`port` の `.sou` に分け、`souther examples` は複数のファイルを 1 度に渡します
- **値の条件は、型（`invariant`）に。** 例の義務が減ります。例は、`invariant` の境界を踏む行を足していきます
- **報告を読む。** 十分性の報告は、`stops`（計算が止まる場所）・`border`（境界の行）・`partition`（同値分割）・`replacement`（変異）を言います。**分からないときは、`undetermined`・`not resolved` と言います**。コンパイラの限界を、モデルの事実として報告しません
- **読めないモデルは、書き方を変える。** 2 つのフィールドと入力を結ぶ比較や、3 つの `fold` を 1 式にすると、`adequacy: undetermined` になりました。比較ごとに behavior を分けると、読めました（連載の第 4・5 章）
- **外から来た値との比較は、境界が測られない。** `borders 0` なので、`==` を `<=` に変えても `--strict` は通ります。人が行を書きます（第 6 章）
- **Java から呼ぶ。** `souther compile` → `javac` → `java`。実行時ライブラリが `souther` の実行ファイルに含まれるので、その実行ファイルをクラスパスに置きます（`apps/bouquet-souther/run-java.sh`）

## 7. CI への載せ方

- `souther examples <ファイル群> --strict` を、ビルドに入れます。`!` が残ると失敗します
- `souther examples --format json` の出力から、版・十分性・behavior と例の件数を記録し、記録ファイルと突き合わせます（連載の `article:verify-log`）。JDK は、`actions/setup-java` の `temurin` / `25` で入れます
- 書式は `souther fmt --check` で見ます。**`souther fmt -w` は、長い例の行を複数行に組み直します**。例を機械的に書き換えるときは、`fmt` を先にかけます（付録 A 落とし穴 7）
- 比較編は、Souther を採点の対象にしていません（証明を与えないため）。CI の時間の比較は、ありません

## 8. 落とし穴

| 落とし穴 | 対処 |
| :-- | :-- |
| JDK 25 が要る | GitHub Release から取る（付録 A 落とし穴 1） |
| `souther` を、API ではなく直 URL で取る | `SHA256SUMS` と照合する（落とし穴 2） |
| 最初のコマンドが `examples` でないと、`IncompatibleLibraryError` | `~/.cache/souther` を消して、`examples` からやり直す（落とし穴 3） |
| `--strict` を付けないと、`!` が残っても通る | ビルドでは `--strict`（落とし穴 4） |
| 標準エラーに `Picked up JAVA_TOOL_OPTIONS` が出る | 無害。出力を保存するときは取り除く（落とし穴 6） |

## 9. 保証されないこと

連載の比較報告書（[第 7 章](../bouquet-formal-methods-souther/chapter-07.md)）は、17 件の要求 ID を、Scala 編の結果と並べて書いています。

- **構築時に検査・網羅と例で確認**：INV-01〜06・08・09・11〜14 など。**例の範囲です。あらゆる入力での判定ではありません**
- **例で支える**：INV-07（総量の保存）。型の `invariant` が、`fold` の途中の状態で破れ、型では言えませんでした
- **対象外**：INV-10・15・L-01・02。Souther にスレッドも時間もありません。Scala 編の TLA+・SPIN を参照します

つまり、**「十分性が satisfied」は、「ルールが正しい」ではありません**。

## 10. 導入チェックリスト

- [ ] JDK 25 と `souther` を取得し、`SHA256SUMS` と照合した
- [ ] 最初のコマンドを `souther examples` にした
- [ ] 1 つの behavior に、例と `invariant` を書き、壊して例が落ちる（E1905）ことを確かめた
- [ ] ビルドで `--strict` を付けた
- [ ] `stops`・`border` の報告を読み、境界の行を足した
- [ ] `undetermined` になるモデルを、書き方を変えて読めるようにした
- [ ] 並行・時間の要求を、Souther の外（TLA+・SPIN）に決めた
- [ ] 要求 ID ごとに、「保証されないこと」を書いた

## 連載の対応章

[序](../bouquet-formal-methods-souther/chapter-00.md)（保証の地図）・[第 1 章](../bouquet-formal-methods-souther/chapter-01.md)（環境と最初のモデル）・[第 2〜3 章](../bouquet-formal-methods-souther/chapter-02.md)（値と invariant・状態遷移）・[第 4〜5 章](../bouquet-formal-methods-souther/chapter-04.md)（在庫・発注と変異）・[第 6 章](../bouquet-formal-methods-souther/chapter-06.md)（外の世界は Java）・[第 7 章](../bouquet-formal-methods-souther/chapter-07.md)（比較報告書）・[付録 A](../bouquet-formal-methods-souther/appendix-a.md)（落とし穴）
