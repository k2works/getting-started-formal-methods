package bouquet.benchmark

import bouquet.inventory.Allocation
import bouquet.inventory.Lot
import bouquet.inventory.LotId
import bouquet.inventory.Pick
import bouquet.order.Day
import bouquet.product.ItemId
import java.io.File
import java.security.MessageDigest

/**
 * 三言語比較編の W1（FEFO 引当）。ドメインの `Allocation.allocate` を、共通入力で呼ぶだけの薄い殻。
 * ドメインのコードは変更しない。
 */
object W1 {
    class Input(val day: Day, val need: Long, val lots: List<Lot>)

    class Output(val lots: List<Lot>, val picks: List<Pick>)

    /** 共通入力の置き場（apps/benchmark-data）。Gradle のテスト・ベンチは、各モジュールのディレクトリで動く */
    private fun dataDir(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "benchmark-data")
            if (candidate.isDirectory) return candidate
            dir = dir.parentFile
        }
        error("apps/benchmark-data が見つかりません（node ops/scripts/benchmark/generate.js で作る）")
    }

    /**
     * `w1_<n>.json` を読む。形は固定（generate.js が書く）なので、JSON の部品を使わず、整数を順に取り出す：
     * n, day, need のあとに、ロットごとに 6 個（id, item, available, reserved, arrivedOn, expiresOn）。
     */
    fun load(n: Int): Input {
        val text = File(dataDir(), "w1_$n.json").readText()
        val numbers = Regex("-?\\d+").findAll(text).map { it.value.toLong() }.toList()
        val day = numbers[1]
        val need = numbers[2]
        val lots = (3 until numbers.size step 6).map { i ->
            Lot(LotId(numbers[i]), ItemId(numbers[i + 1]), numbers[i + 2], numbers[i + 3], Day(numbers[i + 4]), Day(numbers[i + 5]))
        }
        return Input(Day(day), need, lots)
    }

    fun run(input: Input): Output {
        val (lots, picks) = Allocation.allocate(input.lots, input.day, input.need)
        return Output(lots, picks)
    }

    /** 出力の正規形：`id:available:reserved` をカンマでつなぎ、`|` のあとに `lot:quantity` をつなぐ */
    fun canonical(out: Output): String =
        out.lots.joinToString(",") { "${it.id.value}:${it.available}:${it.reserved}" } + "|" +
            out.picks.joinToString(",") { "${it.lot.value}:${it.quantity.value}" }

    fun outputHash(out: Output): String =
        MessageDigest.getInstance("SHA-256").digest(canonical(out).toByteArray())
            .joinToString("") { "%02x".format(it) }

    /** expected.json から、n ごとの outputSha256 を取り出す */
    fun expectedOutputHashes(): Map<Int, String> {
        val text = File(dataDir(), "expected.json").readText()
        return Regex("\"(\\d+)\":\\s*\\{[^}]*\"outputSha256\":\\s*\"([0-9a-f]+)\"")
            .findAll(text).associate { it.groupValues[1].toInt() to it.groupValues[2] }
    }
}
