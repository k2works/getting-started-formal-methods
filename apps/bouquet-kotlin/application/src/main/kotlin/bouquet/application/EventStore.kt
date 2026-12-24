package bouquet.application

import arrow.core.Either
import arrow.core.left
import arrow.core.right

/** イベントストア：複数ストリームの期待バージョンをまとめて検査して追記する。 */
// article:begin event-store
interface EventStore {
    /** ストリームのバージョン（イベント数）とイベント列。なければ (0, 空)。 */
    fun load(stream: StreamId): Pair<Int, List<StoredEvent>>

    /** commandId が処理済か。判断の前に確かめ、再送を二重に判断しないために使う（INV-14）。 */
    fun processed(commandId: CommandId): Boolean

    /**
     * appends のすべてのストリームの期待バージョンが一致するときだけ、まとめて追記する。
     * 1 つでも違えば VersionConflict で、何も書かない。commandId が記録済なら DuplicateCommand で、何も書かない。
     */
    fun append(commandId: CommandId, appends: List<Append>): Either<AppendError, Unit>
}
// article:end event-store

/** インメモリのストア。検査と追記を、1 つの排他の中で行う（楽観的排他）。 */
class InMemoryEventStore : EventStore {
    private var state = State(emptyMap(), emptySet())

    data class State(val streams: Map<StreamId, List<StoredEvent>>, val commands: Set<CommandId>)

    @Synchronized
    override fun load(stream: StreamId): Pair<Int, List<StoredEvent>> {
        val events = state.streams[stream] ?: emptyList()
        return events.size to events
    }

    @Synchronized
    override fun processed(commandId: CommandId): Boolean = commandId in state.commands

    @Synchronized
    override fun append(commandId: CommandId, appends: List<Append>): Either<AppendError, Unit> {
        val (next, result) = step(commandId, appends, state)
        state = next
        return result
    }

    companion object {
        // article:begin append-step
        /** 純粋な 1 手：状態と結果を返す。 */
        fun step(commandId: CommandId, appends: List<Append>, s: State): Pair<State, Either<AppendError, Unit>> {
            if (commandId in s.commands) return s to AppendError.DuplicateCommand(commandId).left()
            for (a in appends) {
                val actual = (s.streams[a.stream] ?: emptyList()).size
                if (actual != a.expected) return s to AppendError.VersionConflict(a.stream, a.expected, actual).left()
            }
            var streams = s.streams
            for (a in appends) streams = streams + (a.stream to ((streams[a.stream] ?: emptyList()) + a.events))
            return State(streams, s.commands + commandId) to Unit.right()
        }
        // article:end append-step
    }
}
