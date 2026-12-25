# 第 2 章 型で守る：数量とロット

最も安い保証は、**不正な値を作れなくすること**です。数量は正でなければならない（INV-03）、ロットの数量は負にならない（INV-01）、といった性質を、値を作る場所で守ります。同じ要求を、三言語がどう書くかを並べます。

## 数量（INV-03）

### Scala：`require` と `BigInt`

```scala
/** 数量。INV-03: 数量は正である。生成は from を通す（外部入力は Either で受ける）。 */
final case class Quantity(value: BigInt):
  require(value > 0)

object Quantity:
  def from(value: BigInt): Either[ProductError, Quantity] =
    if value > 0 then Right(Quantity(value)) else Left(ProductError.NonPositiveQuantity)
```

`require(value > 0)` が、不変条件です。Stainless はこれを**前提**として扱い、`Quantity` を受け取る関数の証明に使います。`BigInt` なので、桁あふれはありません。その代わり、`require` は**実行時にも評価されます**（遅さの原因の 1 つ。第 5 章）。

### Kotlin：value class と上限

```kotlin
/**
 * 数量。INV-03: 数量は正である。生成は from を通す（外部入力は Either で受ける）。
 * 上限 [MAX]（仮定 A-K1）を持つ。`Long` の掛け算が桁あふれしないようにするため（第 2 章）。
 */
@JvmInline
value class Quantity(val value: Long) {
    init {
        require(value in 1..MAX) { "数量は 1 以上 $MAX 以下でなければなりません" }
    }

    companion object {
        const val MAX: Long = 1_000_000L

        fun from(value: Long): Either<ProductError, Quantity> =
            when {
                value <= 0 -> ProductError.NonPositiveQuantity.left()
                value > MAX -> ProductError.QuantityTooLarge.left()
                else -> Quantity(value).right()
            }
    }
}
```

`Long` は桁あふれします。数量どうしの掛け算が溢れないように、**上限 `MAX`（仮定 A-K1）**を置いています。Scala 版には要らなかった仮定です。`@JvmInline value class` なので、実行時には `Long` 1 つで、箱は作りません（ただし `Either` で返すと箱になります）。

### Rust：private なフィールドと `Result`

Rust 編の `Quantity` は、フィールドを private にして、生成を `Quantity::new` だけに限ります。`new` は `Result` を返し、`ensures` で「範囲の中なら `Ok`、外ならそれぞれのエラー」を Verus が証明します（約 70 行。`apps/bouquet-rust/domain/src/product/values.rs`）。範囲の判定が正しいことを、Kani も、すべての `i64` について確かめます。

```rust
#[kani::proof]
fn quantity_new_succeeds_exactly_inside_the_range() {
    let n: i64 = kani::any();
    let ok = Quantity::new(n).is_ok();
    assert!(ok == (1 <= n && n <= MAX_QUANTITY as i64));
}
```

フィールドが private なので、`Quantity { value: 0 }` と書けるのは、同じモジュールの中だけです。**型で、作れる場所を絞ります。**

### 比べると

| 観点 | Scala | Kotlin | Rust |
| :-- | :-- | :-- | :-- |
| 不正な値を作れなくする方法 | `require`（実行時にも評価） | `init` の `require`（実行時） | private フィールド＋`new` が `Result` |
| 桁あふれ | なし（`BigInt`） | 上限が要る（A-K1） | 上限が要る（A-R1） |
| 範囲の判定の正しさ | Stainless | bmc4j（`Long` の全値） | Verus・Kani（`i64` の全値） |

数量の上限は、Scala 版にはありません。**`BigInt` を使える言語（ここでは Scala）は、仮定を 1 つ減らせます。** その代わり、実行時のコストを払います（第 5 章）。

## ロット（INV-01）

ロットは、数量（利用可能・引当済）が負にならず、入荷日が期限を超えない、という不変条件を持ちます。

```scala
/** ロット：同じ入荷で入った単品の数量のまとまり。
  *
  * INV-01: 数量（利用可能・引当済）は負にならない。入荷日は品質維持期限を超えない。
  */
final case class Lot(id: LotId, item: ItemId, available: BigInt, reserved: BigInt, arrivedOn: Day, expiresOn: Day):
  require(available >= 0 && reserved >= 0 && arrivedOn.value <= expiresOn.value)
```

```kotlin
/**
 * ロット：同じ入荷で入った単品の数量のまとまり。
 *
 * INV-01: 数量（利用可能・引当済）は負にならない。入荷日は品質維持期限を超えない。
 * 仮定 A-K4: 1 つのロットの総量（利用可能 + 引当済）は [Quantity.MAX] 以下。1 回の発注の数量が上限（A-K1）以下なので、
 * その入荷でできるロットも上限以下になる。これで、引当で動かす数量が `Quantity` に収まり、足し算が溢れない。
 */
data class Lot(
    val id: LotId,
    val item: ItemId,
    val available: Long,
    val reserved: Long,
    val arrivedOn: Day,
    val expiresOn: Day,
) {
    init {
        // 足さずに比べる（`available + reserved` は、極端な値で桁あふれして、上限をすり抜ける）
        require(available in 0..Quantity.MAX && reserved in 0..(Quantity.MAX - available) && arrivedOn.value <= expiresOn.value) {
            "ロットの数量は負にならず、総量は上限以下で、入荷日は品質維持期限以前でなければなりません"
        }
    }
}
```

- Scala は、1 行の `require` で足ります。数量は `BigInt` なので、負になりうる式も、`>= 0` で守れます
- Kotlin は、`available + reserved` を**足さずに比べて**います（コメントのとおり、足すと極端な値で桁あふれして、上限をすり抜けるため）。型が `Long` であることが、コードの書き方を変えます
- Rust は、数量を `u64`（符号なし）にして、負を型で消します。入荷日と期限の関係は、Verus の `lot_ok` が持ちます（`apps/bouquet-rust/domain/src/inventory/stock.rs`、約 30 行）

## まとめ

- 三言語とも、**値を作る場所で守る**点は同じです。違うのは、守る道具です：`require`（Scala・Kotlin）、可視性と `Result`（Rust）
- 整数の型が、仮定の数を決めます。Scala の `BigInt` は仮定が要りません。Kotlin の `Long`・Rust の `u64`/`i64` は、上限が要ります
- 型だけでは、範囲の判定が正しいことまでは言えません。それが、次の章の証明です
