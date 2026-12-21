package bouquet.product

import org.scalatest.funsuite.AnyFunSuite
import stainless.collection.{List, Nil}
import stainless.lang.{Left, Right}

/** 商品構成（BR-04：単品と数量の組合せ）と、必要な単品数量の計算。 */
class CompositionSpec extends AnyFunSuite:

  private val rose                                        = ItemId(BigInt(1))
  private val babies                                      = ItemId(BigInt(2))
  private def line(item: ItemId, n: Int): CompositionLine = CompositionLine(item, Quantity(BigInt(n)))
  private val product                                     = ProductId(BigInt(100))

  test("BR-04: 単品と数量の組合せから商品構成を作れる") {
    val lines = List(line(rose, 3), line(babies, 1))
    assert(Composition.from(product, lines) == Right(Composition(product, lines)))
  }

  test("BR-04（仮定 A-5）: 空の商品構成は作れない") {
    assert(Composition.from(product, Nil[CompositionLine]()) == Left(ProductError.EmptyComposition))
  }

  test("BR-04（仮定 A-4）: 同じ単品が 2 回出る商品構成は作れない") {
    val lines = List(line(rose, 3), line(babies, 1), line(rose, 2))
    assert(Composition.from(product, lines) == Left(ProductError.DuplicateItem(rose)))
  }

  test("INV-03: 花束 2 個に必要な単品数量は、構成の数量の 2 倍になる") {
    val Right(c) = Composition.from(product, List(line(rose, 3), line(babies, 1))): @unchecked
    assert(Composition.requiredItems(c, Quantity(BigInt(2))) == List(line(rose, 6), line(babies, 2)))
  }

  test("INV-03: 花束 1 個に必要な単品数量は、構成と同じになる") {
    val lines    = List(line(rose, 3), line(babies, 1))
    val Right(c) = Composition.from(product, lines): @unchecked
    assert(Composition.requiredItems(c, Quantity(BigInt(1))) == lines)
  }
