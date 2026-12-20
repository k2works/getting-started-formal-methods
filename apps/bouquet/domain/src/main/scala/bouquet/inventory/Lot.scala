package bouquet.inventory

import stainless.collection.*
import stainless.lang.*

import bouquet.order.Day
import bouquet.product.{ItemId, Quantity}

final case class LotId(value: BigInt)

/** ロット：同じ入荷で入った単品の数量のまとまり。
  *
  * INV-01: 数量（利用可能・引当済）は負にならない。入荷日は品質維持期限を超えない。
  */
final case class Lot(id: LotId, item: ItemId, available: BigInt, reserved: BigInt, arrivedOn: Day, expiresOn: Day):
  require(available >= 0 && reserved >= 0 && arrivedOn.value <= expiresOn.value)

/** どのロットから何個引き当てたか。 */
final case class Pick(lot: LotId, quantity: Quantity)

object Allocation:

  /** 出荷日に使えるロットか（INV-06）。入荷済で、品質維持期限を過ぎていない。 */
  def usableOn(lot: Lot, shipDate: Day): Boolean =
    lot.arrivedOn.value <= shipDate.value && shipDate.value <= lot.expiresOn.value

  /** ロットの総量（利用可能 + 引当済）の合計。INV-07 の対象。 */
  def totalOf(lots: List[Lot]): BigInt = {
    lots match
      case Nil()      => BigInt(0)
      case Cons(l, t) => l.available + l.reserved + totalOf(t)
  }.ensuring(_ >= 0)

  /** 出荷日に使えるロットの利用可能数量の合計。 */
  def usableAvailable(lots: List[Lot], shipDate: Day): BigInt = {
    lots match
      case Nil()      => BigInt(0)
      case Cons(l, t) => (if usableOn(l, shipDate) then l.available else BigInt(0)) + usableAvailable(t, shipDate)
  }.ensuring(_ >= 0)

  def unusable(lots: List[Lot], shipDate: Day): List[Lot] = lots.filter(l => !usableOn(l, shipDate))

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
