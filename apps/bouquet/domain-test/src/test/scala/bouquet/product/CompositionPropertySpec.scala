package bouquet.product

import org.scalacheck.Gen
import org.scalatest.funsuite.AnyFunSuite
import org.scalatestplus.scalacheck.ScalaCheckPropertyChecks
import stainless.collection.{List, Nil}
import stainless.lang.{Left, Right}

/** unit-product の性質ベーステスト。
  *
  * 証明（Stainless）が保証するのは、必要数量の計算の事後条件（行数・単品の並び・数量の総和）。
  * ここでは、外部入力の検査（from）と型の不変条件（require）が食い違わないこと（仮説 1）を確かめる。
  * 生成する数量は 1〜1000、構成の行数は 1〜8、花束数は 1〜100 に限る（これより外は未検証範囲）。
  */
class CompositionPropertySpec extends AnyFunSuite with ScalaCheckPropertyChecks:

  private val quantities: Gen[Quantity] = Gen.choose(1, 1000).map(n => Quantity(BigInt(n)))

  /** from を通して作るので、重複のない構成だけが生成される。 */
  private val compositions: Gen[Composition] =
    for
      size <- Gen.choose(1, 8)
      qs   <- Gen.listOfN(size, quantities)
      lines = List.fromScala(qs.zipWithIndex.map((q, i) => CompositionLine(ItemId(BigInt(i)), q)))
    yield Composition.from(ProductId(BigInt(1)), lines) match
      case Right(c) => c
      case Left(e)  => fail(s"生成した構成が拒否された: $e")

  private val bouquetCounts: Gen[Quantity] = Gen.choose(1, 100).map(n => Quantity(BigInt(n)))

  test("INV-03: 必要な単品数量の総和は、構成の総和 × 花束数になる") {
    forAll(compositions, bouquetCounts) { (c, n) =>
      val required = Composition.requiredItems(c, n)
      assert(Composition.totalQuantity(required) == Composition.totalQuantity(c.lines) * n.value)
      assert(Composition.itemIds(required) == Composition.itemIds(c.lines))
    }
  }

  test("INV-03: from が Right を返す数量の集合は、Quantity の不変条件（正）を満たす集合と一致する") {
    forAll(Gen.choose(-1000, 1000)) { n =>
      assert(Quantity.from(BigInt(n)).isRight == (n > 0))
    }
  }

  test("BR-04: 同じ単品を含む構成は、重複の位置によらず from が拒否する") {
    forAll(compositions, Gen.choose(0, 7)) { (c, k) =>
      val lines   = c.lines.toScala
      val dup     = lines(k % lines.size).item
      val withDup = List.fromScala(lines :+ CompositionLine(dup, Quantity(BigInt(1))))
      assert(Composition.from(c.product, withDup).isLeft)
    }
  }
