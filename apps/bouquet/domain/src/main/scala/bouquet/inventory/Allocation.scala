package bouquet.inventory

import stainless.collection.*
import stainless.lang.*

import bouquet.order.Day
import bouquet.product.Quantity

object Allocation:

  // article:begin usable-on
  /** 出荷日に使えるロットか（INV-06）。入荷済で、品質維持期限を過ぎていない。 */
  def usableOn(lot: Lot, shipDate: Day): Boolean =
    lot.arrivedOn.value <= shipDate.value && shipDate.value <= lot.expiresOn.value
  // article:end usable-on

  // article:begin total-of
  /** ロットの総量（利用可能 + 引当済）の合計。INV-07 の対象。 */
  def totalOf(lots: List[Lot]): BigInt = {
    lots match
      case Nil()      => BigInt(0)
      case Cons(l, t) => l.available + l.reserved + totalOf(t)
  }.ensuring(_ >= 0)
  // article:end total-of

  /** 出荷日に使えるロットの利用可能数量の合計。 */
  def usableAvailable(lots: List[Lot], shipDate: Day): BigInt = {
    lots match
      case Nil()      => BigInt(0)
      case Cons(l, t) => (if usableOn(l, shipDate) then l.available else BigInt(0)) + usableAvailable(t, shipDate)
  }.ensuring(_ >= 0)

  def unusable(lots: List[Lot], shipDate: Day): List[Lot] = lots.filter(l => !usableOn(l, shipDate))

  def containsLot(lots: List[Lot], id: LotId): Boolean = lots match
    case Nil()      => false
    case Cons(l, t) => l.id == id || containsLot(t, id)

  /** 期限の早いロットが前に来るように挿入する（FEFO のための並び。順序は証明の前提にしない。ADR 0004）。 */
  def insertByExpiry(lot: Lot, lots: List[Lot]): List[Lot] = {
    lots match
      case Nil()      => List(lot)
      case Cons(h, t) =>
        if lot.expiresOn.value <= h.expiresOn.value then Cons(lot, lots) else Cons(h, insertByExpiry(lot, t))
  }.ensuring(res => res.size == lots.size + 1 && totalOf(res) == totalOf(lots) + lot.available + lot.reserved)

  // article:begin reserve
  /** pick の分を、該当ロット（出荷日に使えるもの）の利用可能から引当済へ移す。足りなければ利用可能の範囲で移す（全域関数）。 */
  def reserve(lots: List[Lot], pick: Pick, shipDate: Day): List[Lot] = {
    lots match
      case Nil()      => Nil[Lot]()
      case Cons(l, t) =>
        if l.id == pick.lot && usableOn(l, shipDate) then
          val take = if pick.quantity.value <= l.available then pick.quantity.value else l.available
          Cons(Lot(l.id, l.item, l.available - take, l.reserved + take, l.arrivedOn, l.expiresOn), t)
        else Cons(l, reserve(t, pick, shipDate))
  }.ensuring(res =>
    totalOf(res) == totalOf(lots) && res.size == lots.size && unusable(res, shipDate) == unusable(lots, shipDate)
  )
  // article:end reserve

  def reservePicks(lots: List[Lot], picks: List[Pick], shipDate: Day): List[Lot] = {
    picks match
      case Nil()      => lots
      case Cons(p, t) => reservePicks(reserve(lots, p, shipDate), t, shipDate)
  }.ensuring(res =>
    totalOf(res) == totalOf(lots) && res.size == lots.size && unusable(res, shipDate) == unusable(lots, shipDate)
  )

  /** pick の分を、該当ロットの引当済から利用可能へ戻す。引当済より多ければ引当済の範囲で戻す（全域関数）。総量は変わらない。 */
  def release(lots: List[Lot], pick: Pick): List[Lot] = {
    lots match
      case Nil()      => Nil[Lot]()
      case Cons(l, t) =>
        if l.id == pick.lot then
          val back = if pick.quantity.value <= l.reserved then pick.quantity.value else l.reserved
          Cons(Lot(l.id, l.item, l.available + back, l.reserved - back, l.arrivedOn, l.expiresOn), t)
        else Cons(l, release(t, pick))
  }.ensuring(res => totalOf(res) == totalOf(lots) && res.size == lots.size)

  def releasePicks(lots: List[Lot], picks: List[Pick]): List[Lot] = {
    picks match
      case Nil()      => lots
      case Cons(p, t) => releasePicks(release(lots, p), t)
  }.ensuring(res => totalOf(res) == totalOf(lots) && res.size == lots.size)

  /** pick の分を、該当ロットの引当済から消費する（在庫から出ていく）。消費した数量を返す。引当済の範囲で消費する（全域関数）。 */
  def consume(lots: List[Lot], pick: Pick): (List[Lot], BigInt) = {
    lots match
      case Nil()      => (Nil[Lot](), BigInt(0))
      case Cons(l, t) =>
        if l.id == pick.lot then
          val took = if pick.quantity.value <= l.reserved then pick.quantity.value else l.reserved
          (Cons(Lot(l.id, l.item, l.available, l.reserved - took, l.arrivedOn, l.expiresOn), t), took)
        else
          val (rest, took) = consume(t, pick)
          (Cons(l, rest), took)
  }.ensuring(res =>
    res._1.size == lots.size && res._2 >= 0 && res._2 <= pick.quantity.value && totalOf(
      res._1
    ) == totalOf(lots) - res._2
  )

  /** picks をすべて消費する。消費した数量の合計を返す。 */
  def consumePicks(lots: List[Lot], picks: List[Pick]): (List[Lot], BigInt) = {
    picks match
      case Nil()      => (lots, BigInt(0))
      case Cons(p, t) =>
        val (after, took)  = consume(lots, p)
        val (rest, tookTl) = consumePicks(after, t)
        (rest, took + tookTl)
  }.ensuring(res =>
    res._1.size == lots.size && res._2 >= 0 && res._2 <= sumPicks(picks) && totalOf(res._1) == totalOf(lots) - res._2
  )

  def sumPicks(picks: List[Pick]): BigInt = {
    picks match
      case Nil()      => BigInt(0)
      case Cons(p, t) => p.quantity.value + sumPicks(t)
  }.ensuring(_ >= 0)

  /** 先頭のロットから順に need 個を利用可能から引当済へ移す。 */
  def allocate(lots: List[Lot], shipDate: Day, need: BigInt): (List[Lot], List[Pick]) = {
    require(need >= 0 && need <= usableAvailable(lots, shipDate))
    lots match
      case Nil()       => (Nil[Lot](), Nil[Pick]())
      case Cons(l, ls) =>
        if !usableOn(l, shipDate) || l.available == 0 || need == 0 then
          val (rest, picks) = allocate(ls, shipDate, need)
          (Cons(l, rest), picks)
        else
          val take          = if l.available >= need then need else l.available
          val moved         = Lot(l.id, l.item, l.available - take, l.reserved + take, l.arrivedOn, l.expiresOn)
          val (rest, picks) = allocate(ls, shipDate, need - take)
          (Cons(moved, rest), Cons(Pick(l.id, Quantity(take)), picks))
  }.ensuring(res =>
    totalOf(res._1) == totalOf(lots) &&
      res._1.size == lots.size &&
      sumPicks(res._2) == need &&
      usableAvailable(res._1, shipDate) == usableAvailable(lots, shipDate) - need &&
      unusable(res._1, shipDate) == unusable(lots, shipDate)
  )
