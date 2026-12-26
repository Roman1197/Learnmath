package io.github.roman1197.learnmath.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.roman1197.learnmath.LearnApp
import io.github.roman1197.learnmath.Nav
import io.github.roman1197.learnmath.Screen
import io.github.roman1197.learnmath.core.AppState
import io.github.roman1197.learnmath.core.Game
import io.github.roman1197.learnmath.core.GameSpec
import io.github.roman1197.learnmath.core.Grade
import io.github.roman1197.learnmath.core.Mode
import io.github.roman1197.learnmath.core.PlayerLevel
import io.github.roman1197.learnmath.core.Questions
import io.github.roman1197.learnmath.core.Level
import io.github.roman1197.learnmath.core.StudentData
import io.github.roman1197.learnmath.today
import io.github.roman1197.learnmath.duration
import kotlinx.coroutines.delay

private fun clock() = SystemClock.elapsedRealtime()

@Composable
fun GameScreen(app: LearnApp, nav: Nav) {
    val game = nav.game ?: return
    var now by remember { mutableLongStateOf(clock()) }
    var typed by remember(game.answers.size, game.askedAt) { mutableStateOf("") }
    var leaving by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    fun change(next: Game) {
        if (next.finished) nav.finish(next, app) else nav.game = next
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(100)
            now = clock()
            val g = nav.game ?: break
            val t = g.tick(now)
            if (t !== g) change(t)
        }
    }
    LaunchedEffect(game.answers.size) {
        val last = game.answers.lastOrNull() ?: return@LaunchedEffect
        haptic.performHapticFeedback(if (last.correct) HapticFeedbackType.TextHandleMove else HapticFeedbackType.LongPress)
    }
    BackHandler { leaving = true }

    Column(
        Modifier.fillMaxSize().notebook().safeDrawingPadding().padding(start = 16.dp, end = 24.dp, top = 8.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Header(game, now) { leaving = true }
        TimeBar(game, now)
        if (game.spec.mode == Mode.BOSS) BossView(game, Modifier.weight(1f)) else Spacer(Modifier.weight(0.3f))

        val review = game.review
        if (review != null) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${review.question.text} = ${review.question.answer}", style = MaterialTheme.typography.displayLarge, color = Ink.green)
                Text(
                    if (review.given == null) "Время вышло" else "У тебя ${review.given}",
                    style = MaterialTheme.typography.titleMedium, color = Ink.red,
                )
            }
            Card(fill = Ink.marker) {
                Text("Как вспомнить", style = MaterialTheme.typography.titleMedium)
                Text(Questions.hint(review.question), style = MaterialTheme.typography.bodyLarge)
            }
            if (game.spec.mode != Mode.BOSS) Spacer(Modifier.weight(0.7f))
            BigButton("Понятно, дальше") { change(game.proceed(clock())) }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Text("${game.question.text} = ", Modifier.testTag("question"), style = MaterialTheme.typography.displayLarge)
                Text(typed.ifEmpty { "?" }, style = MaterialTheme.typography.displayLarge, color = if (typed.isEmpty()) Ink.margin else Ink.violet)
            }
            Text(
                when {
                    game.spec.mode == Mode.BOSS && game.combo >= 5 -> "Серия ${game.combo}! Теперь ${game.limitMs!! / 1000} с на пример"
                    game.combo >= 3 -> "Серия: ${game.combo} подряд!"
                    else -> " "
                },
                Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium, color = Ink.green, textAlign = TextAlign.Center,
            )
            if (game.spec.mode != Mode.BOSS) Spacer(Modifier.weight(0.3f))
            Keypad(
                Modifier.height(272.dp), typed.isNotEmpty(),
                onDigit = { if (typed.length < 3) typed += it },
                onErase = { typed = typed.dropLast(1) },
                onOk = { typed.toIntOrNull()?.let { change(game.submit(it, clock())) } },
            )
        }
    }

    if (leaving) {
        AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text("Выйти из игры?") },
            text = { Text("Эта игра не засчитается, её придётся начать заново.") },
            confirmButton = { TextButton({ nav.home() }) { Text("Выйти") } },
            dismissButton = { TextButton({ leaving = false }) { Text("Играть дальше") } },
        )
    }
}

@Composable
private fun Header(game: Game, now: Long, onLeave: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    BackButton(onLeave)
    Text(game.spec.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
    Text(
        when {
            game.spec.hearts != null -> "♥".repeat(maxOf(0, game.hearts)) + "♡".repeat(game.spec.hearts!! - maxOf(0, game.hearts))
            game.spec.count != null -> "${minOf(game.answers.size + if (game.review == null) 1 else 0, game.spec.count!!)} из ${game.spec.count}"
            else -> "Верно: ${game.answers.count { it.correct }}   ${(game.totalLeft(now) ?: 0) / 1000} с"
        },
        style = MaterialTheme.typography.titleMedium, color = if (game.spec.hearts != null) Ink.red else Ink.pen,
    )
}

@Composable
private fun TimeBar(game: Game, now: Long) {
    val left = game.questionLeft(now) ?: game.totalLeft(now) ?: return
    val part = left.toFloat() / (game.limitMs ?: game.spec.totalMs!!)
    val shape = RoundedCornerShape(6.dp)
    Box(Modifier.fillMaxWidth().height(12.dp).clip(shape).background(Color.White).border(1.dp, Ink.pen, shape)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(part.coerceIn(0f, 1f)).background(if (part < 0.3f) Ink.red else Ink.violet))
    }
}

@Composable
private fun BossView(game: Game, modifier: Modifier) {
    val shake = remember { Animatable(0f) }
    val hits = game.answers.count { it.correct }
    LaunchedEffect(hits) {
        if (hits > 0) {
            shake.animateTo(0f, keyframes {
                durationMillis = 320
                -14f at 60
                12f at 130
                -8f at 210
            })
        }
    }
    val total = game.spec.bossHp!!
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Monster(
            game.spec.tables.singleOrNull() ?: 10,
            if (game.bossHp * 2 <= total || shake.isRunning) Mood.HURT else Mood.SLY,
            Modifier.weight(1f).fillMaxWidth().graphicsLayer { translationX = shake.value * density },
        )
        val fast = game.answers.lastOrNull()?.let { it.correct && it.ms <= GameSpec.CRITICAL_MS } == true
        Text(
            "Сила монстра: ${game.bossHp} из $total" + if (fast) "  Двойной удар!" else "",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun Keypad(modifier: Modifier, canSend: Boolean, onDigit: (String) -> Unit, onErase: () -> Unit, onOk: () -> Unit) =
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("123", "456", "789", "<0>").forEach { row ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { c ->
                    when (c) {
                        '<' -> Key("⌫", "Стереть", Color.White, Ink.pen, Modifier.weight(1f), true, onErase)
                        '>' -> Key("ОК", "Ответить", if (canSend) Ink.green else Ink.grid, if (canSend) Color.White else Ink.soft, Modifier.weight(1f), canSend, onOk)
                        else -> Key("$c", "$c", Color.White, Ink.pen, Modifier.weight(1f), true) { onDigit("$c") }
                    }
                }
            }
        }
    }

@Composable
private fun Key(text: String, label: String, fill: Color, ink: Color, modifier: Modifier, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier.fillMaxHeight().clip(shape).background(fill).border(2.dp, if (enabled) Ink.pen else Ink.grid, shape)
            .clickable(enabled = enabled, onClick = onClick).testTag("key-$label").semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.headlineMedium, color = ink) }
}

@Composable
fun OutcomeScreen(outcome: Screen.Outcome, state: AppState, app: LearnApp, nav: Nav) {
    val game = outcome.game
    val spec = game.spec
    val grade = Grade.of(game.answers)
    val passed = spec.passPercent?.let { grade.percent >= it }
    val title = when (spec.mode) {
        Mode.BOSS -> if (game.won) "Победа!" else "Монстр пока сильнее"
        Mode.TASK -> if (passed == true) "Задание сдано!" else "Почти получилось"
        Mode.BLITZ -> if (state.student.blitzBest > outcome.before.blitzBest) "Новый рекорд!" else "Время!"
        Mode.TRAIN -> "Тренировка закончена"
    }
    Page(null, null) {
        if (spec.mode == Mode.BOSS) {
            Monster(spec.tables.singleOrNull() ?: 10, if (game.won) Mood.BEATEN else Mood.SLY, Modifier.fillMaxWidth().height(200.dp))
        }
        Text(title, Modifier.testTag("outcome"), style = MaterialTheme.typography.headlineLarge)
        if (game.won) Text("★".repeat(game.stars) + "☆".repeat(3 - game.stars), style = MaterialTheme.typography.displayLarge, color = Ink.violet)
        Text(
            "Верно ${grade.correct} из ${grade.total} (${grade.percent}%), время ${duration(grade.ms)}",
            style = MaterialTheme.typography.bodyLarge,
        )
        if (passed == false) Text("Чтобы сдать, нужно ${spec.passPercent}%.", style = MaterialTheme.typography.bodyLarge)
        if (game.won && game.stars < 3) Soft("Три звезды дают за победу без ошибок и быстрее 5 секунд на пример.")

        SpeedChange(spec, outcome, state)
        val levelBefore = PlayerLevel.of(outcome.before.xp).level
        val levelNow = PlayerLevel.of(state.student.xp).level
        if (levelNow > levelBefore) {
            Card(fill = Ink.marker) { Text("Новый уровень: $levelNow!", style = MaterialTheme.typography.headlineMedium) }
        }
        Soft("+${state.student.xp - outcome.before.xp} очков")
        LevelBar(state.student.xp)

        if (grade.mistakes.isNotEmpty()) {
            Card {
                Text("Запомни", style = MaterialTheme.typography.titleMedium)
                grade.mistakes.map { it.question }.distinctBy { it.key }.forEach {
                    Text("${it.text} = ${it.answer}", style = MaterialTheme.typography.titleMedium, color = Ink.green)
                    Soft(Questions.hint(it))
                }
            }
        }
        if (state.code != null) Soft("Результат отправлен. Если интернета нет, он уйдёт позже сам.")
        if (passed != true) PlainButton("Ещё раз") { nav.play(again(spec, state.student), app) }
        BigButton("На главную", onClick = nav::home)
    }
}

/** Та же игра с учётом того, что изменилось: скорость монстра, набор примеров. */
private fun again(spec: GameSpec, s: StudentData): GameSpec {
    val level = spec.levelId?.let(Level::byId)
    val task = s.tasks.find { it.task.id == spec.taskId }?.task
    return when {
        level != null -> GameSpec.boss(level, s.speed(level))
        task != null -> GameSpec.task(task, s.journal.stats, today())
        spec.pool != null -> GameSpec.smart(s.journal.stats, today())
        else -> spec
    }
}

@Composable
private fun SpeedChange(spec: GameSpec, outcome: Screen.Outcome, state: AppState) {
    val level = spec.levelId?.let(Level::byId) ?: return
    val before = outcome.before.speed(level)
    val now = state.student.speed(level)
    val seconds = GameSpec.SPEEDS[now]
    when {
        now > before -> Card(fill = Ink.greenSoft) {
            Text("Монстр ускорился: теперь $seconds с на пример", style = MaterialTheme.typography.titleMedium)
        }
        now < before -> Card {
            Text("Монстр замедлился: теперь $seconds с на пример", style = MaterialTheme.typography.titleMedium)
        }
    }
}
