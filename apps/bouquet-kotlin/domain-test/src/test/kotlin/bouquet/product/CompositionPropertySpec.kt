package bouquet.product

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.map
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll

/**
 * unit-product の性質テスト。
 * 証明（bmc4j）が保証するのは、必要数量の計算の事後条件（行数・単品の並び・数量の総和）。
 * ここでは、外部入力の検査（from）と型の不変条件（require）が食い違わないこと（仮説 1）を確かめる。
 * 生成する数量は 1〜1000、構成の行数は 1〜8、花束数は 1〜100 に限る（これより外は未検証範囲）。
 */
class CompositionPropertySpec : FunSpec({
    val quantities: Arb<Quantity> = Arb.long(1L..1000L).map { Quantity(it) }

    // from を通して作るので、重複のない構成だけが生成される。
    val compositions: Arb<Composition> =
        Arb.list(quantities, 1..8).map { qs ->
            val lines = qs.mapIndexed { i, q -> CompositionLine(ItemId(i.toLong()), q) }
            Composition.from(ProductId(1), lines).fold({ error("生成した構成が拒否された: $it") }, { it })
        }
    val bouquetCounts: Arb<Quantity> = Arb.long(1L..100L).map { Quantity(it) }

    test("INV-03: 必要な単品数量の総和は、構成の総和 × 花束数になる") {
        checkAll(compositions, bouquetCounts) { c, n ->
            val required = Composition.requiredItems(c, n).fold({ error("拒否された: $it") }, { it })
            Composition.totalQuantity(required) shouldBe Composition.totalQuantity(c.lines) * n.value
            required.map { it.item } shouldBe c.lines.map { it.item }
        }
    }

    test("INV-03: from が Right を返す数量の集合は、Quantity の不変条件（正）を満たす集合と一致する") {
        checkAll(Arb.int(-1000..1000)) { n ->
            Quantity.from(n.toLong()).isRight() shouldBe (n in 1..Quantity.MAX)
        }
    }

    test("BR-04: 同じ単品を含む構成は、重複の位置によらず from が拒否する") {
        checkAll(compositions, Arb.int(0..7)) { c, k ->
            val dup = c.lines[k % c.lines.size].item
            val withDup = c.lines + CompositionLine(dup, Quantity(1))
            Composition.from(c.product, withDup).isLeft() shouldBe true
        }
    }
})
