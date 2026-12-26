package io.github.roman1197.learnmath.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.roman1197.learnmath.Nav
import io.github.roman1197.learnmath.core.AppState
import io.github.roman1197.learnmath.core.DayStat
import io.github.roman1197.learnmath.core.FactStat
import io.github.roman1197.learnmath.core.Journal
import io.github.roman1197.learnmath.core.Op
import io.github.roman1197.learnmath.core.Question
import io.github.roman1197.learnmath.core.Role
import io.github.roman1197.learnmath.today
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val dayFormat = DateTimeFormatter.ofPattern("dd.MM")
private fun dayText(day: Long) = dayFormat.format(LocalDate.ofEpochDay(day))
private fun num(x: Double) = "%.1f".format(x).replace('.', ',')

@Composable
fun StatsScreen(state: AppState, nav: Nav) {
    val admin = state.role == Role.ADMIN
    val journal = if (admin) state.admin.journal else state.student.journal
    val now = today()
    val days = journal.lastDays(now)

    Page(if (admin) "Статистика" else "Мои успехи", nav::home) {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("${journal.mastered(Op.MUL)} из ${Journal.keys(Op.MUL).size}", "умножение выучено", Modifier.weight(1f))
            Tile("${journal.mastered(Op.DIV)} из ${Journal.keys(Op.DIV).size}", "деление выучено", Modifier.weight(1f))
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(journal.weekPercent(now)?.let { "$it%" } ?: "нет", "верно за 7 дней", Modifier.weight(1f))
            Tile(journal.weekSeconds(now)?.let { "${num(it)} с" } ?: "нет", "на пример за 7 дней", Modifier.weight(1f))
        }
        journal.faster(now)?.takeIf { abs(it) >= 0.1 }?.let {
            Card(fill = if (it > 0) Ink.greenSoft else Color.White) {
                Text(
                    "На ${num(abs(it))} с ${if (it > 0) "быстрее" else "медленнее"}, чем неделей раньше",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }

        if (days.any { it.answered > 0 }) {
            Columns("Примеров в день", null, days, { it.answered.toDouble() }) {
                if (it.answered == 0) "не занимались" else "${it.answered}, из них верно ${it.correct}"
            }
            Columns("Секунд на пример", "Чем ниже столбик, тем быстрее.", days, { it.secondsPerAnswer }) {
                if (it.answered == 0) "не занимались" else "${num(it.secondsPerAnswer)} с"
            }
        } else {
            Soft("Графики появятся после первой игры.")
        }
        FactGrid(journal)
    }
}

@Composable
private fun Tile(value: String, label: String, modifier: Modifier) = Card(modifier.fillMaxHeight(), gap = 2.dp) {
    Text(value, style = MaterialTheme.typography.headlineMedium)
    Soft(label)
}

/** Столбики за 14 дней. Нажатие на день показывает его число. */
@Composable
private fun Columns(title: String, note: String?, days: List<DayStat>, value: (DayStat) -> Double, text: (DayStat) -> String) {
    var selected by rememberSaveable { mutableIntStateOf(days.indexOfLast { it.answered > 0 }.coerceAtLeast(0)) }
    val max = days.maxOf(value).coerceAtLeast(0.1)
    Card {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (note != null) Soft(note)
        Text("${dayText(days[selected].day)}: ${text(days[selected])}", style = MaterialTheme.typography.bodyLarge)
        Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            days.forEachIndexed { i, d ->
                Box(
                    Modifier.weight(1f).fillMaxHeight().clickable { selected = i }
                        .semantics { contentDescription = "${dayText(d.day)}: ${text(d)}" },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    val part = (value(d) / max).toFloat()
                    if (part > 0) {
                        Box(
                            Modifier.fillMaxWidth(0.8f).fillMaxHeight(part.coerceAtLeast(0.03f)).background(
                                if (i == selected) Ink.violet else Ink.violetLight,
                                RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
                            ),
                        )
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.soft))
        Row {
            Soft(dayText(days.first().day), Modifier.weight(1f))
            Soft("сегодня")
        }
    }
}

@Composable
private fun FactGrid(journal: Journal) {
    var op by rememberSaveable { mutableStateOf(Op.MUL) }
    Text("Каждый пример", style = MaterialTheme.typography.headlineMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Choice("Умножение", op == Op.MUL, Modifier.weight(1f)) { op = Op.MUL }
        Choice("Деление", op == Op.DIV, Modifier.weight(1f)) { op = Op.DIV }
    }
    Soft(if (op == Op.MUL) "В клетке ответ: строка × столбец" else "В клетке делимое: раздели его на число строки")
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        GridRow("") { b -> "$b" to null }
        (2..9).forEach { a ->
            GridRow("$a") { b -> "${a * b}" to (journal.stats[Question(a, b, op).key] ?: FactStat(-1)) }
        }
    }
    Legend(Ink.greenSoft, "выучено, ответ быстрый")
    Legend(Ink.marker, "ещё в работе")
    Legend(Ink.redSoft, "часто ошибки")
    Legend(Color.White, "пока не попадалось")
}

@Composable
private fun GridRow(head: String, cell: (Int) -> Pair<String, FactStat?>) = Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
    Cell(head, Color.Transparent, true, Modifier.weight(1f))
    (2..9).forEach { b ->
        val (text, stat) = cell(b)
        val color = when {
            stat == null -> Color.Transparent
            stat.box < 0 -> Color.White
            stat.mastered -> Ink.greenSoft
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
