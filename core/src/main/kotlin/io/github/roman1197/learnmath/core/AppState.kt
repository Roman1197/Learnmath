package io.github.roman1197.learnmath.core

import kotlinx.serialization.Serializable

@Serializable
data class SentTask(val task: Task, val results: List<Result> = emptyList()) {
    val passed: Boolean get() = results.any { it.grade.percent >= task.passPercent }
}

@Serializable
data class ReceivedTask(val task: Task, val bestPercent: Int? = null) {
    val passed: Boolean get() = (bestPercent ?: -1) >= task.passPercent
}

@Serializable
data class AdminData(
    val studentName: String? = null,
    val tasks: List<SentTask> = emptyList(),
    /** Игры без задания: монстры, блиц, тренировки. */
    val freeResults: List<Result> = emptyList(),
    val channel: Channel = Channel(),
    val journal: Journal = Journal(),
)

@Serializable
data class StudentData(
    val name: String = "",
    val tasks: List<ReceivedTask> = emptyList(),
    val journal: Journal = Journal(),
    /** Осталось от первой версии, переносится в [journal] при запуске. */
    val stats: Map<String, FactStat> = emptyMap(),
    val xp: Int = 0,
    /** Скорость монстров: номер в GameSpec.SPEEDS. */
    val levelSpeed: Map<String, Int> = emptyMap(),
    val levelStars: Map<String, Int> = emptyMap(),
    val blitzBest: Int = 0,
    val streak: Int = 0,
    val lastDay: Long = 0,
    val channel: Channel = Channel(),
) {
    val totalStars: Int get() = levelStars.values.sum()

    fun speed(level: Level): Int = (levelSpeed[level.id] ?: 0).coerceIn(GameSpec.SPEEDS.indices)

    /** Главный монстр открывается, когда побеждены остальные восемь. */
    fun unlocked(level: Level): Boolean =
        !level.isFinal || Level.all(level.op).filterNot { it.isFinal }.all { (levelStars[it.id] ?: 0) > 0 }

    /** Серия дней на сегодня: если вчера и сегодня не играли, она сгорела. */
    fun streakOn(day: Long): Int = if (day - lastDay <= 1) streak else 0
}

sealed interface Notice {
    data class TaskArrived(val task: Task) : Notice
    data class ResultArrived(val result: Result, val task: Task?) : Notice
    data class StudentConnected(val name: String) : Notice
}

@Serializable
data class AppState(
    val role: Role? = null,
    val code: String? = null,
    /** null: по умолчанию включено у админа и выключено у ученицы. */
    val instant: Boolean? = null,
    val admin: AdminData = AdminData(),
    val student: StudentData = StudentData(),
) {
    val instantOn: Boolean get() = instant ?: (role == Role.ADMIN)

    /** Данные первой версии приложения переводит в новый вид, чтобы прогресс не потерялся. */
    fun migrated(): AppState {
        var s = this
        if (student.stats.isNotEmpty()) {
            s = s.copy(
                student = student.copy(
                    journal = student.journal.copy(stats = student.stats + student.journal.stats),
                    stats = emptyMap(),
                    xp = maxOf(student.xp, student.stats.values.sumOf { it.right }),
                ),
            )
        }
        if (admin.journal.days.isEmpty()) {
            val old = (admin.tasks.flatMap { it.results } + admin.freeResults).sortedBy { it.finishedAt }
            s = s.copy(admin = s.admin.copy(journal = old.fold(Journal()) { j, r -> j.add(r.decoded, dayOf(r.finishedAt)) }))
        }
        return s
    }

    fun channel(r: Role): Channel = if (r == Role.ADMIN) admin.channel else student.channel

    fun withChannel(r: Role, c: Channel): AppState =
        if (r == Role.ADMIN) copy(admin = admin.copy(channel = c)) else copy(student = student.copy(channel = c))

    fun sendTask(task: Task): AppState = copy(
        admin = admin.copy(
            tasks = (listOf(SentTask(task)) + admin.tasks).take(MAX_KEPT),
            channel = admin.channel.enqueue(Body.NewTask(task)),
        ),
    )

    fun cancelTask(id: String): AppState = copy(
        admin = admin.copy(
            tasks = admin.tasks.filterNot { it.task.id == id },
            channel = admin.channel.enqueue(Body.CancelTask(id)),
        ),
    )

    fun joinAsStudent(newCode: String, name: String): AppState {
        val channel = if (newCode == code) student.channel else Channel()
        return copy(
            role = Role.STUDENT, code = newCode,
            student = student.copy(name = name, channel = channel.enqueue(Body.Hello(name))),
        )
    }

    /** Новый код: старые телефоны больше не связаны. История и успехи остаются. */
    fun newPair(newCode: String): AppState = copy(
        code = newCode,
        admin = admin.copy(studentName = null, channel = Channel()),
        student = student.copy(channel = Channel()),
    )

    /** Записать законченную игру ученицы и поставить результат в очередь на отправку. */
    fun finishGame(game: Game, now: Long, day: Long): AppState {
        if (game.answers.isEmpty()) return this
        val spec = game.spec
        val grade = Grade.of(game.answers)
        val result = Result(
            id = newId(), mode = spec.mode, title = spec.title, answers = AnswerCodec.encode(game.answers),
            finishedAt = now, taskId = spec.taskId, won = if (spec.mode == Mode.BOSS) game.won else null,
        )
        val levelStars = spec.levelId?.takeIf { game.stars > 0 }?.let { id ->
            student.levelStars + (id to maxOf(game.stars, student.levelStars[id] ?: 0))
        } ?: student.levelStars
        val levelSpeed = spec.levelId?.let { id ->
            val old = student.levelSpeed[id] ?: 0
            val step = if (game.stars >= 2) 1 else if (game.won) 0 else -1
            student.levelSpeed + (id to (old + step).coerceIn(GameSpec.SPEEDS.indices))
        } ?: student.levelSpeed
        val streak = when (student.lastDay) {
            day -> student.streak
            day - 1 -> student.streak + 1
            else -> 1
        }
        return copy(
            student = student.copy(
                journal = student.journal.add(game.answers, day),
                xp = student.xp + PlayerLevel.earned(game),
                levelStars = levelStars,
                levelSpeed = levelSpeed,
                blitzBest = if (spec.mode == Mode.BLITZ) maxOf(student.blitzBest, grade.correct) else student.blitzBest,
                tasks = student.tasks.map {
                    if (it.task.id == spec.taskId) it.copy(bestPercent = maxOf(grade.percent, it.bestPercent ?: 0)) else it
                },
                streak = streak,
                lastDay = day,
                channel = if (code != null) student.channel.enqueue(Body.Done(result)) else student.channel,
            ),
        )
    }

    fun apply(role: Role, body: Body): Pair<AppState, Notice?> = when {
        role == Role.STUDENT && body is Body.NewTask && body.task.valid &&
            student.tasks.none { it.task.id == body.task.id } ->
            copy(student = student.copy(tasks = (listOf(ReceivedTask(body.task)) + student.tasks).take(MAX_KEPT))) to
                Notice.TaskArrived(body.task)

        role == Role.STUDENT && body is Body.CancelTask ->
            copy(student = student.copy(tasks = student.tasks.filterNot { it.task.id == body.taskId })) to null

        role == Role.ADMIN && body is Body.Hello ->
            copy(admin = admin.copy(studentName = body.name)) to Notice.StudentConnected(body.name)

        role == Role.ADMIN && body is Body.Done -> {
            val sent = admin.tasks.find { it.task.id == body.result.taskId }
            val next = if (sent != null) {
                admin.copy(tasks = admin.tasks.map { if (it === sent) it.copy(results = it.results + body.result) else it })
            } else {
                admin.copy(freeResults = (listOf(body.result) + admin.freeResults).take(MAX_KEPT))
            }
            val journal = admin.journal.add(body.result.decoded, dayOf(body.result.finishedAt))
            copy(admin = next.copy(journal = journal)) to Notice.ResultArrived(body.result, sent?.task)
        }

        else -> this to null
    }

    companion object {
        const val MAX_KEPT = 200
    }
}

/** Что даётся хуже всего, по присланным результатам. Самые частые ошибки первыми. */
fun AdminData.weakSpots(limit: Int = 6): List<Pair<Question, Int>> =
    (tasks.flatMap { it.results } + freeResults)
        .sortedByDescending { it.finishedAt }.take(30)
        .flatMap { it.grade.mistakes }
        .groupBy { it.question.key }
        .map { (_, list) -> list.first().question to list.size }
        .sortedByDescending { it.second }
        .take(limit)
