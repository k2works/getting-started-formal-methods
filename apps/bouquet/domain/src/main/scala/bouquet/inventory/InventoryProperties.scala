package bouquet.inventory

import stainless.collection.*
import stainless.lang.*

import bouquet.order.Day
import bouquet.product.Quantity

import Allocation.*
import InventoryCommand.*
import InventoryEvent.*

/** 在庫の Decider の性質（補題）。Stainless が Valid にする。 */
object InventoryProperties:

  // article:begin allocation-keeps-total
  /** INV-07：引当のイベントを適用しても、ロットの総量（利用可能 + 引当済）は変わらない。件数も変わらない。 */
  def allocationKeepsTotal(stock: Stock, orderId: bouquet.order.OrderId, shipDate: Day, picks: List[Pick]): Boolean = {
    val after = InventoryDecider.evolve(stock, StockAllocated(orderId, shipDate, picks))
    totalOf(after.lots) == totalOf(stock.lots) && after.lots.size == stock.lots.size
  }.holds
  // article:end allocation-keeps-total

  /** INV-06：引当のイベントを適用しても、出荷日に使えないロットは 1 つも変わらない。 */
  def allocationLeavesUnusableLots(
      stock: Stock,
      orderId: bouquet.order.OrderId,
      shipDate: Day,
      picks: List[Pick]
  ): Boolean = {
    val after = InventoryDecider.evolve(stock, StockAllocated(orderId, shipDate, picks))
    unusable(after.lots, shipDate) == unusable(stock.lots, shipDate)
  }.holds

  /** 入荷：重複でなければ、総量は入荷したロットの分だけ増える。 */
  def receiveAddsLotTotal(stock: Stock, lot: Lot): Boolean = {
    InventoryDecider.decide(stock, ReceiveLot(lot)) match
      case Right(es) =>
        totalOf(InventoryDecider.replay(stock, es).lots) == totalOf(stock.lots) + lot.available + lot.reserved
      case Left(_)   => containsLot(stock.lots, lot.id)
  }.holds

  /** 引当の判断：Right のとき、引当は要求数量ちょうどで、出荷日に使える利用可能数量で足りている。Left のとき足りていない。 */
  def allocateDecision(stock: Stock, orderId: bouquet.order.OrderId, shipDate: Day, amount: Quantity): Boolean = {
    InventoryDecider.decide(stock, Allocate(orderId, shipDate, amount)) match
      case Right(Cons(StockAllocated(id, d, picks), Nil())) =>
        id == orderId && d == shipDate && sumPicks(picks) == amount.value &&
        usableAvailable(stock.lots, shipDate) >= amount.value
      case Right(_)                                         => false
      case Left(_)                                          => usableAvailable(stock.lots, shipDate) < amount.value
  }.holds

  /** 引当のイベントだけの列か。 */
  def onlyAllocations(events: List[InventoryEvent]): Boolean = events match
    case Nil()                            => true
    case Cons(StockAllocated(_, _, _), t) => onlyAllocations(t)
    case Cons(_, _)                       => false

  /** INV-07（履歴全体）：引当のイベント列を再生しても、総量は変わらない。 */
  def replayAllocationsKeepsTotal(stock: Stock, events: List[InventoryEvent]): Boolean = {
    require(onlyAllocations(events))
    events match
      case Nil()      => true
      case Cons(h, t) => replayAllocationsKeepsTotal(InventoryDecider.evolve(stock, h), t)
  }.ensuring(_ => totalOf(InventoryDecider.replay(stock, events).lots) == totalOf(stock.lots))
