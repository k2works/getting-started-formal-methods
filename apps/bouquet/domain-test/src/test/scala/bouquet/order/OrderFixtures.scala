package bouquet.order

import bouquet.product.{ProductId, Quantity}
import stainless.collection.List
import stainless.lang.{Left, Right}

import OrderCommand.*
import OrderEvent.*
import OrderState.*

/** 受注のテストで使う値と、コマンド列の適用。 */
object OrderFixtures:

  def place(orderId: Int = 1, quantity: Int = 3, deliveryDay: Int = 20000): PlaceOrder = PlaceOrder(
    OrderId(BigInt(orderId)),
    CustomerId(BigInt(5)),
    ProductId(BigInt(7)),
    Quantity(BigInt(quantity)),
    DestinationId(BigInt(9)),
    DeliveryDate(Day(BigInt(deliveryDay)))
  )

  def orderOf(c: PlaceOrder): Order = Order(
    c.orderId,
    c.customer,
    c.product,
    c.quantity,
    c.destination,
    c.deliveryDate,
    ShipDate(Day(c.deliveryDate.day.value - 1))
  )

  def placed(c: PlaceOrder = place()): OrderState = Placed(orderOf(c))

  /** コマンド列を順に decide → evolve で適用し、状態と、これまでに出たイベントを返す。拒否されたコマンドは無視する。 */
  def runCommands(commands: Seq[OrderCommand], start: OrderState = Initial): (OrderState, Seq[OrderEvent]) =
    commands.foldLeft((start, Seq.empty[OrderEvent])) { case ((state, events), command) =>
      OrderDecider.decide(state, command) match
        case Right(es) =>
          val next = es.toScala.foldLeft(state)((s, e) => OrderDecider.evolve(s, e))
          (next, events ++ es.toScala)
        case Left(_)   => (state, events)
    }
