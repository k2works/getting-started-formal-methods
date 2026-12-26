# Scala 導入ガイド：Stainless で、純粋なドメイン層を証明する

既存の Scala のプロジェクトに、形式手法を足すための手引きです。Scala は、4 言語のうち、**純粋な関数について「どんな入力でも」成り立つことを証明できる**言語です（Stainless）。その代わり、導入の最初の壁は、証明器と Scala の版が 1 つに決まることです。

この章の事実は、連載の[Scala 編](../bouquet-formal-methods/index.md)の保存結果から引いています。**この章のために、Stainless を実行し直してはいません**（出力は、連載が保存したものの引用です）。

[導入ガイド（言語別）の入口](index.md)に戻る

## 1. 向く場面・向かない場面

| 向く | 向かない |
| :-- | :-- |
| 純粋な関数でできたドメイン層（値オブジェクト、状態遷移の `decide`・`evolve`、在庫の不変条件）に、強い保証を足したい | 入出力・データベース・並行処理そのもの（Stainless の対象外。TLA+・SPIN・テストで調べる） |
| 「この関数は、どんな入力でも、この性質を守る」と言いたい | `java.time` や ScalaTest など、Stainless が読めないコード（証明の外に置く） |
| 反例を、具体的な値で受け取りたい | 重い証明（大きな `holds` を 1 つにまとめると、終わらないことがあります） |

## 2. 導入前の確認

最初に、**Scala の版**を確かめます。これが、いちばん大きな制約です。

- Stainless 0.11.5 が受け付ける Scala は、LARA 版の `3.11.0-RC1-bin-20261213-84c455a-NIGHTLY` だけでした。一般に配られている Scala 3.6.4 などでは、動きません（[付録 A 落とし穴 1](../bouquet-formal-methods/appendix-a.md)、[ADR 0001](../../adr/bouquet/0001-scala-and-stainless-versions.md)）
- したがって、**既存のプロジェクト全体を、その Scala に上げる必要はありません**。連載では、証明する `domain` モジュールだけをその版にし、それ以外（`3.6.4`）は別にしています。ビルドの構成は、`apps/bouquet/build.sbt` にあります
- Scala の基本構文と sbt が読めれば足ります。Stainless の知識は要りません

## 3. 環境構築

連載で動いた版です。

| 道具 | 版 | 用途 |
| :-- | :-- | :-- |
| JDK | 21 | sbt と Stainless |
| sbt | 1.13.2（`project/build.properties` が決める） | ビルド |
| z3 | 4.8.12 | Stainless のソルバ |
| Node.js | 26 以上 | Stainless の配布物の取得（`npx gulp stainless:setup`） |

```bash
npm ci
npx gulp stainless:setup
cd apps/bouquet
sbt domain/compile domainTest/test
```

`domain/compile` の中で、Stainless が走ります。連載の記録では、検証条件は 428 件で、Valid が 428 件、テストは 97 件でした。

## 4. 最初の 1 時間：出荷日は届け日の前日（INV-02）

1 つの関数、1 行の性質から始めます。**性質を先に書き、壊して失敗を見て、直して通す**順です（[第 1 章](../bouquet-formal-methods/chapter-01.md)）。

日付は `BigInt` の日数で表します（Stainless が `java.time` を扱えないためです）。

```scala
/** ドメインの日付。1970-01-01 からの日数で表す（Stainless が java.time を扱えないため）。 */
final case class Day(value: BigInt)

/** 届け日：得意先が花束を受け取る日 */
final case class DeliveryDate(day: Day)

/** 出荷日：花束を結束して出荷する日 */
final case class ShipDate(day: Day)
```

事後条件（`ensuring`）に性質を書きます。

```scala
/** 届け日から出荷日を求める。
  *
  * INV-02（出典 BR-02）: 出荷日は届け日の前日である。
  */
def shipDate(delivery: DeliveryDate): ShipDate = {
  ShipDate(Day(delivery.day.value - 1))
}.ensuring(res => res.day.value + 1 == delivery.day.value)
```

実装の `- 1` を `+ 1` に書き換えて `sbt domain/compile` を実行すると、ビルドが止まり、反例が出ます（連載が保存した出力）。

```text
-- Error: domain/src/main/scala/bouquet/order/Shipping.scala:23:6 
23 |  def shipDate(delivery: DeliveryDate): ShipDate = {
   |      ^
   |      VC 'postcondition' @ 23:7: INVALID
   |      Found counter-example:
   |        delivery: DeliveryDate -> DeliveryDate(Day(BigInt("0")))
```

`- 1` に戻すと通ります。**この小さな往復が、導入の最初の成果**です。自分のプロジェクトでは、関数 1 つと、1 行の事後条件を選んでください。

## 5. 段階的な導入

| 段 | 道具 | 何が分かるか | 次へ進む目安 |
| :-- | :-- | :-- | :-- |
| 1 | 型・`require`・`Either` | 作れない値を作らない | 値の中の条件は書き終えた。操作の前後の性質を言いたくなった |
| 2 | ScalaCheck（ScalaTest と組み合わせ） | 乱数の入力で、性質を確かめる | 稀な入力を見逃さないと言いたくなった |
| 3 | Stainless | 純粋な関数の性質を、**全入力で証明** | 状態遷移・並行の設計を調べたくなった |
| 4 | TLA+（TLC）・SPIN | 設計を状態遷移として、モデルの範囲で全状態を調べる | — |

Stainless は、いきなり全体に入れず、**1 つのモジュールの 1 つの関数**から入れます。

## 6. 既存コードへの入れ方

- **証明するコードを、別モジュールに切り出す。** 純粋な関数だけの `domain` を、Stainless のプラグインを有効にして、専用の Scala でコンパイルします。副作用の殻（`application`）は、`domain` に依存させ、`domain` は殻を知らないようにします
- **テストは、別モジュールに置く。** Stainless のプラグインは、テストのコード（ScalaTest・`java.time`）まで読もうとして失敗します。プラグインを有効にしない `domainTest` に置き、`domain` と同じ Scala でコンパイルし、`-experimental` を付けます（`domain` が出す定義に `@experimental` が付くためです）
- **暦や IO は、証明の外へ。** 日付は日数にして `domain` に入れ、暦との対応は `domainTest` で性質テストにします。**証明が保証するのは、日数の上の話まで**です
- **標準ライブラリは、Stainless の版を使う。** `Either`・`List` は `stainless.lang.Either`・`stainless.collection.List` を使い、境界で変換します（[ADR 0002](../../adr/bouquet/0002-value-objects-and-either-in-stainless.md)）
- **汎用の `trait` は、避ける。** `Decider` を汎用の trait にすると、`evolve` の事前条件と両立しませんでした。具象の `object` にしています（[ADR 0003](../../adr/bouquet/0003-decider-shape-in-stainless.md)）
- **大きな証明は、補題に分ける。** 予定在庫の漸化式を、補題を呼ばずに 1 つの事後条件にまとめると、600 秒で打ち切りになりました（連載の[第 4 章](../bouquet-formal-methods/chapter-04.md)）。補題に分けて終わらせます
- **証明しないものは、決めて書く。** 期限の昇順（FEFO）を前提にする案は、5 分以上応答せず打ち切りました。順序は証明せず、ScalaCheck で確かめる、と決めています（[ADR 0004](../../adr/bouquet/0004-lot-inventory-in-stainless.md)）

## 7. CI への載せ方

- Stainless は、`sbt domain/compile` の一部として走ります。失敗すると、テストの前にビルドが止まります
- 連載の CI（GitHub Actions）の時間です（[比較編 第 6 章](../bouquet-formal-methods-compare/chapter-06.md)。成功 8 回の中央値。セットアップを含み、範囲は言語ごとに違います）。Scala は、Stainless の証明とテストを含みます。TLA+・SPIN は別のジョブです

| 言語 | CI の秒数（成功 8 回の中央値） | 範囲 | 点 |
| :-- | ---: | :-- | ---: |
| Scala | 135 | 118〜157 | 5.00 |
| Kotlin | 229 | 183〜281 | 4.24 |
| Rust | 181 | 135〜192 | 4.58 |

- 件数（検証条件・テスト）を記録ファイルに残し、ログと突き合わせると、「証明が一部だけ走った」を見逃しません（連載の `article:verify-log`）

## 8. 落とし穴

| 落とし穴 | 対処 |
| :-- | :-- |
| Scala と Stainless の版が 1 つに決まる | 証明するモジュールだけ専用の版にする（上の 2・6） |
| Maven Central が 429 を返す（筆者の環境） | ミラーを指定する（[付録 A 落とし穴 2](../bouquet-formal-methods/appendix-a.md)） |
| 日本語のテスト名が `???` になる | `LC_ALL=C.UTF-8` を付ける |
| 2 コアの CI で、テストが止まる（筆者の環境） | [付録 A 落とし穴 6](../bouquet-formal-methods/appendix-a.md) |

## 9. 保証されないこと

連載の検証報告書（[第 10 章](../bouquet-formal-methods/chapter-10.md)）は、17 件の要求 ID を、次の強さで書いています。

- **証明済み**：INV-01〜07、INV-09、INV-12（純粋な関数についての証明。**日数モデルと `BigInt` の上の話**です。`BigInt` には桁あふれがないので、桁あふれは検査の対象外です）
- **モデル検査で保証**：INV-08・10・11・15、L-01・02。TLA+・SPIN のモデルの範囲です。**L-01・02 は、公平性などの前提のもとでの保証**です
- **テストで確認**：INV-13・14。**証明はありません**。データベースを含めた保証もありません

つまり、**「Stainless が通った」は、「システムが正しい」ではありません**。各行に、保証されないことを書いてください。

## 10. 導入チェックリスト

- [ ] 証明するコードを、副作用のない 1 つのモジュールに切り出した
- [ ] そのモジュールの Scala の版と、Stainless の版が合っている
- [ ] テストを、Stainless を有効にしない別モジュールに置いた
- [ ] 1 つの関数に、1 行の事後条件を書き、壊して失敗する（反例が出る）ことを確かめた
- [ ] 暦・IO・並行を、証明の外に置き、別の手段（性質テスト・TLA+・SPIN）を決めた
- [ ] CI で、検証条件の件数とテストの件数を記録し、突き合わせている
- [ ] 要求 ID ごとに、「保証されないこと」を書いた

## 連載の対応章

[序](../bouquet-formal-methods/chapter-00.md)（保証の地図）・[第 1 章](../bouquet-formal-methods/chapter-01.md)（最初の証明）・[第 2 章](../bouquet-formal-methods/chapter-02.md)（値オブジェクト）・[第 3 章](../bouquet-formal-methods/chapter-03.md)（Decider）・[第 4 章](../bouquet-formal-methods/chapter-04.md)（在庫）・[第 6〜8 章](../bouquet-formal-methods/chapter-06.md)（TLA+・SPIN）・[第 10 章](../bouquet-formal-methods/chapter-10.md)（検証報告書）・[付録 A](../bouquet-formal-methods/appendix-a.md)（落とし穴）
