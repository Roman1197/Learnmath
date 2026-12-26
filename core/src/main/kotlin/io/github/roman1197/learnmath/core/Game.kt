package io.github.roman1197.learnmath.core

import kotlinx.serialization.Serializable

@Serializable
enum class Mode { BOSS, BLITZ, TRAIN, TASK }

/** given == null значит, что время на пример вышло. */
data class Answer(val question: Question, val given: Int?, val ms: Long) {
    val correct: Boolean get() = given == question.answer
}

data class GameSpec(
    val mode: Mode,
    val title: String,
    val tables: List<Int>,
    val ops: List<Op>,
    val count: Int? = null,
    val totalMs: Long? = null,
    val perQuestionMs: Long? = null,
    val hearts: Int? = null,
    val bossHp: Int? = null,
    val levelId: String? = null,
    val taskId: String? = null,
    val passPercent: Int? = null,
    /** Готовый набор примеров. null: все примеры из [tables] и [ops]. */
    val pool: List<Question>? = null,
) {
    companion object {
        const val CRITICAL_MS = 3_000L

        /** Секунд на пример. Победа с двумя звёздами ускоряет монстра, поражение замедляет. */
        val SPEEDS = listOf(12, 10, 8, 7, 6, 5)

        /** Быстрее этого успевать набирать ответ уже нельзя. */
        const val MIN_MS = 4_000L

        fun boss(level: Level, speed: Int = 0) = GameSpec(
            Mode.BOSS, "${level.title}, ${SPEEDS[speed]} с", level.tables, listOf(level.op),
            perQuestionMs = SPEEDS[speed] * 1000L, hearts = 3, bossHp = 20, levelId = level.id,
        )

        fun blitz(tables: List<Int>, ops: List<Op>) =
            GameSpec(Mode.BLITZ, "Блиц", tables, ops, totalMs = 60_000)

        fun train(tables: List<Int>, ops: List<Op>) =
            GameSpec(Mode.TRAIN, "Тренировка", tables, ops, count = 20)

        fun smart(stats: Map<String, FactStat>, day: Long): GameSpec {
            val pool = Coach.pool(stats, day)
            return GameSpec(Mode.TRAIN, "Умная тренировка", emptyList(), emptyList(), count = 20, pool = pool)
        }

        fun task(t: Task, stats: Map<String, FactStat>, day: Long): GameSpec {
            val pool = if (t.smart) Coach.pool(stats, day) else Questions.pool(t.tables, t.ops)
            val seconds = if (t.autoTime) Coach.secondsFor(pool, stats) else t.secondsPerQuestion
            return GameSpec(
                Mode.TASK, t.title, t.tables, t.ops, count = t.count, perQuestionMs = seconds?.let { it * 1000L },
                taskId = t.id, passPercent = t.passPercent, pool = pool,
            )
        }
    }
}

/** Уровень карты монстров. */
data class Level(val table: Int, val op: Op) {
    val isFinal: Boolean get() = table == FINAL
    val id: String get() = "${op.name}-$table"
    val tables: List<Int> get() = if (isFinal) (2..9).toList() else listOf(table)
    val title: String
        get() = when {
            isFinal -> "Главный монстр"
            op == Op.MUL -> "Монстр × $table"
            else -> "Монстр ÷ $table"
        }

    companion object {
        const val FINAL = 10
        fun byId(id: String): Level? = Op.entries.flatMap { all(it) }.find { it.id == id }
        fun all(op: Op) = (2..FINAL).map { Level(it, op) }
    }
}

/**
 * Одна игра. Время передаётся снаружи (монотонные миллисекунды), поэтому логика проверяется тестами.
 * Пока показан разбор ошибки ([review] != null), часы стоят.
 */
data class Game(
    val spec: GameSpec,
    val picker: Picker,
    val question: Question,
    val askedAt: Long,
    val answers: List<Answer> = emptyList(),
    val review: Answer? = null,
    val finished: Boolean = false,
    val combo: Int = 0,
    val hearts: Int = spec.hearts ?: 0,
    val bossHp: Int = spec.bossHp ?: 0,
    private val retry: List<Pair<Int, Question>> = emptyList(),
) {
    private val spentMs: Long get() = answers.sumOf { it.ms }

    fun totalLeft(now: Long): Long? = spec.totalMs?.let {
        val current = if (review == null && !finished) now - askedAt else 0
        maxOf(0, it - spentMs - current)
    }

    /** Время на текущий пример. Монстр ускоряется на секунду за каждые 5 ответов подряд, ошибка его замедляет. */
    val limitMs: Long?
        get() = spec.perQuestionMs?.let {
            if (spec.mode == Mode.BOSS) maxOf(minOf(it, GameSpec.MIN_MS), it - combo / 5 * 1_000L) else it
        }

    fun questionLeft(now: Long): Long? = limitMs?.let {
        if (review != null) 0 else maxOf(0, it - (now - askedAt))
    }

    fun tick(now: Long): Game = when {
        finished || review != null -> this
        totalLeft(now) == 0L -> copy(finished = true)
        questionLeft(now) == 0L -> answer(null, now)
        else -> this
    }

    fun submit(value: Int, now: Long): Game {
        if (finished || review != null) return this
        val ticked = tick(now)
        return if (ticked.finished || ticked.review != null) ticked else answer(value, now)
    }

    /** Закрыть разбор ошибки и идти дальше. */
    fun proceed(now: Long): Game =
        if (review == null || finished) this else advance(now)

    private fun answer(value: Int?, now: Long): Game {
        val a = Answer(question, value, (now - askedAt).coerceIn(0, 60_000))
        val hit = if (a.ms <= GameSpec.CRITICAL_MS) 2 else 1
        val next = copy(
            answers = answers + a,
            combo = if (a.correct) combo + 1 else 0,
            hearts = if (!a.correct && spec.hearts != null) hearts - 1 else hearts,
            bossHp = if (a.correct && spec.bossHp != null) maxOf(0, bossHp - hit) else bossHp,
            // Ошибку повторяем через три примера. В задании набор честный, без повторов.
            retry = if (!a.correct && spec.mode != Mode.TASK) retry + (answers.size + 4 to question) else retry,
        )
        return if (a.correct) next.advance(now) else next.copy(review = a)
    }

    private fun advance(now: Long): Game {
        val over = (spec.count != null && answers.size >= spec.count) ||
            (spec.hearts != null && hearts <= 0) ||
            (spec.bossHp != null && bossHp <= 0)
        if (over) return copy(finished = true, review = null)
        val due = retry.firstOrNull { it.first <= answers.size }
        val q = due?.second ?: picker.next(answers.map { it.question.key })
        return copy(
            question = q, askedAt = now, review = null,
            retry = if (due != null) retry - due else retry,
        )
    }

    val won: Boolean get() = finished && spec.bossHp != null && bossHp <= 0

    /** Звёзды за монстра: 3 за победу без потерь и в темпе. */
    val stars: Int
        get() {
            if (!won) return 0
            val lost = (spec.hearts ?: 0) - hearts
            val avg = spentMs / answers.size
            return if (lost == 0 && avg <= FactStat.FAST_MS) 3 else if (lost <= 1) 2 else 1
        }

    companion object {
        fun start(spec: GameSpec, stats: Map<String, FactStat>, now: Long, day: Long = 0): Game {
            val picker = Picker(spec.pool ?: Questions.pool(spec.tables, spec.ops), stats, day)
            return Game(spec, picker, picker.next(emptyList()), now)
        }
    }
}

/** Проверка ответов. Работает одинаково у ученицы и у админа. */
data class Grade(val total: Int, val correct: Int, val ms: Long, val mistakes: List<Answer>) {
    val percent: Int get() = if (total == 0) 0 else correct * 100 / total

    companion object {
        fun of(answers: List<Answer>) = Grade(
            answers.size, answers.count { it.correct }, answers.sumOf { it.ms }, answers.filterNot { it.correct },
        )
    }
}

/** Компактная запись ответов для пересылки: "7*8=56@2300;56/7=?@6000". */
object AnswerCodec {
    fun encode(answers: List<Answer>): String = answers.joinToString(";") {
        val q = it.question
        val left = if (q.op == Op.MUL) "${q.a}*${q.b}" else "${q.a * q.b}/${q.a}"
        "$left=${it.given ?: "?"}@${it.ms}"
    }

    private val pattern = Regex("""(\d{1,3})([*/])(\d{1,2})=(\?|\d{1,4})@(\d{1,6})""")

    fun decode(text: String): List<Answer> = text.split(";").mapNotNull { part ->
        val (l, op, r, given, ms) = pattern.matchEntire(part)?.destructured ?: return@mapNotNull null
        val left = l.toInt()
        val right = r.toInt()
        val q = when {
            op == "*" -> Question(left, right, Op.MUL)
            right == 0 || left % right != 0 -> return@mapNotNull null
            else -> Question(right, left / right, Op.DIV)
        }
        Answer(q, given.toIntOrNull(), ms.toLong())
    }
}
