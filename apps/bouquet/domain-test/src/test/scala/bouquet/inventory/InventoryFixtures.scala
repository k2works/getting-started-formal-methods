package bouquet.inventory

import bouquet.order.{Day, OrderId}
import bouquet.product.{ItemId, Quantity}
import stainless.collection.List
import stainless.lang.{Left, Right}

import InventoryCommand.*
import InventoryEvent.*

/** 在庫のテストで使う値と、コマンド列の適用。 */
object InventoryFixtures:

  val item: ItemId = ItemId(BigInt(1))

  def lot(id: Int, available: Int, expiresOn: Int, arrivedOn: Int = 0, reserved: Int = 0): Lot =
    Lot(LotId(BigInt(id)), item, BigInt(available), BigInt(reserved), Day(BigInt(arrivedOn)), Day(BigInt(expiresOn)))

  def stock(lots: Lot*): Stock = lots.foldLeft(Stock(List[Lot]()))((s, l) => InventoryDecider.evolve(s, LotReceived(l)))

  def allocate(order: Int, shipDate: Int, quantity: Int): Allocate =
    Allocate(OrderId(BigInt(order)), Day(BigInt(shipDate)), Quantity(BigInt(quantity)))

  /** コマンド列を順に decide → evolve で適用し、状態と、これまでに出たイベントを返す。拒否されたコマンドは無視する。 */
  def runCommands(commands: Seq[InventoryCommand], start: Stock = Stock(List[Lot]())): (Stock, Seq[InventoryEvent]) =
    commands.foldLeft((start, Seq.empty[InventoryEvent])) { case ((state, events), command) =>
      InventoryDecider.decide(state, command) match
        case Right(es) => (es.toScala.foldLeft(state)((s, e) => InventoryDecider.evolve(s, e)), events ++ es.toScala)
        case Left(_)   => (state, events)
    }

  def total(s: Stock): BigInt = Allocation.totalOf(s.lots)
