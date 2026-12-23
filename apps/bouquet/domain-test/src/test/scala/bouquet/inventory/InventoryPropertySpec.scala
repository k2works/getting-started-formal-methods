package bouquet.inventory

import org.scalacheck.Gen
import org.scalatest.funsuite.AnyFunSuite
import org.scalatestplus.scalacheck.ScalaCheckPropertyChecks
import stainless.collection.List
import stainless.lang.{Left, Right}

import InventoryCommand.*
import InventoryEvent.*
import InventoryFixtures.*

/** 在庫の性質ベーステスト。
  *
  * Stainless が証明するのは、1 手ごとの総量保存・使えないロットの不変（InventoryProperties）と、 引当だけの履歴の総量保存。ここでは、拒否を含むコマンド列で、FEFO・入荷との総量の収支・再生の一致を確かめる。
  * 生成範囲：コマンド列の長さ 0〜12、ロット ID は 1〜5、数量 1〜20、入荷日 0〜90（品質維持期限以下）、品質維持期限 90〜130、出荷日 80〜140。これより外は未検証範囲。
  */
class InventoryPropertySpec extends AnyFunSuite with ScalaCheckPropertyChecks:

  private val receive: Gen[InventoryCommand] =
    for
      id      <- Gen.choose(1, 5)
      amount  <- Gen.choose(1, 20)
      arrived <- Gen.choose(0, 90)
      expires <- Gen.choose(90, 130)
    yield ReceiveLot(lot(id, amount, expires, arrivedOn = arrived))

  private val allocateCmd: Gen[InventoryCommand] =
    for
      order <- Gen.choose(1, 3)
      day   <- Gen.choose(80, 140)
      q     <- Gen.choose(1, 20)
    yield allocate(order, day, q)

  private val commandSequences: Gen[Seq[InventoryCommand]] =
    Gen.choose(0, 12).flatMap(n => Gen.listOfN(n, Gen.oneOf(receive, allocateCmd)))

  test("INV-01: 任意のコマンド列で、ロットの数量は負にならず、LotId は重複しない") {
    forAll(commandSequences) { commands =>
      val (s, _) = runCommands(commands)
      val lots   = s.lots.toScala
      assert(lots.forall(l => l.available >= 0 && l.reserved >= 0))
      assert(lots.map(_.id).distinct.size == lots.size)
    }
  }

  test("INV-06: 引当で選ばれたロットは、すべて出荷日に使え、利用可能数量が足りている") {
    forAll(commandSequences) { commands =>
      var state = Stock(List[Lot]())
      commands.foreach { c =>
        InventoryDecider.decide(state, c) match
          case Right(es) =>
            es.toScala.foreach {
              case StockAllocated(_, d, picks) => picks.toScala.foreach { p =>
                  val l = state.lots.toScala.find(_.id == p.lot).get
                  assert(Allocation.usableOn(l, d) && l.available >= p.quantity.value)
                }
              case _                           => ()
            }
            state = es.toScala.foldLeft(state)(InventoryDecider.evolve)
          case Left(_)   => ()
      }
    }
  }

  test("INV-07: 総量は、受け入れた入荷の合計に等しい（引当では増減しない）") {
    forAll(commandSequences) { commands =>
      val (s, events) = runCommands(commands)
      val received    = events.collect { case LotReceived(l) => l.available + l.reserved }.sum
      assert(total(s) == received)
    }
  }

  test("INV-07: 引当に成功すると、出荷日に使える利用可能数量はちょうど要求数量だけ減る") {
    forAll(commandSequences, allocateCmd) { (commands, next) =>
      val (s, _) = runCommands(commands)
      (next, InventoryDecider.decide(s, next)) match
        case (Allocate(_, d, q), Right(es)) =>
          val after = es.toScala.foldLeft(s)(InventoryDecider.evolve)
          assert(Allocation.usableAvailable(after.lots, d) == Allocation.usableAvailable(s.lots, d) - q.value)
        case _                              => ()
    }
  }

  test("A-15: 引当の選び方は期限の昇順（FEFO）") {
    forAll(commandSequences) { commands =>
      var state = Stock(List[Lot]())
      commands.foreach { c =>
        InventoryDecider.decide(state, c) match
          case Right(es) =>
            es.toScala.foreach {
              case StockAllocated(_, _, picks) =>
                val expiries = picks.toScala.map(p => state.lots.toScala.find(_.id == p.lot).get.expiresOn.value)
                assert(expiries == expiries.sorted)
              case _                           => ()
            }
            state = es.toScala.foldLeft(state)(InventoryDecider.evolve)
          case Left(_)   => ()
      }
    }
  }

  test("decide の引当を evolve した結果は、allocate が返したロットと一致する（Stainless では未証明）") {
    forAll(commandSequences, allocateCmd) { (commands, next) =>
      val (s, _) = runCommands(commands)
      (next, InventoryDecider.decide(s, next)) match
        case (Allocate(_, d, q), Right(es)) =>
          val after = es.toScala.foldLeft(s)(InventoryDecider.evolve)
          assert(after == Stock(Allocation.allocate(s.lots, d, q.value)._1))
        case _                              => ()
    }
  }

  test("解放（性質）: 任意の状態で引当に成功したあと、その pick を解放すると、引当前の状態に戻る") {
    forAll(commandSequences, allocateCmd) { (commands, next) =>
      val (s, _) = runCommands(commands)
      (next, InventoryDecider.decide(s, next)) match
        case (Allocate(order, _, _), Right(es)) =>
          val picks = es.toScala.collectFirst { case StockAllocated(_, _, ps) => ps }.get
          val after = es.toScala.foldLeft(s)(InventoryDecider.evolve)
          assert(runCommands(Seq(Release(order, picks)), after)._1 == s)
        case _                                  => ()
    }
  }

  test("A-16: 足りないときは何も引かない（拒否したコマンドは状態を変えない）") {
    forAll(commandSequences, allocateCmd) { (commands, next) =>
      val (s, _) = runCommands(commands)
      if InventoryDecider.decide(s, next).isLeft then assert(runCommands(Seq(next), s)._1 == s)
    }
  }

  test("INV-13（予行）: 同じ初期状態とイベント列から replay した状態は、実際の状態と一致し、何度やっても同じ") {
    forAll(commandSequences) { commands =>
      val (s, events) = runCommands(commands)
      val log         = List(events*)
      val a           = InventoryDecider.replay(Stock(List[Lot]()), log)
      val b           = InventoryDecider.replay(Stock(List[Lot]()), log)
      assert(a == s && a == b)
    }
  }
