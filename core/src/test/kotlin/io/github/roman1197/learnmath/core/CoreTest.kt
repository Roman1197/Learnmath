package io.github.roman1197.learnmath.core

import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CoreTest {
    private val seven = listOf(7)
    private val mul = listOf(Op.MUL)

    private fun game(spec: GameSpec) = Game.start(spec, emptyMap(), 0)

    /** Проходит игру: на каждый пример тратит step мс, ошибается там, где wrong(i). */
    private fun play(spec: GameSpec, step: Long = 2_000, wrong: (Int) -> Boolean = { false }): Game {
        var g = game(spec)
        var now = 0L
        while (!g.finished) {
            now += step
            val i = g.answers.size
            g = g.submit(if (wrong(i)) g.question.answer + 1 else g.question.answer, now).proceed(now)
        }
        return g
    }

    private fun task(id: String = "t1", count: Int = 10, seconds: Int? = null) =
        Task(id, "Таблица на 7", seven, listOf(Op.MUL, Op.DIV), count, seconds, 90)

    @Test
    fun `pool covers both orders and division`() {
        val pool = Questions.pool(seven, listOf(Op.MUL, Op.DIV))
        assertTrue(Question(7, 8, Op.MUL) in pool && Question(8, 7, Op.MUL) in pool)
        val d = Question(7, 8, Op.DIV)
        assertTrue(d in pool)
        assertEquals("56 ÷ 7" to 8, d.text to d.answer)
        assertEquals(pool.size, pool.toSet().size)
    }

    @Test
    fun `every multiplication hint states the right product`() {
        Questions.pool((2..10).toList(), mul).forEach {
            assertTrue(Regex("(?<!\\d)${it.answer}(?!\\d)").containsMatchIn(Questions.hint(it)), "${it.text}: ${Questions.hint(it)}")
        }
        assertEquals("10 × 7 = 70, минус 14: 56", Questions.hint(Question(7, 8, Op.MUL)))
    }

    @Test
    fun `picker prefers weak facts and does not repeat`() {
        val pool = Questions.pool(seven, mul)
        val stats = pool.associate { it.key to FactStat(box = 5) } + ("7x8" to FactStat(box = 0))
        val picker = Picker(pool, stats, random = Random(1))
        val recent = mutableListOf<String>()
        repeat(500) {
            val k = picker.next(recent).key
            assertNotEquals(recent.lastOrNull(), k)
            recent += k
        }
        val counts = recent.groupingBy { it }.eachCount()
        assertEquals("7x8", counts.maxBy { it.value }.key)
    }

    @Test
    fun `slow right answers never count as mastered`() {
        var s = FactStat()
        repeat(10) { s = s.record(true, 9_000) }
        assertEquals(3, s.box)
        repeat(2) { s = s.record(true, 1_000) }
        assertEquals(5, s.box)
        assertEquals(3, s.record(false, 1_000).box)
    }

    @Test
    fun `boss is won with stars and lost after three mistakes`() {
        val spec = GameSpec.boss(Level(7, Op.MUL))
        val fast = play(spec)
        assertTrue(fast.won)
        assertEquals(10 to 3, fast.answers.size to fast.stars) // быстрые ответы бьют вдвое
        assertEquals(2, play(spec, step = 8_000).stars)
        assertEquals(1, play(spec) { it == 0 || it == 3 }.stars)
        val lost = play(spec) { true }
        assertFalse(lost.won)
        assertEquals(3, lost.answers.size)
    }

    @Test
    fun `question timeout counts as a mistake and pauses the clock`() {
        val g = game(GameSpec.task(task(seconds = 6), emptyMap(), 0))
        assertNull(g.tick(5_999).review)
        val late = g.submit(g.question.answer, 6_000)
        assertNull(late.review!!.given)
        val next = late.proceed(100_000)
        assertEquals(6_000, next.questionLeft(100_000))
    }

    @Test
    fun `blitz ends after a minute of active time`() {
        val g = play(GameSpec.blitz(seven, mul), step = 7_000) { it == 2 }
        assertEquals(8, g.answers.size)
        var paused = game(GameSpec.blitz(seven, mul)).submit(1, 10_000)
        assertEquals(50_000, paused.totalLeft(500_000))
        paused = paused.proceed(500_000)
        assertFalse(paused.tick(549_999).finished)
        assertTrue(paused.tick(550_000).finished)
    }

    @Test
    fun `mistake comes back three questions later in training`() {
        var g = game(GameSpec.train((2..9).toList(), mul))
        val missed = g.question
        g = g.submit(0, 10).proceed(10)
        repeat(3) { g = g.submit(g.question.answer, 20) }
        assertEquals(missed, g.question)
    }

    @Test
    fun `answers survive the wire format and are graded again`() {
        val answers = Questions.pool((2..9).toList(), listOf(Op.MUL, Op.DIV)).shuffled(Random(3)).take(60)
            .mapIndexed { i, q -> Answer(q, if (i % 10 == 0) null else q.answer, 1000L + i * 37) }
        assertEquals(answers, AnswerCodec.decode(AnswerCodec.encode(answers)))
        assertEquals(54 to 90, Grade.of(answers).let { it.correct to it.percent })
        assertEquals(emptyList(), AnswerCodec.decode("56/0=1@5;мусор;55/7=8@1"))

        // Предел сообщения ntfy 4096 байт.
        val r = Result("id", Mode.TASK, "Т".repeat(40), AnswerCodec.encode(answers), 1, "t")
        val sealed = SecureTopic(PairCode.generate(), Role.STUDENT).seal(Envelope("e", Body.Done(r)))
        assertTrue(sealed.length < 4096, "${sealed.length}")
    }

    @Test
    fun `pair code is found inside a pasted message`() {
        val code = PairCode.generate()
        assertEquals(code, PairCode.parse("Привет! Код: ${PairCode.format(code)}. Вставь его"))
        assertEquals(code, PairCode.parse(code.lowercase()))
        assertEquals("0011000000000000", PairCode.parse("OOIL-0000-0000-0000"))
        assertNull(PairCode.parse("1234"))
    }

    @Test
    fun `foreign code cannot read messages and direction is bound`() {
        val code = PairCode.generate()
        val admin = SecureTopic(code, Role.ADMIN)
        val text = admin.seal(Envelope("1", Body.Hello("Аня")))
        assertEquals(Body.Hello("Аня"), SecureTopic(code, Role.ADMIN).open(text)?.body)
        assertNull(SecureTopic(code, Role.STUDENT).open(text))
        assertNull(SecureTopic(PairCode.generate(), Role.ADMIN).open(text))
        assertNull(admin.open("что-то чужое"))
    }

    /** Сервер в памяти, который может терять сообщения. */
    private class FakeServer {
        val topics = mutableMapOf<String, MutableList<NetMessage>>()
        var n = 0
        var lose = false
        fun publish(t: String, s: String) {
            n++
            if (!lose) topics.getOrPut(t) { mutableListOf() } += NetMessage("n$n", n.toLong(), s)
        }
    }

    private class Phone(var state: AppState, val server: FakeServer) {
        val notices = mutableListOf<Notice>()
        fun sync(now: Long) {
            val role = state.role!!
            val mine = SecureTopic(state.code!!, role)
            val theirs = SecureTopic(state.code!!, if (role == Role.ADMIN) Role.STUDENT else Role.ADMIN)
            val r = state.channel(role).receive(theirs, server.topics[theirs.name].orEmpty())
            state = state.withChannel(role, r.channel)
            r.bodies.forEach { b -> state.apply(role, b).let { (s, n) -> state = s; n?.let(notices::add) } }
            if (r.ackIds.isNotEmpty()) server.publish(mine.name, mine.seal(Envelope(newId(), Body.Ack(r.ackIds))))
            state.channel(role).due(now).forEach {
                server.publish(mine.name, mine.seal(it.envelope))
                state = state.withChannel(role, state.channel(role).markSent(it.envelope.id, now))
            }
        }
    }

    @Test
    fun `task goes out, is solved, graded and reported exactly once despite losses`() {
        val server = FakeServer()
        val code = PairCode.generate()
        val admin = Phone(AppState(Role.ADMIN, code), server)
        val student = Phone(AppState().joinAsStudent(code, "Ученица"), server)
        val hour = 3_600_000L

        admin.state = admin.state.sendTask(task())
        server.lose = true
        admin.sync(1)
        server.lose = false
        admin.sync(hour) // ещё рано повторять
        student.sync(hour)
        assertTrue(student.notices.isEmpty())
        admin.sync(4 * hour)
        student.sync(4 * hour)
        assertEquals(1, student.notices.size)

        val spec = GameSpec.task(student.state.student.tasks.single().task, emptyMap(), 100)
        student.state = student.state.finishGame(play(spec) { it == 4 }, 5 * hour, day = 100)
        assertTrue(student.state.student.tasks.single().passed)
        repeat(3) { student.sync(5 * hour); admin.sync(5 * hour) }

        val arrived = admin.notices.filterIsInstance<Notice.ResultArrived>().single()
        assertEquals(90, arrived.result.grade.percent)
        assertTrue(admin.state.admin.tasks.single().passed)
        assertEquals("Ученица", admin.state.admin.studentName)
        assertEquals(1, admin.state.admin.weakSpots().single().second)
        assertTrue(admin.state.admin.channel.outbox.isEmpty())
        assertTrue(student.state.student.channel.outbox.isEmpty())
        val before = server.n
        repeat(3) { student.sync(20 * hour); admin.sync(20 * hour) }
        assertEquals(before, server.n, "в покое телефоны не должны переписываться")

        admin.state = admin.state.cancelTask("t1")
        admin.sync(21 * hour)
        student.sync(21 * hour)
        assertTrue(student.state.student.tasks.isEmpty())
    }

    @Test
    fun `lost acknowledgement does not duplicate the task`() {
        val server = FakeServer()
        val code = PairCode.generate()
        val admin = Phone(AppState(Role.ADMIN, code).sendTask(task()), server)
        val student = Phone(AppState(Role.STUDENT, code), server)
        admin.sync(1)
        server.lose = true
        student.sync(1)
        server.lose = false
        admin.sync(1 + Channel.RESEND_MS)
        student.sync(1 + Channel.RESEND_MS)
        admin.sync(2 + Channel.RESEND_MS)
        assertEquals(1, student.notices.size)
        assertTrue(admin.state.admin.channel.outbox.isEmpty())
    }

    @Test
    fun `progress streak and unlocks`() {
        var s = AppState(Role.STUDENT)
        s = s.finishGame(play(GameSpec.boss(Level(2, Op.MUL))), 0, 10)
        s = s.finishGame(play(GameSpec.boss(Level(2, Op.MUL)), step = 8_000), 0, 11)
        assertEquals(3, s.student.totalStars)
        assertEquals(2, s.student.streakOn(12))
        assertEquals(0, s.student.streakOn(13))
        assertFalse(s.student.unlocked(Level(Level.FINAL, Op.MUL)))
        (3..9).forEach { s = s.finishGame(play(GameSpec.boss(Level(it, Op.MUL))), 0, 14) }
        assertTrue(s.student.unlocked(Level(Level.FINAL, Op.MUL)))
        assertEquals(1, s.student.streak)
        assertEquals(s, AppJson.decodeFromString(AppState.serializer(), AppJson.encodeToString(AppState.serializer(), s)))
    }

    @Test
    fun `monster speeds up after good wins and slows down after a loss`() {
        val level = Level(7, Op.MUL)
        var s = AppState(Role.STUDENT)
        fun round(step: Long = 2_000, wrong: (Int) -> Boolean = { false }) {
            s = s.finishGame(play(GameSpec.boss(level, s.student.speed(level)), step, wrong), 0, 10)
        }
        round()
        assertEquals(10, GameSpec.SPEEDS[s.student.speed(level)])
        round { it == 0 || it == 3 } // одна звезда: скорость та же
        assertEquals(1, s.student.speed(level))
        round { true }
        assertEquals(0, s.student.speed(level))
        repeat(10) { round() }
        assertEquals(5, GameSpec.SPEEDS[s.student.speed(level)])
    }

    @Test
    fun `combo shortens the time and a mistake gives it back`() {
        var g = game(GameSpec.boss(Level(7, Op.MUL)))
        repeat(5) { g = g.submit(g.question.answer, g.askedAt + 4_000) }
        assertEquals(11_000, g.limitMs)
        g = g.submit(0, g.askedAt + 100).proceed(0)
        assertEquals(12_000, g.limitMs)
        assertEquals(4_000, game(GameSpec.boss(Level(7, Op.MUL), 5)).copy(combo = 30).limitMs)
    }

    @Test
    fun `coach starts easy, returns weak and forgotten facts and adds division later`() {
        val fresh = Coach.pool(emptyMap(), 100)
        assertTrue(fresh.isNotEmpty() && fresh.all { it.op == Op.MUL && 7 !in listOf(it.a, it.b) })

        val all = Questions.pool((2..9).toList(), mul).associate { it.key to FactStat(box = 5, right = 9, lastDay = 100) }
        val stats = all + ("7x8" to FactStat(box = 0, lastDay = 100)) + ("6x9" to FactStat(box = 4, lastDay = 80))
        val keys = Coach.pool(stats, 100).map { it.key }.toSet()
        assertTrue("7x8" in keys && "6x9" in keys, "$keys")
        assertTrue(Coach.pool(stats, 100).any { it.op == Op.DIV })
        assertFalse(Coach.pool(stats, 100).any { it.key == "56:7" }, "деление на факт, который ещё не выучен")
        assertTrue(keys.size in 8..22)
    }

    @Test
    fun `task time follows her pace`() {
        val pool = Questions.pool(seven, mul)
        assertEquals(12, Coach.secondsFor(pool, emptyMap()))
        assertEquals(7, Coach.secondsFor(pool, pool.associate { it.key to FactStat(avgMs = 4_000) }))
        assertEquals(5, Coach.secondsFor(pool, pool.associate { it.key to FactStat(avgMs = 900) }))
        val t = task().copy(smart = true, autoTime = true)
        assertEquals(12_000, GameSpec.task(t, emptyMap(), 1).perQuestionMs)
        assertTrue(play(GameSpec.task(t, emptyMap(), 1)).finished)
    }

    @Test
    fun `journal counts days, weeks and speed gain`() {
        val q = Questions.pool(seven, mul)
        fun answers(n: Int, ms: Long) = (0 until n).map { Answer(q[it % q.size], if (it == 0) 0 else q[it % q.size].answer, ms) }
        val j = Journal().add(answers(20, 6_000), 93).add(answers(10, 4_000), 100).add(answers(10, 4_000), 100)
        assertEquals(20, j.lastDays(100).last().answered)
        assertEquals(14, j.lastDays(100).size)
        assertEquals(2, j.lastDays(100).last().games)
        assertEquals(90, j.weekPercent(100))
        assertEquals(2.0, j.faster(100))
        assertNull(j.faster(93))
        assertEquals(36 to 64, Journal.keys(Op.MUL).size to Journal.keys(Op.DIV).size)
        assertEquals(PlayerLevel(1, 59, 60), PlayerLevel.of(59))
        assertEquals(PlayerLevel(2, 0, 80), PlayerLevel.of(60))
    }

    @Test
    fun `progress of the first version is kept`() {
        val old = """{"role":"STUDENT","student":{"stats":{"7x8":{"box":4,"right":6,"wrong":1}},"levelStars":{"MUL-7":2}}}"""
        val s = AppJson.decodeFromString<AppState>(old).migrated()
        assertTrue(s.student.journal.stats.getValue("7x8").mastered)
        assertEquals(6 to 2, s.student.xp to s.student.totalStars)
        assertEquals(s, s.migrated())

        val result = Result("r", Mode.TRAIN, "Т", "7*8=56@2000", 1_700_000_000_000)
        val a = AppState(Role.ADMIN, admin = AdminData(freeResults = listOf(result))).migrated()
        assertEquals(1, a.admin.journal.days.single().answered)
    }

    @Test
    fun `oversized task from the network is ignored`() {
        val (s, n) = AppState(Role.STUDENT).apply(Role.STUDENT, Body.NewTask(task(count = 1_000_000)))
        assertTrue(s.student.tasks.isEmpty() && n == null)
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "LIVE_NTFY", matches = "1")
    fun `real server delivers by poll and by stream`() = runBlocking {
        val ntfy = Ntfy()
        val topic = SecureTopic(PairCode.generate(), Role.ADMIN)
        ntfy.publish(topic.name, topic.seal(Envelope("a", Body.NewTask(task()))))
        val polled = withTimeout(20_000) {
            var list = emptyList<NetMessage>()
            while (list.isEmpty()) { // в кэш сообщение попадает не сразу
                delay(1_000)
                list = ntfy.poll(topic.name, "all")
            }
            list
        }
        assertEquals("a", topic.open(polled.first().text)?.id)
        val got = mutableListOf<String>()
        withTimeout(30_000) {
            val job = launch { ntfy.stream(topic.name, "all") { m -> topic.open(m.text)?.let { if (it.id !in got) got += it.id } } } // сервер иногда присылает дважды
            delay(2_000)
            ntfy.publish(topic.name, topic.seal(Envelope("b", Body.Ack(listOf("a")))))
            while (got.size < 2) delay(100)
            job.cancel()
            job.join()
        }
        assertEquals(listOf("a", "b"), got)
    }
}
