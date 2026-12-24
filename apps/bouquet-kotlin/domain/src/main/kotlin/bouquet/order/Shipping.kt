package bouquet.order

// article:begin day-model
/** ドメインの日付。1970-01-01 からの日数で表す。`Long` で表せない端（`Long.MIN_VALUE`）は、日として認めない。 */
@JvmInline
value class Day(val value: Long) {
    init {
        require(value >= MIN) { "日数は $MIN 以上でなければなりません" }
    }

    companion object {
        const val MIN: Long = Long.MIN_VALUE + 1
    }
}

/** 届け日：得意先が花束を受け取る日。前日（出荷日）が作れない最小の日は、届け日にできない。 */
@JvmInline
value class DeliveryDate(val day: Day) {
    init {
        require(day.value > Day.MIN) { "出荷日（前日）が作れない日は、届け日にできません" }
    }
}

/** 出荷日：花束を結束して出荷する日 */
@JvmInline
value class ShipDate(val day: Day)
// article:end day-model

object Shipping {
    // article:begin ship-date
    /** 届け日から出荷日を求める。INV-02（出典 BR-02）: 出荷日は届け日の前日である。 */
    fun shipDate(delivery: DeliveryDate): ShipDate = ShipDate(Day(delivery.day.value - 1))
    // article:end ship-date
}
