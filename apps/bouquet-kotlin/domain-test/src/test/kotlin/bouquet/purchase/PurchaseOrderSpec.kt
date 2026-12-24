package bouquet.purchase

import arrow.core.left
import bouquet.order.Day
import bouquet.purchase.PurchaseError.AlreadyReceived
import bouquet.purchase.PurchaseError.DuplicateOrder
import bouquet.purchase.PurchaseError.ExpectedBeforeLeadTime
import bouquet.purchase.PurchaseError.QuantityNotMultipleOfUnit
import bouquet.purchase.PurchaseError.UnknownOrder
import bouquet.purchase.PurchaseEvent.ArrivalRegistered
import bouquet.purchase.PurchaseEvent.OrderPlaced
import bouquet.purchase.PurchaseFixtures.arrive
import bouquet.purchase.PurchaseFixtures.item
import bouquet.purchase.PurchaseFixtures.place
import bouquet.purchase.PurchaseFixtures.runAll
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class PurchaseOrderSpec : FunSpec({
    val none = emptyList<PurchaseOrder>()

    test("INV-04: 購入単位 10 の単品に 30 を発注すると受理される") {
        val events = PurchaseDecider.decide(none, place(1, item(10, 2), 30, 0, 2)).fold({ error(it.toString()) }, { it })
        events.filterIsInstance<OrderPlaced>().map { it.order.quantity.value } shouldBe listOf(30L)
    }

    // article:begin not-multiple-test
    test("INV-04: 購入単位の倍数でない数量（25）は拒否される") {
        val r = PurchaseDecider.decide(none, place(1, item(10, 2), 25, 0, 2))
        (r.leftOrNull() is QuantityNotMultipleOfUnit) shouldBe true
    }
    // article:end not-multiple-test

    test("INV-04: 購入単位と同じ数量（10）は倍数なので受理される") {
        PurchaseDecider.decide(none, place(1, item(10, 2), 10, 0, 2)).isRight() shouldBe true
    }

    test("INV-05（境界）: 入荷予定日が発注日 + リードタイムなら受理される") {
        PurchaseDecider.decide(none, place(1, item(10, 2), 10, 5, 7)).isRight() shouldBe true
    }

    // article:begin lead-time-boundary-test
    test("INV-05（境界）: 入荷予定日が発注日 + リードタイムより 1 日早いと拒否される。最短の日を知らせる") {
        PurchaseDecider.decide(none, place(1, item(10, 2), 10, 5, 6)) shouldBe ExpectedBeforeLeadTime(Day(7)).left()
    }
    // article:end lead-time-boundary-test

    test("INV-05: リードタイム 0 は当日入荷を許す") {
        PurchaseDecider.decide(none, place(1, item(10, 0), 10, 5, 5)).isRight() shouldBe true
    }

    test("同じ PurchaseOrderId の二重登録は拒否される") {
        val s = runAll(listOf(place(1, item(10, 2), 10, 0, 2)))
        PurchaseDecider.decide(s, place(1, item(10, 2), 10, 1, 3)) shouldBe DuplicateOrder(PurchaseOrderId(1)).left()
    }

    test("入荷: 発注済の発注に入荷を登録すると、状態が入荷済になる") {
        val s = runAll(listOf(place(1, item(10, 2), 30, 0, 2)))
        val es = PurchaseDecider.decide(s, arrive(1, 2)).fold({ error(it.toString()) }, { it })
        es.filterIsInstance<ArrivalRegistered>().map { it.arrivedOn.value to it.quantity.value } shouldBe listOf(2L to 30L)
        val s2 = es.fold(s) { acc, e -> PurchaseDecider.evolve(acc, e) }
        s2.map { it.status } shouldBe listOf<PurchaseStatus>(PurchaseStatus.Received(Day(2)))
    }

    test("入荷: 存在しない発注は拒否される") {
        PurchaseDecider.decide(none, arrive(9, 2)) shouldBe UnknownOrder(PurchaseOrderId(9)).left()
    }

    test("入荷: 入荷済の発注への再度の入荷は拒否される") {
        val s = runAll(listOf(place(1, item(10, 2), 10, 0, 2), arrive(1, 2)))
        PurchaseDecider.decide(s, arrive(1, 3)) shouldBe AlreadyReceived(PurchaseOrderId(1)).left()
    }

    test("入荷（A-23）: 入荷日が発注日より前は拒否される。入荷予定日と違う日の入荷は受理される") {
        val s = runAll(listOf(place(1, item(10, 2), 10, 5, 7)))
        PurchaseDecider.decide(s, arrive(1, 4)).isLeft() shouldBe true
        PurchaseDecider.decide(s, arrive(1, 9)).isRight() shouldBe true
    }

    test("evolve: OrderPlaced で発注が増え、他の発注の状態は変わらない") {
        val s = runAll(listOf(place(1, item(10, 2), 10, 0, 2), place(2, item(10, 2), 20, 0, 3), arrive(1, 2)))
        s.size shouldBe 2
        s.map { it.id.value to it.status }.toSet() shouldBe setOf(
            1L to PurchaseStatus.Received(Day(2)),
            2L to PurchaseStatus.Ordered,
        )
    }

    // article:begin overflow-tests
    test("日の端: 発注日 + リードタイムが Long を超えても、判定は桁あふれしない") {
        val huge = item(10, Long.MAX_VALUE)
        val r = PurchaseDecider.decide(none, place(1, huge, 10, 0, 100))
        r.leftOrNull() shouldBe PurchaseError.ExpectedBeforeLeadTime(Day(Long.MAX_VALUE))
        val late = PurchaseDecider.decide(none, place(1, huge, 10, 1, 100))
        late.leftOrNull() shouldBe PurchaseError.LeadTimeBeyondCalendar
    }
    // article:end overflow-tests
})
