package bouquet.order

import stainless.collection.*
import stainless.lang.*

import OrderCommand.*
import OrderError.*
import OrderEvent.*
import OrderState.*

/** 受注の Decider。 */
object OrderDecider:

  /** event を state に適用できるか（evolve の事前条件）。 */
  def canApply(state: OrderState, event: OrderEvent): Boolean = state match
    case Initial    => event.isInstanceOf[OrderPlaced]
    case Placed(o)  => event match
        case OrderShipped(id) => id == o.id
        case _                => false
    case Shipped(_) => false

  /** events を順に適用できるか。 */
  def applicable(state: OrderState, events: List[OrderEvent]): Boolean = {
    events match
      case Nil()      => true
      case Cons(h, t) => canApply(state, h) && applicable(evolve(state, h), t)
  }

  def decide(state: OrderState, command: OrderCommand): Either[OrderError, List[OrderEvent]] = {
    command match
      case c: PlaceOrder => state match
          case Initial => Right(
              List[OrderEvent](
                OrderPlaced(
                  Order(
                    c.orderId,
                    c.customer,
                    c.product,
                    c.quantity,
                    c.destination,
                    c.deliveryDate,
                    Shipping.shipDate(c.deliveryDate)
                  )
                )
              )
            )
          case _       => Left(AlreadyPlaced(c.orderId))
      case Ship(id)      => state match
          case Initial    => Left(NotPlaced(id))
          case Placed(o)  =>
            if o.id == id then Right(List[OrderEvent](OrderShipped(id)))
            else Left(OrderIdMismatch(o.id, id))
          case Shipped(o) => if o.id == id then Left(AlreadyShipped(id)) else Left(OrderIdMismatch(o.id, id))
  }.ensuring(res =>
    res match
      case Right(es) => applicable(state, es)
      case Left(_)   => true
  )

  def evolve(state: OrderState, event: OrderEvent): OrderState = {
    require(canApply(state, event))
    (state, event) match
      case (Initial, OrderPlaced(o))    => Placed(o)
      case (Placed(o), OrderShipped(_)) => Shipped(o)
      case _                            => state
  }

  /** 履歴の再生。証明とテストのためだけに置く。 */
  def replay(state: OrderState, events: List[OrderEvent]): OrderState = {
    require(applicable(state, events))
    events match
      case Nil()      => state
      case Cons(h, t) => replay(evolve(state, h), t)
  }
