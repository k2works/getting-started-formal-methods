package bouquet.application

import arrow.core.Either
import arrow.core.right
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import org.jetbrains.kotlinx.lincheck.LincheckAssertionError
import org.jetbrains.kotlinx.lincheck.annotations.Operation
import org.jetbrains.kotlinx.lincheck.check
import org.jetbrains.kotlinx.lincheck.strategy.managed.modelchecking.ModelCheckingOptions

/** 期待バージョンを検査せずに追記するストア。楽観的排他を外した、壊れた版。 */
class UncheckedEventStore : EventStore {
    private var streams = mapOf<StreamId, List<StoredEvent>>()

    override fun load(stream: StreamId): Pair<Int, List<StoredEvent>> {
        val events = streams[stream] ?: emptyList()
        return events.size to events
    }

    override fun processed(commandId: CommandId): Boolean = false

    override fun append(commandId: CommandId, appends: List<Append>): Either<AppendError, Unit> {
        for (a in appends) streams = streams + (a.stream to ((streams[a.stream] ?: emptyList()) + a.events))
        return Unit.right()
    }
}

/** 在庫 1 個。2 つの注文が同時に来る。両方が成功してはいけない（INV-10）。 */
class CheckedStoreTest {
    private val store = InMemoryEventStore()
    private val handler = CommandHandler(store, catalog).also { it.receiveLot(CommandId(1000), lot(1)) }

    @Operation fun orderA(): Boolean = handler.placeOrder(CommandId(1), place(1)).isRight()

    @Operation fun orderB(): Boolean = handler.placeOrder(CommandId(2), place(2)).isRight()
}

class UncheckedStoreTest {
    private val store = UncheckedEventStore()
    private val handler = CommandHandler(store, catalog).also { it.receiveLot(CommandId(1000), lot(1)) }

    @Operation fun orderA(): Boolean = handler.placeOrder(CommandId(1), place(1)).isRight()

    @Operation fun orderB(): Boolean = handler.placeOrder(CommandId(2), place(2)).isRight()
}

// article:begin app-lincheck-options
private fun options() = ModelCheckingOptions().threads(2).actorsPerThread(1).actorsBefore(0).actorsAfter(0)
    .iterations(20).invocationsPerIteration(1000)
// article:end app-lincheck-options

class OptimisticLockSpec : FunSpec({
    // article:begin app-lincheck-finds
    test("期待バージョンを検査しないストアは、二重引当をする。Lincheck が見つける") {
        val e = shouldThrow<LincheckAssertionError> { options().check(UncheckedStoreTest::class.java) }
        e.message!! shouldContain "orderA"
    }
    // article:end app-lincheck-finds

    // article:begin app-lincheck-passes
    test("期待バージョンを検査するストアなら、同じシナリオで、二重引当をしない（競合した方は再試行して、在庫なしで拒否される）") {
        options().check(CheckedStoreTest::class.java)
    }
    // article:end app-lincheck-passes
})
