package bouquet.order

import stainless.collection.*
import stainless.lang.*

import OrderCommand.*
import OrderEvent.*
import OrderState.*

/** 受注の Decider の性質（補題）。Stainless が Valid にする。 */
object OrderProperties:

  /** INV-02・INV-03・BR-01：受付が成功したときの受注は、コマンドの商品・数量・届け先を 1 つずつ持ち、出荷日は届け日の前日である。 */
  def placeOrderKeepsInvariants(state: OrderState, c: PlaceOrder): Boolean = {
    OrderDecider.decide(state, c) match
      case Right(Cons(OrderPlaced(o), Nil())) => state == Initial &&
        o.product == c.product &&
        o.quantity == c.quantity &&
        o.destination == c.destination &&
        o.shipDate.day.value + 1 == o.deliveryDate.day.value
      case Right(_)                           => false
      case Left(_)                            => true
  }.holds

  // article:begin only-placed-can-ship
  /** INV-09（前半）：出荷できるのは受注済の受注だけである。 */
  def onlyPlacedCanShip(state: OrderState, id: OrderId): Boolean = {
    OrderDecider.decide(state, Ship(id)) match
      case Right(_) => state match
          case Placed(_) => true
          case _         => false
      case Left(_)  => true
  }.holds
  // article:end only-placed-can-ship

  // article:begin no-reship
  /** INV-09（後半の 1 手分）：出荷した直後の状態に、もう一度 Ship は通らない。 */
  def noReshipRightAfterShip(order: Order): Boolean = {
    OrderDecider.decide(Placed(order), Ship(order.id)) match
      case Right(es) => OrderDecider.applicable(Placed(order), es) &&
        OrderDecider.decide(OrderDecider.replay(Placed(order), es), Ship(order.id)).isLeft
      case Left(_)   => true
  }.holds
  // article:end no-reship

  // article:begin shipped-count
  def shippedCount(events: List[OrderEvent]): BigInt = {
    events match
      case Nil()                    => BigInt(0)
      case Cons(OrderShipped(_), t) => BigInt(1) + shippedCount(t)
      case Cons(_, t)               => shippedCount(t)
  }.ensuring(_ >= 0)

  /** 状態から先に出荷されうる回数の上限。 */
  def shipBudget(state: OrderState): BigInt = state match
    case Initial    => BigInt(1)
    case Placed(_)  => BigInt(1)
    case Shipped(_) => BigInt(0)
  // article:end shipped-count

  // article:begin shipped-at-most-once
  /** INV-09（履歴全体）：適用できるイベント列の中の OrderShipped は、状態に応じた上限（初期・受注済は 1、出荷済は 0）を超えない。 */
  def shippedAtMostOnce(state: OrderState, events: List[OrderEvent]): Boolean = {
    require(OrderDecider.applicable(state, events))
    events match
      case Nil()      => true
      case Cons(h, t) => shippedAtMostOnce(OrderDecider.evolve(state, h), t)
    shippedCount(events) <= shipBudget(state)
  }.holds
  // article:end shipped-at-most-once

  // article:begin shipped-rejects-date-change
  /** INV-08：出荷済の受注には、どの届け日変更も通らない（足りる場合でも）。 */
  def shippedOrderRejectsDateChange(order: Order, c: ChangeDeliveryDate): Boolean = {
    OrderDecider.decide(Shipped(order), c).isLeft
  }.holds
  // article:end shipped-rejects-date-change

  // article:begin date-change-only-when-stock-enough
  /** INV-11：届け日変更が通るのは、変更後の出荷日に花材が足りる場合だけ。通ったあとの出荷日は新しい届け日の前日。 */
  def changeDateOnlyWhenStockEnough(state: OrderState, c: ChangeDeliveryDate): Boolean = {
    OrderDecider.decide(state, c) match
      case Right(Cons(DeliveryDateChanged(_, nd, ns), Nil())) => c.stockEnough &&
        nd == c.newDate &&
        ns.day.value + 1 == nd.day.value
      case Right(_)                                           => false
      case Left(_)                                            => true
  }.holds
  // article:end date-change-only-when-stock-enough

  /** 届け日変更は、受注の商品・数量・届け先・識別子を変えない（BR-01、INV-03）。 */
  def changeDateKeepsOrderIdentity(order: Order, e: DeliveryDateChanged): Boolean = {
    require(OrderDecider.canApply(Placed(order), e))
    OrderDecider.evolve(Placed(order), e) match
      case Placed(o) => o.id == order.id && o.product == order.product && o.quantity == order.quantity &&
        o.destination == order.destination && o.shipDate.day.value + 1 == o.deliveryDate.day.value
      case _         => false
  }.holds
