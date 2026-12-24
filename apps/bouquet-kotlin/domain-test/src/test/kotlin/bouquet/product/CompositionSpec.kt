package bouquet.product

import arrow.core.left
import arrow.core.right
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** 商品構成（BR-04：単品と数量の組合せ）と、必要な単品数量の計算。 */
class CompositionSpec : FunSpec({
    val rose = ItemId(1)
    val babies = ItemId(2)
    fun line(item: ItemId, n: Long) = CompositionLine(item, Quantity(n))
    val product = ProductId(100)

    test("BR-04: 単品と数量の組合せから商品構成を作れる") {
        val lines = listOf(line(rose, 3), line(babies, 1))
        Composition.from(product, lines) shouldBe Composition(product, lines).right()
    }

    test("BR-04（仮定 A-5）: 空の商品構成は作れない") {
        Composition.from(product, emptyList()) shouldBe ProductError.EmptyComposition.left()
    }

    test("BR-04（仮定 A-4）: 同じ単品が 2 回出る商品構成は作れない") {
        val lines = listOf(line(rose, 3), line(babies, 1), line(rose, 2))
        Composition.from(product, lines) shouldBe ProductError.DuplicateItem(rose).left()
    }

    // article:begin scale-tests
    test("INV-03: 花束 2 個に必要な単品数量は、構成の数量の 2 倍になる") {
        val c = Composition(product, listOf(line(rose, 3), line(babies, 1)))
        Composition.requiredItems(c, Quantity(2)) shouldBe listOf(line(rose, 6), line(babies, 2)).right()
    }

    test("INV-03: 花束 1 個に必要な単品数量は、構成と同じになる") {
        val lines = listOf(line(rose, 3), line(babies, 1))
        Composition.requiredItems(Composition(product, lines), Quantity(1)) shouldBe lines.right()
    }

    test("A-K1: 倍にした数量が上限を超える行があれば、その単品を添えて拒否する") {
        val c = Composition(product, listOf(line(rose, 3), line(babies, 600_000)))
        Composition.requiredItems(c, Quantity(2)) shouldBe ProductError.ScaledQuantityTooLarge(babies).left()
    }

    test("A-K1: 倍にした数量が、ちょうど上限なら作れる") {
        val c = Composition(product, listOf(line(rose, 500_000)))
        Composition.requiredItems(c, Quantity(2)) shouldBe listOf(line(rose, 1_000_000)).right()
    }
    // article:end scale-tests
})
