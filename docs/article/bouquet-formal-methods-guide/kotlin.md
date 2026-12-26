# Kotlin 導入ガイド：型と有界検査と性質テストで、証明の代わりをする

既存の Kotlin（JVM）のプロジェクトに、形式手法を足すための手引きです。先に、**Scala より保証が弱い**ことを書いておきます。Kotlin には、Stainless に当たる証明器がありません。この言語で手に入るのは、型、有界モデル検査（bmc4j）、性質テスト（Kotest）、並行の探索（Lincheck）です。TLA+・SPIN は、Scala 編のモデルを共有します。

この章の事実は、連載の[Kotlin 編](../bouquet-formal-methods-kotlin/index.md)の保存結果から引いています。**「4. 最初の 1 時間」の手順は、このガイドのために、新しいプロジェクトに写して実行しました**（出力は `results/` に保存してあります）。

[導入ガイド（言語別）の入口](index.md)に戻る

## 1. 向く場面・向かない場面

| 向く | 向かない |
| :-- | :-- |
| 既存の Kotlin（JVM）に、整数の性質を**全値で**確かめる検査を足したい（bmc4j） | 「どんな長さの入力でも」の証明が要る（ループや履歴の長さには、上限が付きます） |
| 反例を、具体的な値で受け取りたい | 「いつかは起きる」（活性：L-01・02）。**この実装では、言えません** |
| 実装そのものの競合を探したい（Lincheck。ただし探した範囲だけ） | 複数のロットを引き当てる関数の大きな証明（偽の反例が出ることがあります） |

## 2. 導入前の確認

- bmc4j は 0.x です。**版を固定**してください（連載は 0.7.0）。版を上げるときは、件数の記録を取り直します
- bmc4j は、整数の入力を**全値**について調べます。ただし、ループは展開の範囲まで、JDK の部品は代替の実装（モデル）に頼ります
- Kotlin の基本構文と Gradle が読めれば足ります

## 3. 環境構築

連載で動いた版です。

| 道具 | 版 | 用途 |
| :-- | :-- | :-- |
| JDK | 21 | Kotlin と Gradle |
| Gradle | 8.14.4（連載のラッパー）。このガイドの確認では 8.14.9 を使い、同じく動きました | ビルド |
| Kotlin | 2.4.20 | 言語 |
| Kotest | 6.2.5 | 性質テスト |
| bmc4j | 0.7.0（Gradle プラグイン） | 有界モデル検査（検査エンジンは JBMC） |

連載の実装で、テストと証明を実行します。

```bash
cd apps/bouquet-kotlin
./gradlew :domain-test:test :domain-proofs:test
```

連載の記録では、Kotest は 100 件、bmc4j の証明は 17 件（検証 17・反駁 0・不明 0）でした。

## 4. 最初の 1 時間：出荷日は届け日の前日（INV-02）

小さなプロジェクトで、1 つの関数と、1 つの証明を動かします。

`settings.gradle.kts`：

```kotlin
rootProject.name = "kmin"
```

`build.gradle.kts`（`LC_ALL` を付けるのは、日本語の証明名で検査エンジンが落ちるのを避けるためです）：

```kotlin
plugins {
    kotlin("jvm") version "2.4.20"
    id("org.bmc4j") version "0.7.0"
}

kotlin { jvmToolchain(21) }

repositories { mavenCentral() }

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    environment("LC_ALL", "C.UTF-8")
    environment("LANG", "C.UTF-8")
}
```

`src/main/kotlin/bouquet/Shipping.kt`（`package bouquet` を先頭に書きます）。日付は、1970-01-01 からの日数（`Long`）です。`Long` には端があるので、型で「作れない値」を決めておきます。

```kotlin
/** ドメインの日付。1970-01-01 からの日数で表す。`Long` で表せない端（`Long.MIN_VALUE`）は、日として認めない。 */
@JvmInline
value class Day(val value: Long) {
    init {
        require(value >= MIN) { "日数は $MIN 以上でなければなりません" }
    }

    companion object {
        const val MIN: Long = Long.MIN_VALUE + 1
    }
}

/** 届け日：得意先が花束を受け取る日。前日（出荷日）が作れない最小の日は、届け日にできない。 */
@JvmInline
value class DeliveryDate(val day: Day) {
    init {
        require(day.value > Day.MIN) { "出荷日（前日）が作れない日は、届け日にできません" }
    }
}

/** 出荷日：花束を結束して出荷する日 */
@JvmInline
value class ShipDate(val day: Day)
```

`object Shipping { … }` の中に、次の関数を置きます。

```kotlin
/** 届け日から出荷日を求める。INV-02（出典 BR-02）: 出荷日は届け日の前日である。 */
fun shipDate(delivery: DeliveryDate): ShipDate = ShipDate(Day(delivery.day.value - 1))
```

`src/test/kotlin/bouquet/ShipDateProofs.kt`（先頭に `package bouquet` と、`org.bmc4j.Bmc.anyLong`・`org.bmc4j.Bmc.check`・`org.bmc4j.BmcProof`・`org.bmc4j.kotlin.assumeValid` の import を書き、`class ShipDateProofs { … }` の中に置きます）：

```kotlin
/** INV-02: どんな届け日でも、出荷日の日数 + 1 = 届け日の日数。`Day` の `require` が、入力の範囲になる。 */
@BmcProof
fun `INV-02 出荷日は届け日の前日`() {
    val delivery = assumeValid { DeliveryDate(Day(anyLong())) }
    val ship = Shipping.shipDate(delivery)
    check(ship.day.value + 1 == delivery.day.value)
}
```

実行します。

```bash
gradle test
```

通ります（実測：初回は、依存の取得を含めて約 1 分。証明そのものは約 6 秒。再実行では 2 秒ほどでした。秒数は、実行のたびに変わります）。

```text
bmc4j: verifying proofs with JBMC (unwind=auto (cap 16), parallelism=4)
  bmc4j > proving ShipDateProofs.INV-02 出荷日は届け日の前日()
  bmc4j < OK      ShipDateProofs.INV-02 出荷日は届け日の前日() (5.0s)
bmc4j: 1 proofs -> 1 verified, 0 refuted, 0 unknown (5.8s)
```

実装の `- 1` を `+ 1` に書き換えて、もう一度実行します。ビルドは赤になり、証明は反駁されます（実測）。

```text
bmc4j: verifying proofs with JBMC (unwind=auto (cap 16), parallelism=4)
  bmc4j > proving ShipDateProofs.INV-02 出荷日は届け日の前日()
  bmc4j < REFUTED ShipDateProofs.INV-02 出荷日は届け日の前日() (5.1s)
ShipDateProofs > INV-02 出荷日は届け日の前日() FAILED
    org.bmc4j.engine.BmcVerificationError at ShipDateProofs.kt:0
bmc4j: 1 proofs -> 0 verified, 1 refuted, 0 unknown (5.8s)
```

`- 1` に戻すと通ります。**この往復が、導入の最初の成果**です。自分のプロジェクトでは、関数 1 つと、1 行の性質を選んでください。

> 上の出力には、反例の値は出ていません。反例の読み方は、連載の[第 1 章](../bouquet-formal-methods-kotlin/chapter-01.md)にあります（反例は、ツールが選ぶ値で、実行のたびに同じとは限りません）。

## 5. 段階的な導入

| 段 | 道具 | 何が分かるか | 次へ進む目安 |
| :-- | :-- | :-- | :-- |
| 1 | `value class`・`require` | 作れない値を作らない | 操作の前後の性質を言いたくなった |
| 2 | Kotest（性質テスト） | 乱数の入力で性質を確かめる | 全値で確かめたい整数の性質が出てきた |
| 3 | bmc4j（有界検査） | 整数は**全値**、ループ・履歴は**範囲まで** | 並行や設計の漏れを調べたくなった |
| 4 | Lincheck | 実装の、スレッドの交錯を探す（探した範囲だけ） | モデルの全状態を調べたくなった |
| 5 | TLA+・SPIN | 設計を、モデルの範囲で全状態調べる（Scala 編のモデルを共有） | — |

## 6. 既存コードへの入れ方

- **証明は、別モジュールに置く。** bmc4j は、テストのソース全体から証明を探します。Kotest のテストと同じ場所にあると、走査と実行が重くなります（連載は `domain-proofs` に分けています）。上の最初の 1 時間は、証明だけなので、1 つのモジュールで動かしました
- **入力の範囲は、型（`require`）で決める。** `assumeValid { DeliveryDate(Day(anyLong())) }` のように書くと、`require` が、証明の入力の範囲になります
- **端の穴は、検査が見つける。** 連載では、最初に書いた `Day` の設計に、`Long.MIN_VALUE` の穴があることを、bmc4j が見つけました。型で「作れない値」を決めて、塞ぎます（[第 1 章](../bouquet-formal-methods-kotlin/chapter-01.md)）
- **暦は、証明の外へ。** `java.time.LocalDate` を検査エンジンで扱えるかは、連載では確かめていません。日数にして `domain` に入れ、暦との対応は Kotest で確かめます
- **証明の限界を、数字で書く。** 連載で測った限界です。ロットの引当・解放・消費の証明は**ロット 1 つまで**（複数ロットは偽の反例）、購入単位は **1〜16** まで、受注の履歴は **3 手まで**（4 手は 200 秒で UNKNOWN）でした。自分のプロジェクトでも、通る範囲と、通らない範囲を、記録に残してください

## 7. CI への載せ方

- 証明が refuted だと、`:domain-proofs:test` が失敗して、ビルドが赤になります。ただし、コンパイルは止まりません
- 連載の CI（GitHub Actions）の時間です（[比較編 第 6 章](../bouquet-formal-methods-compare/chapter-06.md)。成功 8 回の中央値。セットアップを含みます）。Kotlin は、bmc4j の有界検査とテストを含みます

| 言語 | CI の秒数（成功 8 回の中央値） | 範囲 | 点 |
| :-- | ---: | :-- | ---: |
| Scala | 135 | 118〜157 | 5.00 |
| Kotlin | 229 | 183〜281 | 4.24 |
| Rust | 181 | 135〜192 | 4.58 |

- ログの `bmc4j: N proofs -> …` の行と、テストの件数を、記録ファイルと突き合わせると、「証明が一部だけ走った」を見逃しません（連載の `article:verify-log`）

## 8. 落とし穴

| 落とし穴 | 対処 |
| :-- | :-- |
| Maven Central が 429 を返す（筆者の環境。このガイドの確認でも起きました） | ミラーを `~/.gradle/init.d` に書く（[付録 A 落とし穴 1](../bouquet-formal-methods-kotlin/appendix-a.md)） |
| 日本語の証明名で `ENGINE_CRASH` になる | `LC_ALL=C.UTF-8` を付ける |
| bmc4j が、テストソース全体を走査する | 証明を別モジュールに置く |
| Lincheck が、JVM の内部に入る | `--add-opens` などの起動オプションを書く（付録 A 落とし穴 4） |
| Lincheck の既定のシナリオは、競合を作れないことがある | `actorsBefore(0)`・`actorsAfter(0)` で、前後の逐次を外す。**見つからないことを、安全と読まない**（付録 A 落とし穴 5） |

## 9. 保証されないこと

連載の検証報告書（[第 10 章](../bouquet-formal-methods-kotlin/chapter-10.md)）では、Scala 編より弱い言葉で、要求 ID ごとに書いています。

- **有界で証明済み（範囲つき）**：INV-01〜05・07・09 など。上限の外は言えません
- **確認（Kotest）のみ**：INV-06・12・13・14。乱数で確かめた範囲です
- **探索で未検出（Lincheck）**：INV-10・15。**未検出は、安全ではありません**
- **言えない**：L-01・02（いつかは起きる）。モデルの保証は、Scala 編の結果の引用です

つまり、**「bmc4j が verified」は、Stainless の「Valid」と同じ強さではありません**。報告書の各行に、範囲と、保証されないことを書いてください。

## 10. 導入チェックリスト

- [ ] bmc4j の版を固定した
- [ ] 証明を、Kotest のテストと別のモジュールに置いた
- [ ] `LC_ALL=C.UTF-8` を、テストの環境に設定した
- [ ] 1 つの関数に、1 行の性質を書き、壊して反駁される（ビルドが赤になる）ことを確かめた
- [ ] 型（`require`）で、入力の範囲と「作れない値」を決めた
- [ ] 通る範囲（上限）と、通らない範囲を、記録に残した
- [ ] Lincheck のシナリオが、競合を作れることを確かめた
- [ ] 要求 ID ごとに、「保証されないこと」を書いた

## 連載の対応章

[序](../bouquet-formal-methods-kotlin/chapter-00.md)（保証の地図）・[第 1 章](../bouquet-formal-methods-kotlin/chapter-01.md)（最初の検査）・[第 2〜5 章](../bouquet-formal-methods-kotlin/chapter-02.md)（値・状態遷移・在庫・発注と限界）・[第 6〜8 章](../bouquet-formal-methods-kotlin/chapter-06.md)（TLA+・SPIN・Lincheck）・[第 10 章](../bouquet-formal-methods-kotlin/chapter-10.md)（検証報告書）・[付録 A](../bouquet-formal-methods-kotlin/appendix-a.md)（落とし穴）
