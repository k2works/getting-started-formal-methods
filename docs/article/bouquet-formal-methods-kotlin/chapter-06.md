# 第 6 章 TLA+ の反例を、Kotlin の約束に写す

届け日の変更は、受注の状態（受付・出荷済）と、在庫（出荷日までに入荷するか）の両方に関わります。人が考えると、漏れがあります。Scala 版は、これを TLA+ のモデルで調べ、TLC が 2 つの反例を見つけました。**この Kotlin 版は、TLA+ のモデルを複製せず、Scala 版と共有します**。この章でやることは、反例の道筋を Kotlin のコマンドの列に**手で写し**、実装が同じ道筋を拒否することを、テストで確かめることです。

| 要求 | 内容 |
| :-- | :-- |
| INV-08 | 出荷済の受注の届け日は、変わらない |
| INV-11 | 届け日を変更するとき、変更後の出荷日に花材が足りる |
| C-01 | 受付 → 出荷 → 届け日変更（INV-08 が破れる道筋） |
| C-02 | 受付 → 足りない日への届け日変更（INV-11 が破れる道筋） |

## この章の地図

| TLA+ のモデル（`Bouquet.tla`） | Kotlin |
| :-- | :-- |
| `PlaceOrder` | `PlaceOrder` → `OrderPlaced` |
| `Ship` | `Ship` → `OrderShipped` |
| `ChangeDate` | `ChangeDeliveryDate` → `DeliveryDateChanged` |
| `CheckState`（受付のときだけ変更できる） | `OrderDecider.decide` の状態の分岐 |
| `CheckStock`（足りるときだけ変更できる） | コマンドの `stockEnough`（判定は殻、結果だけを渡す） |

前提：第 2〜3 章と第 4 章を読んでいること。モデルと TLC の使い方は、Scala 版の第 6 章にあります。

## 準備

TLC は、Scala 版の `apps/bouquet/verification/run-tla.sh` で動かします（この環境には TLC がないので、Scala 版の保存結果を引用します）。Kotlin 側は、次のコマンドです。

```bash
cd apps/bouquet-kotlin
./gradlew :domain-test:test --tests 'bouquet.order.TlaTraceSpec'
```

## 予想する

1. `CheckState` を外したモデルで、TLC は、何手の道筋（初期状態を除く）で INV-08 の破れを見つけますか
2. Kotlin の `decide` は、その道筋の最後のコマンドに、何を返しますか
3. モデルの `CheckStock` は、Kotlin のどこにありますか
4. モデルで通ったことは、Kotlin の実装が正しいことを、意味しますか

## 考え方

### モデルから実装へは、人が写す

TLA+ のモデルから Kotlin のコードは、生成できません。反例が教えてくれるのは、**足りなかった前提**です。それを人が `decide` に書き、その道筋を人がテストに書きます。モデルと実装は、機械では結ばれていません。結んでいるのは、対応表（上の表）と、写したテストです。

### 在庫の判定は、殻に置く

`stockEnough` は、`ChangeDeliveryDate` コマンドが引数で受けます。在庫の判定は在庫側が行い、`OrderDecider` は結果だけを受けます（Scala 版の ADR 0008 と同じ）。受注の `decide` は、在庫を知りません。

## プログラミング

### 1. C-01 の道筋を写す

Scala 版の TLC の出力（`CheckState` を外した場合）は、次のファイルにあります。受付、出荷、変更の 4 つの状態の道筋です。

- [`ch6_c01_no_state_check.txt`](../bouquet-formal-methods/results/ch6_c01_no_state_check.txt)

この道筋を、コマンドの列に写します。

```kotlin
test("C-01 の道筋: 受付 → 出荷 → 届け日変更。変更は拒否され、受注は出荷済のまま") {
    val (state, events) = runCommands(listOf(c, Ship(id), ChangeDeliveryDate(id, later, stockEnough = true)))
    state shouldBe Shipped(orderOf(c))
    events shouldBe listOf(OrderPlaced(orderOf(c)), OrderShipped(id))
}
```

`ChangeDeliveryDate` は拒否され（`AlreadyShipped`）、出たイベントは受付と出荷の 2 つです。`decide` の出荷済の分岐が、`CheckState` に当たります。

### 2. C-02 の道筋を写す

- [`ch6_c02_no_stock_check.txt`](../bouquet-formal-methods/results/ch6_c02_no_stock_check.txt)

```kotlin
test("C-02 の道筋: 受付 → 足りない日への届け日変更。変更は拒否され、受注は受付のまま") {
    val (state, events) = runCommands(listOf(c, ChangeDeliveryDate(id, later, stockEnough = false)))
    state shouldBe Placed(orderOf(c))
    events shouldBe listOf(OrderPlaced(orderOf(c)))
}
```

`stockEnough = false` のコマンドは拒否され、受注は受付のまま、届け日も変わりません。

### 3. モデルが通った結果

検査を戻したモデルは、TLC が通りました（Scala 版の保存結果）。

```text
$ java -cp tla2tools.jar tlc2.TLC -deadlock -workers auto -config Bouquet.cfg Bouquet
（TLC の出力から、起動時の行（Java の設定・ファイルの読み込み・構文の処理・一時ファイルの場所）を省いた）
Finished computing initial states: 1 distinct state generated at 2026-12-22 02:26:38.
Model checking completed. No error has been found.
  Estimates of the probability that TLC did not check all reachable states
  because two distinct states had the same fingerprint:
  calculated (optimistic):  val = 1.6E-10
  based on the actual fingerprints:  val = 6.2E-13
208281 states generated, 15567 distinct states found, 0 states left on queue.
The depth of the complete state graph search is 14.
The average outdegree of the complete state graph is 1 (minimum is 0, the maximum 30 and the 95th percentile is 2).
Finished in 04s at (2026-12-22 02:26:42)
```

**この範囲では**、INV-08・INV-11 は守られています。

## 予想の答え合わせ

| 問い | 答え |
| :-- | :-- |
| 1 | 3 手（受付 → 出荷 → 変更）。初期状態を含めて 4 つの状態。Scala 版の出力のとおり |
| 2 | `AlreadyShipped`（拒否） |
| 3 | `stockEnough` 引数。判定は殻 |
| 4 | 意味しない。モデルは別のもの。写したテストが、同じ道筋を確かめるだけ |

## 規則で言うと

| 保証 | 水準 |
| :-- | :-- |
| モデルの上で、INV-08・11 が守られる | TLC（Scala 版の保存結果。この環境では再実行していない） |
| 反例の道筋を、実装が拒否する | Kotest（手で写した道筋） |
| 実装が、モデルと同じ振る舞いをする | **言えない**。対応表と、写したテストだけ |

モデルで見つけた反例が、実装でも同じ形で起きるとは限りません。たとえば C-02 は、未入荷のロットを引当に持つ反例ですが、Kotlin の `decide` は引当を持たないので、この反例は、「拒否される」という形で現れます。

## 練習問題

1. `decide` の出荷済の分岐を外すと、`TlaTraceSpec` のどのテストが落ちますか。試してください
2. 道筋を 1 手増やして、受付 → 変更 → 出荷 → 変更 とします。何が起きますか
3. モデルの状態のうち、Kotlin の `Order` が持たないものは何ですか

## まとめ

- TLA+ のモデルは、Scala 版と共有する。複製しない
- 反例の道筋は、人が、コマンドの列に写す
- 対応表と写したテストで、モデルと実装を結ぶ。機械では結ばれない
- 保証は、モデルの上と、写した道筋の上。実装全体ではない
