package io.github.roman1197.learnmath.core

import kotlinx.serialization.Serializable
import kotlin.random.Random

@Serializable
enum class Op { MUL, DIV }

/** MUL: a × b. DIV: (a·b) ÷ a = b. */
@Serializable
data class Question(val a: Int, val b: Int, val op: Op) {
    val answer: Int get() = if (op == Op.MUL) a * b else b
    val text: String get() = if (op == Op.MUL) "$a × $b" else "${a * b} ÷ $a"

    /** Ключ навыка: 7×8 и 8×7 считаются одним и тем же фактом. */
    val key: String
        get() = if (op == Op.MUL) "${minOf(a, b)}x${maxOf(a, b)}" else "${a * b}:$a"
}

object Questions {
    /** Все примеры выбранных таблиц. Множитель 1 пропущен: он ничему не учит. */
    fun pool(tables: Collection<Int>, ops: Collection<Op>): List<Question> =
        ops.flatMap { op ->
            tables.flatMap { n ->
                (2..10).flatMap { b -> listOf(Question(n, b, op), Question(b, n, op)) }
            }
        }.distinct()

    /** Подсказка, как вывести ответ из того, что уже легко. */
    fun hint(q: Question): String {
        if (q.op == Op.DIV) return "${q.a} × ${q.b} = ${q.a * q.b}, значит ${q.text} = ${q.b}"
        val easy = listOf(10, 1, 2, 5, 9, 3, 4, 6, 8, 7).first { it == q.a || it == q.b }
        val n = if (easy == q.a) q.b else q.a
        val r = easy * n
        return when (easy) {
            10 -> "Допиши к $n ноль: $r"
            1 -> "Умножить на 1 значит оставить число: $r"
            2 -> "$n + $n = $r"
            3 -> "2 × $n = ${2 * n}, и ещё $n: $r"
            4 -> "2 × $n = ${2 * n}, и ещё раз удвой: $r"
            5 -> "10 × $n = ${10 * n}, половина: $r"
            6 -> "5 × $n = ${5 * n}, и ещё $n: $r"
            7 -> "5 × $n = ${5 * n}, 2 × $n = ${2 * n}, вместе $r"
            8 -> "10 × $n = ${10 * n}, минус ${2 * n}: $r"
            else -> "10 × $n = ${10 * n}, минус $n: $r"
        }
    }
}

/** Насколько хорошо выучен один факт. box: 0 (ошибается) … 5 (знает быстро). */
@Serializable
data class FactStat(val box: Int = 0, val right: Int = 0, val wrong: Int = 0) {
    fun record(correct: Boolean, ms: Long): FactStat = when {
        !correct -> copy(box = maxOf(0, box - 2), wrong = wrong + 1)
        ms <= FAST_MS -> copy(box = minOf(MAX_BOX, box + 1), right = right + 1)
        // Верно, но медленно: выше середины не поднимаем, нужна скорость.
        else -> copy(box = if (box < SLOW_CAP) box + 1 else box, right = right + 1)
    }

    companion object {
        const val FAST_MS = 5_000L
        const val MAX_BOX = 5
        const val SLOW_CAP = 3
    }
}

/** Выбирает следующий пример: чаще те, что даются хуже, и без повторов подряд. */
class Picker(
    private val pool: List<Question>,
    private val stats: Map<String, FactStat>,
    private val random: Random = Random.Default,
) {
    init {
        require(pool.isNotEmpty()) { "Нужен хотя бы один пример" }
    }

    fun next(recentKeys: List<String>): Question {
        val distinctKeys = pool.distinctBy { it.key }.size
        val avoid = recentKeys.takeLast(minOf(distinctKeys - 1, 6)).toSet()
        val candidates = pool.filter { it.key !in avoid }.ifEmpty { pool }
        val weights = candidates.map { weight(stats[it.key]) }
        var roll = random.nextDouble() * weights.sum()
        candidates.forEachIndexed { i, q ->
            roll -= weights[i]
            if (roll < 0) return q
        }
        return candidates.last()
    }

    private fun weight(s: FactStat?): Double =
        if (s == null) 5.0 else listOf(8.0, 6.0, 4.0, 2.5, 1.5, 1.0)[s.box]
}
