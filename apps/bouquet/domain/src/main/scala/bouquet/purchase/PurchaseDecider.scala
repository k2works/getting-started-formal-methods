package bouquet.purchase

import stainless.collection.*
import stainless.lang.*

import bouquet.order.Day
import bouquet.product.{Item, LeadTimeDays, PurchaseUnit, Quantity}

sealed trait PurchaseCommand
object PurchaseCommand:
  /** 発注の登録。`Item` は呼び出し側が引いて渡す（A-24）。数量・日付は値オブジェクトで受ける。 */
  case class PlaceOrder(id: PurchaseOrderId, item: Item, quantity: Quantity, orderedOn: Day, expectedOn: Day)
      extends PurchaseCommand
  case class RegisterArrival(orderId: PurchaseOrderId, arrivedOn: Day) extends PurchaseCommand

sealed trait PurchaseEvent
object PurchaseEvent:
  case class OrderPlaced(order: PurchaseOrder)                                               extends PurchaseEvent
  case class ArrivalRegistered(orderId: PurchaseOrderId, arrivedOn: Day, quantity: Quantity) extends PurchaseEvent

sealed trait PurchaseError
object PurchaseError:
  case class DuplicateOrder(id: PurchaseOrderId)                               extends PurchaseError
  case class QuantityNotMultipleOfUnit(unit: PurchaseUnit, quantity: Quantity) extends PurchaseError
  case class ExpectedBeforeLeadTime(earliest: Day)                             extends PurchaseError
  case class UnknownOrder(id: PurchaseOrderId)                                 extends PurchaseError
  case class AlreadyReceived(id: PurchaseOrderId)                              extends PurchaseError
  case class ArrivalBeforeOrder(orderedOn: Day, arrivedOn: Day)                extends PurchaseError

/** 発注と入荷の Decider。evolve は全域関数（ADR 0004 の形。不変条件は PurchaseOrder の require が守る）。 */
object PurchaseDecider:
  import PurchaseCommand.*
  import PurchaseError.*
  import PurchaseEvent.*

  // article:begin is-multiple
  /** INV-04: 数量は購入単位の倍数。 */
  def isMultiple(quantity: Quantity, unit: PurchaseUnit): Boolean = quantity.value % unit.value == 0
  // article:end is-multiple

  // article:begin meets-lead-time
  /** INV-05: 入荷予定日は発注日 + リードタイム以降。 */
  def meetsLeadTime(orderedOn: Day, expectedOn: Day, leadTime: LeadTimeDays): Boolean =
    expectedOn.value >= orderedOn.value + leadTime.value
  // article:end meets-lead-time

  def exists(state: List[PurchaseOrder], id: PurchaseOrderId): Boolean = {
    state match
      case Nil()      => false
      case Cons(h, t) => h.id == id || exists(t, id)
  }

  def find(state: List[PurchaseOrder], id: PurchaseOrderId): Option[PurchaseOrder] = {
    state match
      case Nil()      => None()
      case Cons(h, t) => if h.id == id then Some(h) else find(t, id)
  }.ensuring(res => res.isDefined == exists(state, id))

  // article:begin place-order
  /** 発注の登録の検査。INV-04・05 を満たすときだけ受理し、満たすなら必ず受理する（過剰に拒否しない）。 */
  def placeOrder(c: PlaceOrder): Either[PurchaseError, PurchaseOrder] = {
    val item = c.item
    if !isMultiple(c.quantity, item.purchaseUnit) then Left(QuantityNotMultipleOfUnit(item.purchaseUnit, c.quantity))
    else if !meetsLeadTime(c.orderedOn, c.expectedOn, item.leadTime) then
      Left(ExpectedBeforeLeadTime(Day(c.orderedOn.value + item.leadTime.value)))
    else
      Right(
        PurchaseOrder(
          c.id,
          item.id,
          item.supplier,
          c.quantity,
          item.purchaseUnit,
          item.leadTime,
          c.orderedOn,
          c.expectedOn,
          PurchaseStatus.Ordered
        )
      )
  }.ensuring(res =>
    res.isRight == (isMultiple(c.quantity, c.item.purchaseUnit) && meetsLeadTime(
      c.orderedOn,
      c.expectedOn,
      c.item.leadTime
    )) &&
      (res match
        case Right(o) => isMultiple(o.quantity, o.unit) && meetsLeadTime(o.orderedOn, o.expectedOn, o.leadTime) &&
          o.status == PurchaseStatus.Ordered
        case Left(_)  => true)
  )
  // article:end place-order

  def decide(state: List[PurchaseOrder], command: PurchaseCommand): Either[PurchaseError, List[PurchaseEvent]] = {
    command match
      case c: PlaceOrder      =>
        if exists(state, c.id) then Left(DuplicateOrder(c.id))
        else
          placeOrder(c) match
            case Right(o) => Right(List[PurchaseEvent](OrderPlaced(o)))
            case Left(e)  => Left(e)
      case c: RegisterArrival => find(state, c.orderId) match
          case None()  => Left(UnknownOrder(c.orderId))
          case Some(o) => o.status match
              case PurchaseStatus.Received(_) => Left(AlreadyReceived(c.orderId))
              case PurchaseStatus.Ordered     =>
                if c.arrivedOn.value < o.orderedOn.value then Left(ArrivalBeforeOrder(o.orderedOn, c.arrivedOn))
                else Right(List[PurchaseEvent](ArrivalRegistered(c.orderId, c.arrivedOn, o.quantity)))
  }.ensuring(res =>
    res match
      case Right(Cons(OrderPlaced(o), Nil())) =>
        isMultiple(o.quantity, o.unit) && meetsLeadTime(o.orderedOn, o.expectedOn, o.leadTime)
      case _                                  => true
  )

  /** 入荷済にする。同じ id の `Ordered` の発注だけを書き換える。 */
  def markReceived(orders: List[PurchaseOrder], id: PurchaseOrderId, on: Day): List[PurchaseOrder] = {
    orders match
      case Nil()      => Nil[PurchaseOrder]()
      case Cons(h, t) =>
        val next = h.status match
          case PurchaseStatus.Ordered if h.id == id => h.copy(status = PurchaseStatus.Received(on))
          case _                                    => h
        Cons(next, markReceived(t, id, on))
  }.ensuring(res => res.size == orders.size && totalQuantity(res) == totalQuantity(orders))

  /** 発注数量の合計（INV-04 の数量が evolve で変わらないことの確認に使う）。 */
  def totalQuantity(orders: List[PurchaseOrder]): BigInt = {
    orders match
      case Nil()      => BigInt(0)
      case Cons(h, t) => h.quantity.value + totalQuantity(t)
  }.ensuring(_ >= 0)

  def evolve(state: List[PurchaseOrder], event: PurchaseEvent): List[PurchaseOrder] = {
    event match
      case OrderPlaced(o)               => Cons(o, state)
      case ArrivalRegistered(id, on, _) => markReceived(state, id, on)
  }
