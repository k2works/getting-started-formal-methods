package bouquet.application

import bouquet.application.StoredEvent.*
import bouquet.order.{OrderEvent, OrderId}
import cats.effect.IO
import cats.syntax.parallel.*
import cats.effect.unsafe.implicits.global
import org.scalatest.funsuite.AnyFunSuite

/** EventStore の仕様。実装より先に書いた（Bolt 7 ステップ 3）。 */
class EventStoreSpec extends AnyFunSuite:

  private val a                        = StreamId("order-1")
  private val b                        = StreamId("order-2")
  private def ev(id: Int): StoredEvent = OrderEv(OrderEvent.OrderShipped(OrderId(BigInt(id))))

  private def newStore: EventStore = InMemoryEventStore.create.unsafeRunSync()

  test("追記すると、読み出しで同じ列が返り、バージョンはイベント数になる") {
    val store = newStore
    assert(store.append(CommandId("c1"), List(Append(a, 0, List(ev(1), ev(2))))).unsafeRunSync() == Right(()))
    assert(store.load(a).unsafeRunSync() == (2, List(ev(1), ev(2))))
  }

  test("存在しないストリームはバージョン 0・空") {
    assert(newStore.load(a).unsafeRunSync() == (0, List.empty))
  }

  test("期待バージョンが違えば VersionConflict で、何も書かれない") {
    val store = newStore
    store.append(CommandId("c1"), List(Append(a, 0, List(ev(1))))).unsafeRunSync()
    val r     = store.append(CommandId("c2"), List(Append(a, 0, List(ev(2))))).unsafeRunSync()
    assert(r == Left(AppendError.VersionConflict(a, 0, 1)))
    assert(store.load(a).unsafeRunSync() == (1, List(ev(1))))
  }

  test("複数ストリームの追記は、1 つでもバージョンが違えば全部書かれない") {
    val store = newStore
    store.append(CommandId("c1"), List(Append(b, 0, List(ev(9))))).unsafeRunSync()
    val r     = store.append(CommandId("c2"), List(Append(a, 0, List(ev(1))), Append(b, 0, List(ev(2))))).unsafeRunSync()
    assert(r == Left(AppendError.VersionConflict(b, 0, 1)))
    assert(store.load(a).unsafeRunSync() == (0, List.empty))
    assert(store.load(b).unsafeRunSync() == (1, List(ev(9))))
  }

  test("空のイベントの追記は、バージョンを変えずに検査だけする") {
    val store = newStore
    assert(store.append(CommandId("c1"), List(Append(a, 0, List.empty))).unsafeRunSync() == Right(()))
    assert(store.append(CommandId("c2"), List(Append(a, 5, List.empty))).unsafeRunSync().isLeft)
    assert(store.load(a).unsafeRunSync()._1 == 0)
  }

  // article:begin store-duplicate
  test("INV-14: 同じ commandId の再送は DuplicateCommand で、何も書かれない") {
    val store = newStore
    store.append(CommandId("c1"), List(Append(a, 0, List(ev(1))))).unsafeRunSync()
    val r     = store.append(CommandId("c1"), List(Append(a, 1, List(ev(1))))).unsafeRunSync()
    assert(r == Left(AppendError.DuplicateCommand(CommandId("c1"))))
    assert(store.load(a).unsafeRunSync() == (1, List(ev(1))))
  }

  // article:end store-duplicate
  test("INV-14: 処理済の commandId は processed で分かる（判断の前に確認するため）") {
    val store = newStore
    assert(!store.processed(CommandId("c1")).unsafeRunSync())
    store.append(CommandId("c1"), List(Append(a, 0, List(ev(1))))).unsafeRunSync()
    assert(store.processed(CommandId("c1")).unsafeRunSync())
  }

  test("競合で失敗した commandId は記録されず、再試行できる") {
    val store = newStore
    store.append(CommandId("c0"), List(Append(a, 0, List(ev(1))))).unsafeRunSync()
    assert(store.append(CommandId("c1"), List(Append(a, 0, List(ev(2))))).unsafeRunSync().isLeft)
    assert(store.append(CommandId("c1"), List(Append(a, 1, List(ev(2))))).unsafeRunSync() == Right(()))
  }

  test("異なるストリームは互いに影響しない") {
    val store = newStore
    store.append(CommandId("c1"), List(Append(a, 0, List(ev(1))))).unsafeRunSync()
    assert(store.append(CommandId("c2"), List(Append(b, 0, List(ev(2))))).unsafeRunSync() == Right(()))
  }

  test("並行に同じストリームへ同じ期待バージョンで追記すると、ちょうど 1 つだけ成功する") {
    val store    = newStore
    val attempts = (1 to 20).toList.map(i => store.append(CommandId(s"c$i"), List(Append(a, 0, List(ev(i))))))
    val results  = attempts.parSequence.unsafeRunSync()
    assert(results.count(_.isRight) == 1)
    assert(store.load(a).unsafeRunSync()._1 == 1)
  }
