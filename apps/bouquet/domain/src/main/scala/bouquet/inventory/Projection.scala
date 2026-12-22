package bouquet.inventory

import stainless.collection.*
import stainless.lang.*

import bouquet.order.Day
import bouquet.product.Quantity

/** 入荷予定（発注。unit-purchase が決める）。 */
final case class Incoming(day: Day, quantity: Quantity)

/** 出庫予定（受注の出荷日と、商品構成から求めた単品の数量）。引当済の受注も含める（A-20）。 */
final case class Outgoing(day: Day, quantity: Quantity)

/** 在庫推移：保存せず、在庫・入荷予定・出庫予定から導出する。INV-12。 */
object Projection:

  // article:begin planned-in
  /** day 以前に入荷予定日が来る数量。 */
  def plannedIn(incoming: List[Incoming], day: Day): BigInt = {
    incoming match
      case Nil()      => BigInt(0)
      case Cons(i, t) => (if i.day.value <= day.value then i.quantity.value else BigInt(0)) + plannedIn(t, day)
  }.ensuring(_ >= 0)
  // article:end planned-in

  /** day 以前に出荷日が来る数量。 */
  def plannedOut(outgoing: List[Outgoing], day: Day): BigInt = {
    outgoing match
      case Nil()      => BigInt(0)
      case Cons(o, t) => (if o.day.value <= day.value then o.quantity.value else BigInt(0)) + plannedOut(t, day)
  }.ensuring(_ >= 0)

  /** day までに品質維持期限を過ぎる在庫（期限の翌日に廃棄対象になる。引当済は出荷で使うので含めない。A-20）。 */
  def plannedExpiry(lots: List[Lot], day: Day): BigInt = {
    lots match
      case Nil()      => BigInt(0)
      case Cons(l, t) => (if l.expiresOn.value < day.value then l.available else BigInt(0)) + plannedExpiry(t, day)
  }.ensuring(_ >= 0)

  // article:begin projected-stock
  /** 任意の日の予定在庫 = 現在の在庫 + 入荷予定 − 出庫予定 − 廃棄予定（INV-12）。負になりうる（A-19）。 */
  def projectedStock(stock: Stock, incoming: List[Incoming], outgoing: List[Outgoing], day: Day): BigInt =
    Allocation.totalOf(stock.lots) + plannedIn(incoming, day) - plannedOut(outgoing, day) - plannedExpiry(
      stock.lots,
      day
    )
  // article:end projected-stock

  /** ちょうど day に入荷予定日が来る数量。 */
  def arrivingOn(incoming: List[Incoming], day: Day): BigInt = {
    incoming match
      case Nil()      => BigInt(0)
      case Cons(i, t) => (if i.day.value == day.value then i.quantity.value else BigInt(0)) + arrivingOn(t, day)
  }.ensuring(_ >= 0)

  /** ちょうど day に出荷日が来る数量。 */
  def leavingOn(outgoing: List[Outgoing], day: Day): BigInt = {
    outgoing match
      case Nil()      => BigInt(0)
      case Cons(o, t) => (if o.day.value == day.value then o.quantity.value else BigInt(0)) + leavingOn(t, day)
  }.ensuring(_ >= 0)

  /** 品質維持期限が day の前日（翌日に廃棄対象になる）在庫。 */
  def expiringAfter(lots: List[Lot], day: Day): BigInt = {
    lots match
      case Nil()      => BigInt(0)
      case Cons(l, t) => (if l.expiresOn.value + 1 == day.value then l.available else BigInt(0)) + expiringAfter(t, day)
  }.ensuring(_ >= 0)

  // article:begin planned-in-step
  /** 帰納の補題：入荷予定の累計は、1 日進めるとその日の入荷の分だけ増える。 */
  def plannedInStep(incoming: List[Incoming], day: Day): Boolean = {
    incoming match
      case Nil()      => true
      case Cons(_, t) => plannedInStep(t, day)
  }.ensuring(_ =>
    plannedIn(incoming, Day(day.value + 1)) == plannedIn(incoming, day) + arrivingOn(incoming, Day(day.value + 1))
  )
  // article:end planned-in-step

  /** 帰納の補題：出庫予定の累計は、1 日進めるとその日の出庫の分だけ増える。 */
  def plannedOutStep(outgoing: List[Outgoing], day: Day): Boolean = {
    outgoing match
      case Nil()      => true
      case Cons(_, t) => plannedOutStep(t, day)
  }.ensuring(_ =>
    plannedOut(outgoing, Day(day.value + 1)) == plannedOut(outgoing, day) + leavingOn(outgoing, Day(day.value + 1))
  )

  /** 帰納の補題：廃棄予定の累計は、1 日進めると期限の翌日が来た在庫の分だけ増える。 */
  def plannedExpiryStep(lots: List[Lot], day: Day): Boolean = {
    lots match
      case Nil()      => true
      case Cons(_, t) => plannedExpiryStep(t, day)
  }.ensuring(_ =>
    plannedExpiry(lots, Day(day.value + 1)) == plannedExpiry(lots, day) + expiringAfter(lots, Day(day.value + 1))
  )

  // article:begin projection-step
  /** 1 日進めたときの増分（INV-12 の漸化式）。day の予定在庫 + その日の入荷 − 出庫 − 廃棄 = 翌日の予定在庫。 */
  def projectionStep(stock: Stock, incoming: List[Incoming], outgoing: List[Outgoing], day: Day): Unit = {
    plannedInStep(incoming, day)
    plannedOutStep(outgoing, day)
    plannedExpiryStep(stock.lots, day)
    ()
  }.ensuring(_ =>
    projectedStock(stock, incoming, outgoing, Day(day.value + 1)) ==
      projectedStock(stock, incoming, outgoing, day) + arrivingOn(incoming, Day(day.value + 1)) -
      leavingOn(outgoing, Day(day.value + 1)) - expiringAfter(stock.lots, Day(day.value + 1))
  )
  // article:end projection-step
