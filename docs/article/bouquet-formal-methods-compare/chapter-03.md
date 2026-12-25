# 第 3 章 証明で守る：出荷日は届け日の前日（INV-02）

出荷日は、届け日の前日です（INV-02）。1 行の式で書けますが、**どんな届け日でも成り立つか**を、機械に調べさせます。同じ要求を、三言語の証明器に渡して、何が見つかったかを比べます。

## 日付のモデル

日付は、1970-01-01 からの日数で表します。ここで、整数の型の違いが効きます。

```scala
/** ドメインの日付。1970-01-01 からの日数で表す（Stainless が java.time を扱えないため）。 */
final case class Day(value: BigInt)

/** 届け日：得意先が花束を受け取る日 */
final case class DeliveryDate(day: Day)

/** 出荷日：花束を結束して出荷する日 */
final case class ShipDate(day: Day)
```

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

Scala は `BigInt` なので、日数に端がありません。Kotlin は、`Long.MIN_VALUE` の前日が作れないので、**日の最小値と、届け日の最小値を、型の `require` で外しています**。これは、証明器が見つけた穴への対処です。

## 実装と証明

### Scala：`ensuring` が証明の対象

```scala
/** 届け日から出荷日を求める。
  *
  * INV-02（出典 BR-02）: 出荷日は届け日の前日である。
  */
def shipDate(delivery: DeliveryDate): ShipDate = {
  ShipDate(Day(delivery.day.value - 1))
}.ensuring(res => res.day.value + 1 == delivery.day.value)
```

`ensuring` が、Stainless に渡す仕様です。証明は Valid になります。**この 1 行は、実行時にも評価されます。**

### Kotlin：bmc4j の証明は別のソースセットに書く

```kotlin
/** 届け日から出荷日を求める。INV-02（出典 BR-02）: 出荷日は届け日の前日である。 */
fun shipDate(delivery: DeliveryDate): ShipDate = ShipDate(Day(delivery.day.value - 1))
```

```kotlin
/** INV-02: どんな届け日でも、出荷日の日数 + 1 = 届け日の日数。`Day` の `require` が、入力の範囲になる。 */
@BmcProof
fun `INV-02 出荷日は届け日の前日`() {
    val delivery = assumeValid { DeliveryDate(Day(anyLong())) }
    val ship = Shipping.shipDate(delivery)
    check(ship.day.value + 1 == delivery.day.value)
}
```

実装は 1 行で、仕様を書きません。証明は、`domain-proofs` という別のモジュールの、`@BmcProof` の関数です。`anyLong()` で `Long` のすべての値を表し、`assumeValid` で、型の `require` を満たす値だけを調べます。**実装のコードに、証明のための記述が混ざりません。**

### Rust：Option で端を表し、Kani で全値を調べる

```rust
/// 届け日から出荷日を求める。
///
/// INV-02（出典 BR-02）: 出荷日は届け日の前日である。
/// `i64::MIN` の前日は表せないので `None` を返す。
pub fn ship_date(delivery: DeliveryDate) -> Option<ShipDate> {
    delivery.0 .0.checked_sub(1).map(|d| ShipDate(Day(d)))
}
```

```rust
#[cfg(kani)]
mod proofs {
    use super::*;

    #[kani::proof]
    fn ship_date_is_the_day_before() {
        let d: i64 = kani::any();
        match ship_date(DeliveryDate(Day(d))) {
            Some(s) => assert!(s.0 .0 + 1 == d),
            None => assert!(d == i64::MIN),
        }
    }
}
```

Rust は、型の `require` ではなく、**戻り値の型 `Option` で、端の場合を表します**。`i64::MIN` の前日は表せないので `None` です。Kani は、`i64` のすべての値で、「`Some` なら前日、`None` なら `i64::MIN`」を調べます。

## 見つかったこと

Rust 編の第 1 章には、同じ要求の次の記録があります。`i64::MIN` の穴を、**Kani と Verus が見つけ、proptest（性質テスト）は見逃しました**。Kotlin 編でも、bmc4j が `Long` の端の穴を見つけ、`Day` と `DeliveryDate` に制約を足しました（上のコードの `require`）。

| | 端の扱い | 見つけた道具 |
| :-- | :-- | :-- |
| Scala | `BigInt` で端がない | （穴がない） |
| Kotlin | 型の `require` で端を外す | bmc4j |
| Rust | `Option` で端を `None` にする | Kani・Verus（proptest は見逃し） |

同じ穴に対して、**直し方が違います**。Scala は、穴を作らない型を選びます。Kotlin は、値の範囲を狭めて、型の約束にします。Rust は、失敗を戻り値に出します。どれが良いかは、使う側の都合で決まります。型の約束は、呼ぶ側の責任が増えます。戻り値に出すと、呼ぶ側が毎回処理します。

## 証明にかかるもの

- Scala：`ensuring` は**実行時にも評価されます**。同じアルゴリズムから `ensuring` を外すと、ロット 1,000 件の引当が 76,752 µs から 33.8 µs になり（約 2,270 倍）、出力は同じでした（第 5 章）。**証明の記述が、実行の速さに跳ね返る**ことは、この言語の組み合わせに固有です
- Kotlin：証明は別のソースセットなので、実行には影響しません。代わりに、bmc4j は「有界」です。受注の履歴は 3 手まで、数量・購入単位にも上限があり、範囲の外は `unknown` です
- Rust：Verus の仕様（`spec`・`proof`）は、実行時に消えます。ただし、証明用の記述が、実コードと同じファイルに同居します（記述量の内訳は、第 6 章）

## まとめ

- 三言語とも、1 行の式の正しさを、機械に調べさせられます
- 整数の端の穴は、**証明器を使わないと見つけにくい**（proptest は見逃しました）
- 証明が実装に混ざる度合い、実行時の費用、有界か全称かが、三言語で違います。次の章（並行）では、証明がもう届かない領域を比べます
