package bouquet.application

import cats.effect.IO

/** イベントストア。ADR 0009：複数ストリームの期待バージョンをまとめて検査して追記する。 */
// article:begin event-store
trait EventStore:

  /** ストリームのバージョン（イベント数）とイベント列。存在しなければ (0, 空)。 */
  def load(stream: StreamId): IO[(Int, List[StoredEvent])]

  /** commandId が処理済（追記に成功したことがある）か。判断の前に確認し、再送を二重に判断しないために使う（INV-14）。 */
  def processed(commandId: CommandId): IO[Boolean]

  /** appends のすべてのストリームの期待バージョンが一致するときだけ、まとめて追記する。
    * 1 つでも違えば VersionConflict で何も書かない。commandId が記録済なら DuplicateCommand で何も書かない。
    * 追記が成功したときだけ commandId を記録する。
    */
  def append(commandId: CommandId, appends: List[Append]): IO[Either[AppendError, Unit]]
// article:end event-store
