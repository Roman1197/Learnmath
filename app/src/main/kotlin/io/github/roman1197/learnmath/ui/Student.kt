package io.github.roman1197.learnmath.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.roman1197.learnmath.LearnApp
import io.github.roman1197.learnmath.Nav
import io.github.roman1197.learnmath.Screen
import io.github.roman1197.learnmath.core.AppState
import io.github.roman1197.learnmath.core.FactStat
import io.github.roman1197.learnmath.core.GameSpec
import io.github.roman1197.learnmath.core.Level
import io.github.roman1197.learnmath.core.Op
import io.github.roman1197.learnmath.core.Question
import io.github.roman1197.learnmath.core.StudentData
import io.github.roman1197.learnmath.core.Task
import java.time.LocalDate

fun describe(t: Task): String {
    val ops = t.ops.joinToString(" и ") { if (it == Op.MUL) "умножение" else "деление" }
    val tables = if (t.tables.size == 8) "вся таблица" else "на " + t.tables.sorted().joinToString(", ")
    val time = t.secondsPerQuestion?.let { ", $it с на пример" }.orEmpty()
    return "$ops, $tables. Примеров: ${t.count}$time"
}

@Composable
fun StudentHome(state: AppState, app: LearnApp, nav: Nav) {
    val s = state.student
    var op by rememberSaveable { mutableStateOf(Op.MUL) }
    val streak = s.streakOn(LocalDate.now().toEpochDay())

    Page(null, null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (s.name.isBlank()) "Привет!" else "Привет, ${s.name}!", style = MaterialTheme.typography.headlineMedium)
                Soft("★ ${s.totalStars} из 54" + if (streak > 0) "   Дней подряд: $streak" else "")
            }
            SettingsButton(nav)
        }

        s.tasks.filterNot { it.passed }.forEach { r ->
            Card(Modifier.testTag("task"), fill = Ink.marker, onClick = { nav.play(GameSpec.task(r.task), app) }) {
                Soft("Задание")
                Text(r.task.title, style = MaterialTheme.typography.titleMedium)
                Text(describe(r.task), style = MaterialTheme.typography.bodyMedium)
                if (r.task.note.isNotBlank()) Text("«${r.task.note}»", style = MaterialTheme.typography.bodyMedium)
                val best = r.bestPercent
                Text(
                    if (best == null) "Чтобы сдать, нужно ${r.task.passPercent}%"
                    else "Было $best%, а нужно ${r.task.passPercent}%. Попробуй ещё раз",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("Умножение", op == Op.MUL, Modifier.weight(1f)) { op = Op.MUL }
            Choice("Деление", op == Op.DIV, Modifier.weight(1f)) { op = Op.DIV }
        }
        Level.all(op).chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { LevelTile(it, s, Modifier.weight(1f)) { nav.play(GameSpec.boss(it), app) } }
            }
        }

        BigButton("Блиц: 60 секунд") { nav.go(Screen.Practice(true)) }
        PlainButton("Тренировка без спешки") { nav.go(Screen.Practice(false)) }
        PlainButton("Мои успехи") { nav.go(Screen.Progress) }
    }
}

@Composable
fun SettingsButton(nav: Nav) = Text(
    "Настройки",
    Modifier.clip(RoundedCornerShape(12.dp)).clickable { nav.go(Screen.Settings) }.padding(horizontal = 8.dp, vertical = 14.dp),
    style = MaterialTheme.typography.bodyMedium, color = Ink.violet,
)

@Composable
private fun LevelTile(level: Level, s: StudentData, modifier: Modifier, onClick: () -> Unit) {
    val stars = s.levelStars[level.id] ?: 0
    val open = s.unlocked(level)
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.clip(shape).background(if (stars > 0) Ink.greenSoft else Color.White)
            .border(2.dp, if (open) Ink.pen else Ink.grid, shape)
            .clickable(enabled = open, onClick = onClick).padding(6.dp).testTag("level-${level.id}"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Monster(level.table, if (stars > 0) Mood.BEATEN else Mood.SLY, Modifier.fillMaxWidth().aspectRatio(1.1f), locked = !open)
        Text(
            if (level.isFinal) "Все" else (if (level.op == Op.MUL) "× " else "÷ ") + level.table,
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            if (open) "★".repeat(stars) + "☆".repeat(3 - stars) else "победи всех",
            style = MaterialTheme.typography.bodyMedium, color = if (open) Ink.pen else Ink.soft,
        )
    }
}

@Composable
fun TablePicker(selected: Set<Int>, onChange: (Set<Int>) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    (2..9).chunked(4).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { n ->
                Choice("$n", n in selected, Modifier.weight(1f).testTag("table-$n")) {
                    onChange(if (n in selected) selected - n else selected + n)
                }
            }
        }
    }
}

@Composable
fun OpPicker(selected: Set<Op>, onChange: (Set<Op>) -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    listOf(Op.MUL to "Умножение", Op.DIV to "Деление").forEach { (op, label) ->
        Choice(label, op in selected, Modifier.weight(1f)) { onChange(if (op in selected) selected - op else selected + op) }
    }
}

@Composable
fun PracticeScreen(blitz: Boolean, state: AppState, app: LearnApp, nav: Nav) {
    var tables by rememberSaveable { mutableStateOf((2..9).toList()) }
    var ops by rememberSaveable { mutableStateOf(listOf(Op.MUL)) }
    Page(if (blitz) "Блиц" else "Тренировка", nav::home) {
        Text(
            if (blitz) "Реши как можно больше за 60 секунд." + if (state.student.blitzBest > 0) " Рекорд: ${state.student.blitzBest}." else ""
            else "20 примеров без таймера. Чаще попадаются те, что пока трудные.",
            style = MaterialTheme.typography.bodyLarge,
        )
        OpPicker(ops.toSet()) { ops = it.toList() }
        Text("Какие таблицы?", style = MaterialTheme.typography.titleMedium)
        TablePicker(tables.toSet()) { tables = it.toList() }
        BigButton("Поехали", enabled = tables.isNotEmpty() && ops.isNotEmpty()) {
            nav.play(if (blitz) GameSpec.blitz(tables, ops) else GameSpec.train(tables, ops), app)
        }
        if (tables.isEmpty() || ops.isEmpty()) Soft("Выбери хотя бы одно действие и одну таблицу.")
    }
}

@Composable
fun ProgressScreen(state: AppState, nav: Nav) {
    var op by rememberSaveable { mutableStateOf(Op.MUL) }
    Page("Мои успехи", nav::home) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("Умножение", op == Op.MUL, Modifier.weight(1f)) { op = Op.MUL }
            Choice("Деление", op == Op.DIV, Modifier.weight(1f)) { op = Op.DIV }
        }
        Soft(if (op == Op.MUL) "В клетке ответ: строка × столбец" else "В клетке делимое: раздели его на число строки")
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            GridRow("") { b -> "$b" to null }
            (2..9).forEach { a ->
                GridRow("$a") { b -> "${a * b}" to (state.student.stats[Question(a, b, op).key] ?: FactStat(-1)) }
            }
        }
        Legend(Ink.greenSoft, "знаю быстро")
        Legend(Ink.marker, "ещё учу")
        Legend(Ink.redSoft, "часто ошибаюсь")
        Legend(Color.White, "пока не попадалось")
    }
}

@Composable
private fun GridRow(head: String, cell: (Int) -> Pair<String, FactStat?>) = Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
    Cell(head, Color.Transparent, true, Modifier.weight(1f))
    (2..9).forEach { b ->
        val (text, stat) = cell(b)
        val color = when {
            stat == null -> Color.Transparent
            stat.box < 0 -> Color.White
            stat.box >= 4 -> Ink.greenSoft
            stat.box == 0 -> Ink.redSoft
            else -> Ink.marker
        }
        Cell(text, color, stat == null, Modifier.weight(1f))
    }
}

@Composable
private fun Cell(text: String, color: Color, head: Boolean, modifier: Modifier) = Box(
    modifier.aspectRatio(1f).background(color, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center,
) {
    Text(text, style = if (head) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
}

@Composable
private fun Legend(color: Color, text: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.background(color, RoundedCornerShape(6.dp)).border(1.dp, Ink.soft, RoundedCornerShape(6.dp)).padding(10.dp))
    Text(text, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium)
}
