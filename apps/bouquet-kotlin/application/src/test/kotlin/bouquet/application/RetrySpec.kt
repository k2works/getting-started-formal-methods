package bouquet.application

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import bouquet.application.AppError.Conflict
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

/** 最初の [conflicts] 回の追記を、競合として拒否するストア。追記の試行回数を数える。 */
class ConflictingEventStore(private var conflicts: Int) : EventStore {
    private val delegate = InMemoryEventStore()
    var appendAttempts = 0
        private set

    override fun load(stream: StreamId) = delegate.load(stream)

    override fun processed(commandId: CommandId) = delegate.processed(commandId)

    override fun append(commandId: CommandId, appends: List<Append>): Either<AppendError, Unit> {
        appendAttempts++
        if (conflicts > 0) {
            conflicts--
            return AppendError.VersionConflict(appends.first().stream, appends.first().expected, appends.first().expected + 1).left()
        }
        return delegate.append(commandId, appends)
    }
}

class RetrySpec : FunSpec({
    test("競合したら、最初から読み直して再試行し、成功する") {
        val store = ConflictingEventStore(conflicts = 2)
        val handler = CommandHandler(store, catalog, maxRetries = 3)
        handler.receiveLot(CommandId(1000), lot(1)) shouldBe Unit.right()
        store.appendAttempts shouldBe 3
    }

    test("競合が続けば、上限（maxRetries + 1 回の試行）で、Conflict を返す") {
        val store = ConflictingEventStore(conflicts = 100)
        val handler = CommandHandler(store, catalog, maxRetries = 3)
        handler.receiveLot(CommandId(1000), lot(1)).leftOrNull().shouldBeInstanceOf<Conflict>()
        store.appendAttempts shouldBe 4
    }

    test("maxRetries が 0 なら、再試行せず、1 回で Conflict を返す") {
        val store = ConflictingEventStore(conflicts = 1)
        val handler = CommandHandler(store, catalog, maxRetries = 0)
        handler.receiveLot(CommandId(1000), lot(1)).leftOrNull().shouldBeInstanceOf<Conflict>()
        store.appendAttempts shouldBe 1
    }
})
