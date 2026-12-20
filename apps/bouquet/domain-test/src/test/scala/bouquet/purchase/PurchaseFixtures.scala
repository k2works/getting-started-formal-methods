package bouquet.purchase

import bouquet.inventory.Incoming
import bouquet.order.Day
import bouquet.product.{Item, ItemId, LeadTimeDays, PurchaseUnit, Quantity, ShelfLifeDays, SupplierId}
import stainless.collection.List
import stainless.lang.{Left, Right}

import PurchaseCommand.*

/** 発注のテストで使う値と、コマンド列の適用。 */
object PurchaseFixtures:

  def item(unit: Int, leadTime: Int, shelfLife: Int = 5): Item = Item(
    ItemId(BigInt(1)),
    ShelfLifeDays(BigInt(shelfLife)),
    PurchaseUnit(BigInt(unit)),
    LeadTimeDays(BigInt(leadTime)),
    SupplierId(BigInt(7))
  )

  def place(id: Int, it: Item, quantity: Int, orderedOn: Int, expectedOn: Int): PlaceOrder = PlaceOrder(
    PurchaseOrderId(BigInt(id)),
    it,
    Quantity(BigInt(quantity)),
    Day(BigInt(orderedOn)),
    Day(BigInt(expectedOn))
  )

  def arrive(id: Int, on: Int): RegisterArrival = RegisterArrival(PurchaseOrderId(BigInt(id)), Day(BigInt(on)))

  /** コマンド列を順に decide → evolve で適用する。拒否されたコマンドは無視する。 */
  def runAll(commands: Seq[PurchaseCommand], start: List[PurchaseOrder] = List[PurchaseOrder]()): List[PurchaseOrder] =
    commands.foldLeft(start) { (state, command) =>
      PurchaseDecider.decide(state, command) match
        case Right(es) => es.toScala.foldLeft(state)(PurchaseDecider.evolve)
        case Left(_)   => state
    }
