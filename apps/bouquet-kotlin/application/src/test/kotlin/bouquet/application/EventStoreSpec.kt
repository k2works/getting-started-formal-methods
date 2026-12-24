package bouquet.application

import arrow.core.left
import arrow.core.right
import bouquet.application.StoredEvent.OrderEv
import bouquet.order.OrderEvent.OrderShipped
import bouquet.order.OrderId
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class EventStoreSpec : FunSpec({
    val stream = StreamId.OfOrder(OrderId(1))
    val event = OrderEv(OrderShipped(OrderId(1)))

    test("期待バージョンが合えば追記でき、バージョンが 1 つ進む") {
        val store = InMemoryEventStore()
        store.append(CommandId(1), listOf(Append(stream, 0, listOf(event)))) shouldBe Unit.right()
        store.load(stream).first shouldBe 1
    }

    test("期待バージョンが古ければ、競合で、何も書かない") {
        val store = InMemoryEventStore()
        store.append(CommandId(1), listOf(Append(stream, 0, listOf(event))))
        store.append(CommandId(2), listOf(Append(stream, 0, listOf(event)))) shouldBe
            AppendError.VersionConflict(stream, 0, 1).left()
        store.load(stream).first shouldBe 1
        store.processed(CommandId(2)) shouldBe false
    }

    test("複数ストリームのうち 1 つでも古ければ、どれも書かない（まとめて追記）") {
        val store = InMemoryEventStore()
        val other = StreamId.OfOrder(OrderId(2))
        store.append(CommandId(1), listOf(Append(other, 0, listOf(event))))
        store.append(CommandId(2), listOf(Append(stream, 0, listOf(event)), Append(other, 0, listOf(event)))) shouldBe
            AppendError.VersionConflict(other, 0, 1).left()
        store.load(stream).first shouldBe 0
    }
})
