package bouquet.benchmark

/**
 * コールド実行：プロセスを起動して、W2（受注）を 1 回だけ実行して終わる。ピークメモリと起動〜終了の時間を、
 * `/usr/bin/time -v` で測る（手順は付録 A）。使い方: Cold <n>（W2 の注文の件数）
 */
object Cold {
    @JvmStatic
    fun main(args: Array<String>) {
        val rows = W2.load(args[0].toInt())
        println(W2.hash(W2.run(rows)))
    }
}
