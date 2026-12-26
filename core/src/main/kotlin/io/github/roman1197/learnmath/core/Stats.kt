package io.github.roman1197.learnmath.core

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId

fun dayOf(ms: Long): Long = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

/** Итог одного дня. */
@Serializable
data class DayStat(val day: Long, val answered: Int = 0, val correct: Int = 0, val ms: Long = 0, val games: Int = 0) {
    val secondsPerAnswer: Double get() = if (answered == 0) 0.0 else ms / 1000.0 / answered
}

/** Всё, из чего строится статистика. Одинаково считается на обоих телефонах. */
@Serializable
data class Journal(val stats: Map<String, FactStat> = emptyMap(), val days: List<DayStat> = emptyList()) {
    fun add(answers: List<Answer>, day: Long): Journal {
        val next = stats.toMutableMap()
        answers.forEach { a ->
            val k = a.question.key
            next[k] = (next[k] ?: FactStat()).record(a.correct, a.ms, day)
        }
        val g = Grade.of(answers)
        val old = days.find { it.day == day } ?: DayStat(day)
        val today = old.copy(
            answered = old.answered + g.total, correct = old.correct + g.correct, ms = old.ms + g.ms, games = old.games + 1,
        )
        return Journal(next, (days.filterNot { it.day == day } + today).sortedBy { it.day }.takeLast(KEPT_DAYS))
    }

    /** Последние [count] дней подряд, пустые тоже. */
    fun lastDays(today: Long, count: Int = 14): List<DayStat> =
        (today - count + 1..today).map { d -> days.find { it.day == d } ?: DayStat(d) }

    fun mastered(op: Op): Int = keys(op).count { stats[it]?.mastered == true }

    /** Сколько процентов верно за 7 дней. null, если не играли. */
    fun weekPercent(today: Long): Int? = week(today).let { if (it.answered == 0) null else it.correct * 100 / it.answered }

    fun weekSeconds(today: Long): Double? = week(today).let { if (it.answered == 0) null else it.secondsPerAnswer }

    /** На сколько секунд быстрее, чем неделей раньше. Отрицательное: медленнее. null, если сравнивать рано. */
    fun faster(today: Long): Double? {
        val now = week(today)
        val before = week(today - 7)
        return if (now.answered < 20 || before.answered < 20) null else before.secondsPerAnswer - now.secondsPerAnswer
    }

    private fun week(end: Long): DayStat = days.filter { it.day in end - 6..end }.fold(DayStat(end)) { a, b ->
        DayStat(end, a.answered + b.answered, a.correct + b.correct, a.ms + b.ms, a.games + b.games)
    }

    companion object {
        private const val KEPT_DAYS = 120
        private val byOp = Op.entries.associateWith { op ->
            Questions.pool((2..9).toList(), listOf(op)).filter { it.a <= 9 && it.b <= 9 }.map { it.key }.distinct()
        }

        fun keys(op: Op): List<String> = byOp.getValue(op)
    }
}

/** Уровень игрока: 60 очков до второго, дальше каждый на 20 дороже. */
data class PlayerLevel(val level: Int, val into: Int, val need: Int) {
    companion object {
        fun of(xp: Int): PlayerLevel {
            var level = 1
            var left = xp
            while (left >= 40 + 20 * level) {
                left -= 40 + 20 * level
                level++
            }
            return PlayerLevel(level, left, 40 + 20 * level)
        }

        /** Верный ответ даёт очко, быстрый два, победа над монстром ещё десять. */
        fun earned(game: Game): Int =
            game.answers.filter { it.correct }.sumOf { (if (it.ms <= FactStat.FAST_MS) 2 else 1).toInt() } + if (game.won) 10 else 0
    }
}
