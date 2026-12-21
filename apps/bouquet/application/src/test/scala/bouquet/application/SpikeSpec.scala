package bouquet.application

import bouquet.order.OrderDecider
import cats.effect.IO
import cats.effect.Ref
import cats.effect.unsafe.implicits.global
import fs2.Stream
import org.scalatest.funsuite.AnyFunSuite

// ステップ 1 のスパイク：LARA 版 Scala 上で cats-effect・fs2・domain が使えるかを確かめる
class SpikeSpec extends AnyFunSuite:
  test("Ref と fs2 Stream が動く") {
    val program = for
      ref <- Ref.of[IO, Int](0)
      _   <- Stream.range(0, 10).evalMap(i => ref.update(_ + i)).compile.drain
      n   <- ref.get
    yield n
    assert(program.unsafeRunSync() == 45)
  }

  test("domain の型を参照できる") {
    assert(OrderDecider != null)
  }
