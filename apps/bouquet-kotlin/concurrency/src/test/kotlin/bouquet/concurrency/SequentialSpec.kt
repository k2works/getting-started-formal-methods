package bouquet.concurrency

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** 並行の検査の前に、逐次で正しいことを押さえる。Lincheck は、逐次の結果を基準にするので、基準が間違っていると緑でも意味がない。 */
class SequentialSpec : FunSpec({
    // article:begin sequential-test
    test("排他ありの引当は、逐次では 1 件目だけが成功し、在庫は引き当てられる") {
        val s = LockedStockStore(oneLot())
        s.allocate(order(1)) shouldBe true
        s.allocate(order(2)) shouldBe false
        s.current().lots.single().reserved shouldBe 1L
    }
    // article:end sequential-test

    test("2 単品の引当は、両方が足りるときだけ成功する") {
        val s = TwoItemStore(oneLot(), oneLot(), ordered = true)
        s.allocateAThenB(order(1), order(1)) shouldBe true
        s.allocateOtherOrder(order(2), order(2)) shouldBe false
    }
})
