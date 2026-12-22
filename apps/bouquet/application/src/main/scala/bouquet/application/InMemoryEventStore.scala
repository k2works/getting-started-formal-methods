package bouquet.application

import cats.effect.{IO, Ref}

/** インメモリの EventStore。検査と追記を Ref の 1 回の modify にする（楽観的排他）。 */
final class InMemoryEventStore private (state: Ref[IO, InMemoryEventStore.State]) extends EventStore:

  def load(stream: StreamId): IO[(Int, List[StoredEvent])] =
    state.get.map(_.streams.getOrElse(stream, Vector.empty)).map(es => (es.size, es.toList))

  def processed(commandId: CommandId): IO[Boolean] = state.get.map(_.commands.contains(commandId))

  def append(commandId: CommandId, appends: List[Append]): IO[Either[AppendError, Unit]] =
    state.modify(InMemoryEventStore.step(commandId, appends))

object InMemoryEventStore:

  final case class State(streams: Map[StreamId, Vector[StoredEvent]], commands: Set[CommandId])

  val empty: State = State(Map.empty, Set.empty)

  def create: IO[EventStore] = Ref.of[IO, State](empty).map(new InMemoryEventStore(_))

  // article:begin append-step
  /** 純粋な 1 手：状態と結果を返す。 */
  def step(commandId: CommandId, appends: List[Append])(s: State): (State, Either[AppendError, Unit]) =
    if s.commands.contains(commandId) then (s, Left(AppendError.DuplicateCommand(commandId)))
    else
      appends
        .collectFirst {
          case a if s.streams.getOrElse(a.stream, Vector.empty).size != a.expected =>
            AppendError.VersionConflict(a.stream, a.expected, s.streams.getOrElse(a.stream, Vector.empty).size)
        } match
        case Some(conflict) => (s, Left(conflict))
        case None           =>
          val streams = appends.foldLeft(s.streams) { (m, a) =>
            m.updated(a.stream, m.getOrElse(a.stream, Vector.empty) ++ a.events)
          }
          (State(streams, s.commands + commandId), Right(()))
  // article:end append-step
