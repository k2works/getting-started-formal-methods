package bouquet.concurrency

import arrow.core.Either
import bouquet.inventory.InventoryCommand
import bouquet.inventory.InventoryDecider
import bouquet.inventory.Stock

/**
 * 共有の在庫。引当は「いまの在庫を読む → decide → evolve → 書く」の 3 手。
 * 3 手の間に別の処理が書くと、同じ在庫に 2 つの引当が通る（二重引当。INV-10、SPIN の S-01）。
 */
class NaiveStockStore(initial: Stock) {
    private var stock: Stock = initial

    // article:begin naive-allocate
    /** 排他なし。読んでから書くまでの間に、別の処理が書ける。引当できたら true。 */
    fun allocate(command: InventoryCommand): Boolean {
        val seen = stock
        return when (val r = InventoryDecider.decide(seen, command)) {
            is Either.Left -> false
            is Either.Right -> {
                stock = r.value.fold(seen) { s, e -> InventoryDecider.evolve(s, e) }
                true
            }
        }
    }
    // article:end naive-allocate

    fun current(): Stock = stock
}

/** 排他あり。読み書きの 3 手を、1 つのロックの中で行う。 */
class LockedStockStore(initial: Stock) {
    private var stock: Stock = initial

    // article:begin locked-allocate
    @Synchronized
    fun allocate(command: InventoryCommand): Boolean = when (val r = InventoryDecider.decide(stock, command)) {
        is Either.Left -> false
        is Either.Right -> {
            stock = r.value.fold(stock) { s, e -> InventoryDecider.evolve(s, e) }
            true
        }
    }
    // article:end locked-allocate

    @Synchronized
    fun current(): Stock = stock
}

/**
 * 2 つの単品（花 A・花 B）の在庫を、まとめて引き当てる（受注の花束は、複数の花材からできる）。
 * 2 つのロックを取る順序が処理ごとに違うと、行き詰まる（SPIN の S-03）。[ordered] が真なら、どの処理も A → B の順に取る。
 */
class TwoItemStore(a: Stock, b: Stock, private val ordered: Boolean) {
    private val lockA = Any()
    private val lockB = Any()
    private var stockA = a
    private var stockB = b

    /** 花 A を先に、花 B を後にロックして、両方を引き当てる。両方できたときだけ true（どちらかが足りなければ何も変えない）。 */
    fun allocateAThenB(a: InventoryCommand, b: InventoryCommand): Boolean = synchronized(lockA) {
        synchronized(lockB) { allocateBoth(a, b) }
    }

    // article:begin lock-order
    /** 別の処理。[ordered] でなければ、花 B を先にロックする。これが、ロックの順序の食い違い。 */
    fun allocateOtherOrder(a: InventoryCommand, b: InventoryCommand): Boolean =
        if (ordered) allocateAThenB(a, b) else synchronized(lockB) { synchronized(lockA) { allocateBoth(a, b) } }
    // article:end lock-order

    private fun allocateBoth(a: InventoryCommand, b: InventoryCommand): Boolean {
        val ra = InventoryDecider.decide(stockA, a)
        val rb = InventoryDecider.decide(stockB, b)
        if (ra !is Either.Right || rb !is Either.Right) return false
        stockA = ra.value.fold(stockA) { s, e -> InventoryDecider.evolve(s, e) }
        stockB = rb.value.fold(stockB) { s, e -> InventoryDecider.evolve(s, e) }
        return true
    }
}
