package bouquet.product

import stainless.collection.*
import stainless.lang.*

/** 商品構成の 1 行：単品と、花束 1 個に必要な数量。 */
final case class CompositionLine(item: ItemId, quantity: Quantity)

/** 商品構成。BR-04: 商品（花束）は、単品と数量の組合せとして事前に定義する。
  *
  * 仮定 A-4・A-5: 構成は空にできず、同じ単品は 1 回だけ出る。
  */
final case class Composition(product: ProductId, lines: List[CompositionLine]):
  require(lines.nonEmpty && Composition.findDuplicate(lines).isEmpty)

object Composition:

  /** 最初に重複して現れる単品。無ければ None。 */
  def findDuplicate(lines: List[CompositionLine]): Option[ItemId] = {
    lines match
      case Nil()      => None[ItemId]()
      case Cons(h, t) => if containsItem(t, h.item) then Some(h.item) else findDuplicate(t)
  }

  def containsItem(lines: List[CompositionLine], item: ItemId): Boolean = {
    lines match
      case Nil()      => false
      case Cons(h, t) => h.item == item || containsItem(t, item)
  }

  def from(product: ProductId, lines: List[CompositionLine]): Either[ProductError, Composition] =
    if lines.isEmpty then Left(ProductError.EmptyComposition)
    else
      findDuplicate(lines) match
        case Some(item) => Left(ProductError.DuplicateItem(item))
        case None()     => Right(Composition(product, lines))

  /** 構成の行の数量の合計。 */
  def totalQuantity(lines: List[CompositionLine]): BigInt = {
    lines match
      case Nil()      => BigInt(0)
      case Cons(h, t) => h.quantity.value + totalQuantity(t)
  }.ensuring(_ >= 0)

  /** 行の単品の並び。 */
  def itemIds(lines: List[CompositionLine]): List[ItemId] = {
    lines match
      case Nil()      => Nil[ItemId]()
      case Cons(h, t) => Cons(h.item, itemIds(t))
  }

  // article:begin scale
  /** 各行の数量を花束の個数倍にする。 */
  def scale(lines: List[CompositionLine], bouquets: Quantity): List[CompositionLine] = {
    lines match
      case Nil()      => Nil[CompositionLine]()
      case Cons(h, t) => Cons(CompositionLine(h.item, Quantity(h.quantity.value * bouquets.value)), scale(t, bouquets))
  }.ensuring(res =>
    res.size == lines.size &&
      itemIds(res) == itemIds(lines) &&
      totalQuantity(res) == totalQuantity(lines) * bouquets.value
  )
  // article:end scale

  /** 花束を bouquets 個作るために必要な単品ごとの数量。 */
  def requiredItems(composition: Composition, bouquets: Quantity): List[CompositionLine] =
    scale(composition.lines, bouquets)
