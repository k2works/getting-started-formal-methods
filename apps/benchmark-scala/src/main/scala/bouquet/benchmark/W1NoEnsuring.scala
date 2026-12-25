package bouquet.benchmark

import stainless.collection.{Cons, Nil, List as SList}

import bouquet.inventory.{Allocation, Lot, Pick}
import bouquet.order.Day
import bouquet.product.Quantity

/** 参考値：公開済みの `Allocation.allocate` と同じアルゴリズムから、`require`・`ensuring`（Stainless の証明のための記述）だけを外したもの。
  *
  * 目的は、「Scala 版が遅いのは、`ensuring` が実行時にも評価されるから」という仮説を確かめること。
  * 採点には使わない（採点は公開済みのコードの値。計画の採点式を参照）。
  * 本体（[[Allocation.allocate]]）は変えず、ベンチ側に置く。出力ハッシュが本体と一致することを W1HashSpec が確かめる。
  */
object W1NoEnsuring:
  // article:begin no-ensuring
  def allocate(lots: SList[Lot], shipDate: Day, need: BigInt): (SList[Lot], SList[Pick]) =
    lots match
      case Nil()       => (Nil[Lot](), Nil[Pick]())
      case Cons(l, ls) =>
        if !Allocation.usableOn(l, shipDate) || l.available == 0 || need == 0 then
          val (rest, picks) = allocate(ls, shipDate, need)
          (Cons(l, rest), picks)
        else
          val take          = if l.available >= need then need else l.available
          val moved         = Lot(l.id, l.item, l.available - take, l.reserved + take, l.arrivedOn, l.expiresOn)
          val (rest, picks) = allocate(ls, shipDate, need - take)
          (Cons(moved, rest), Cons(Pick(l.id, Quantity(take)), picks))
  // article:end no-ensuring
