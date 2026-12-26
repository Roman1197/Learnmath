package io.github.roman1197.learnmath.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.roman1197.learnmath.LearnApp
import io.github.roman1197.learnmath.Nav
import io.github.roman1197.learnmath.Screen
import io.github.roman1197.learnmath.core.AppState
import io.github.roman1197.learnmath.core.Body
import io.github.roman1197.learnmath.core.Op
import io.github.roman1197.learnmath.core.PairCode
import io.github.roman1197.learnmath.core.Result
import io.github.roman1197.learnmath.core.SentTask
import io.github.roman1197.learnmath.core.Task
import io.github.roman1197.learnmath.core.newId
import io.github.roman1197.learnmath.core.weakSpots
import io.github.roman1197.learnmath.duration
import io.github.roman1197.learnmath.resultTitle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val AUTO = -1
private const val NO_LIMIT = 0
private val dateFormat = DateTimeFormatter.ofPattern("dd.MM HH:mm")
private fun date(ms: Long) = dateFormat.format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

@Composable
fun AdminHome(state: AppState, online: Boolean?, app: LearnApp, nav: Nav) {
    val a = state.admin
    val context = LocalContext.current
    var deleting by remember { mutableStateOf<SentTask?>(null) }
    val undelivered = a.channel.outbox.mapNotNull { (it.envelope.body as? Body.NewTask)?.task?.id }.toSet()

    Page(null, null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Задания", style = MaterialTheme.typography.headlineMedium)
                Soft(a.studentName?.let { "На связи: $it" } ?: "Телефон ученицы ещё не подключён")
            }
            SettingsButton(nav)
        }
        if (online == false) {
            Card(fill = Ink.redSoft, line = Ink.red) {
                Text("Нет связи с сервером. Всё отправится само, когда появится интернет.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (a.studentName == null) {
            Card(fill = Ink.marker) {
                Text("Подключи телефон ученицы", style = MaterialTheme.typography.titleMedium)
                Text("Установи на нём это же приложение, выбери «Я учусь» и введи код:", style = MaterialTheme.typography.bodyMedium)
                Text(PairCode.format(state.code.orEmpty()), Modifier.testTag("pairCode"), style = MaterialTheme.typography.titleMedium)
                PlainButton("Отправить код") { shareCode(context, state.code.orEmpty()) }
            }
        }
        BackgroundHelp()
        BigButton("Новое задание") { nav.go(Screen.NewTask) }
        PlainButton("Статистика") { nav.go(Screen.Progress) }

        val weak = a.weakSpots()
        if (weak.isNotEmpty()) {
            Card {
                Text("Чаще всего ошибки здесь", style = MaterialTheme.typography.titleMedium)
                Text(weak.joinToString("    ") { (q, n) -> "${q.text} ($n)" }, style = MaterialTheme.typography.bodyLarge)
            }
        }

        if (a.tasks.isEmpty()) Soft("Здесь появятся отправленные задания и их результаты.")
        a.tasks.take(20).forEach { sent ->
            val fill = if (sent.passed) Ink.greenSoft else androidx.compose.ui.graphics.Color.White
            Card(Modifier.testTag("sent"), fill = fill) {
                Text(sent.task.title, style = MaterialTheme.typography.titleMedium)
                Soft(describe(sent.task))
                Text(
                    when {
                        sent.passed -> "Сдано"
                        sent.results.isNotEmpty() -> "Попыток: ${sent.results.size}, пока не сдано"
                        sent.task.id in undelivered -> "Отправлено, ждём, когда телефон ученицы получит"
                        else -> "Получено, ещё не решено"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                sent.results.sortedByDescending { it.finishedAt }.take(5).forEach { ResultLine(it, nav) }
                TextButton({ deleting = sent }) { Text("Удалить", color = Ink.red) }
            }
        }
        if (a.freeResults.isNotEmpty()) {
            Text("Игры без задания", style = MaterialTheme.typography.headlineMedium)
            a.freeResults.take(20).forEach { r ->
                Card(onClick = { nav.go(Screen.ResultDetail(r.id)) }) {
                    Text(resultTitle(r, null), style = MaterialTheme.typography.titleMedium)
                    Soft("${date(r.finishedAt)}   верно ${r.grade.correct} из ${r.grade.total}, ${duration(r.grade.ms)}")
                }
            }
        }
    }

    deleting?.let { sent ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Удалить задание?") },
            text = { Text("«${sent.task.title}» исчезнет на обоих телефонах вместе с результатами.") },
            confirmButton = {
                TextButton({
                    app.store.update { it.cancelTask(sent.task.id) }
                    app.sync.flush()
                    deleting = null
                }) { Text("Удалить", color = Ink.red) }
            },
            dismissButton = { TextButton({ deleting = null }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun ResultLine(r: Result, nav: Nav) = PlainButton(
    "${date(r.finishedAt)}: ${r.grade.correct} из ${r.grade.total}, ${duration(r.grade.ms)}", Modifier.testTag("result"),
) { nav.go(Screen.ResultDetail(r.id)) }

@Composable
fun NewTaskScreen(app: LearnApp, nav: Nav) {
    var tables by rememberSaveable { mutableStateOf(listOf<Int>()) }
    var ops by rememberSaveable { mutableStateOf(listOf(Op.MUL)) }
    var count by rememberSaveable { mutableStateOf(20) }
    var seconds by rememberSaveable { mutableStateOf(AUTO) }
    var smart by rememberSaveable { mutableStateOf(false) }
    var pass by rememberSaveable { mutableStateOf(90) }
    var note by rememberSaveable { mutableStateOf("") }

    @Composable
    fun <T> options(label: String, values: List<Pair<T, String>>, current: T, pick: (T) -> Unit) {
        Text(label, style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            values.forEach { (v, text) -> Choice(text, v == current, Modifier.weight(1f).testTag("$label: $text")) { pick(v) } }
        }
    }

    Page("Новое задание", nav::home) {
        options("Какие примеры", listOf(false to "Выбрать таблицы", true to "Умный подбор"), smart) { smart = it }
        if (smart) {
            Soft("Приложение возьмёт то, где чаще ошибки, что пора повторить, и немного нового.")
        } else {
            OpPicker(ops.toSet()) { ops = it.toList() }
            Text("Таблицы", style = MaterialTheme.typography.titleMedium)
            TablePicker(tables.toSet()) { tables = it.sorted() }
            PlainButton("Вся таблица") { tables = (2..9).toList() }
        }
        options("Сколько примеров", listOf(10, 20, 30, 50).map { it to "$it" }, count) { count = it }
        options("Секунд на пример", listOf(AUTO to "авто", NO_LIMIT to "нет", 15 to "15", 10 to "10", 6 to "6"), seconds) { seconds = it }
        if (seconds == AUTO) Soft("Чем быстрее решаются примеры, тем меньше времени даётся: от 15 до 5 секунд.")
        options("Чтобы сдать, верно", listOf(80, 90, 100).map { it to "$it%" }, pass) { pass = it }
        OutlinedTextField(
            note, { note = it.take(200) }, Modifier.fillMaxWidth(), label = { Text("Сообщение (необязательно)") },
        )
        BigButton("Отправить задание", enabled = smart || (tables.isNotEmpty() && ops.isNotEmpty())) {
            val sign = ops.sorted().joinToString(" и ") { if (it == Op.MUL) "×" else "÷" }
            val title = if (smart) "Умное задание" else if (tables.size == 8) "Вся таблица: $sign" else "Таблица $sign ${tables.joinToString(", ")}"
            val task = Task(
                id = newId(), title = title,
                tables = if (smart) (2..9).toList() else tables, ops = if (smart) Op.entries else ops,
                count = count, secondsPerQuestion = seconds.takeIf { it > 0 }, passPercent = pass,
                note = note.trim(), createdAt = System.currentTimeMillis(), smart = smart, autoTime = seconds == AUTO,
            )
            app.store.update { it.sendTask(task) }
            app.sync.flush()
            nav.home()
        }
        if (!smart && (tables.isEmpty() || ops.isEmpty())) Soft("Выбери действие и хотя бы одну таблицу.")
    }
}

@Composable
fun ResultScreen(state: AppState, id: String, nav: Nav) {
    val sent = state.admin.tasks.find { t -> t.results.any { it.id == id } }
    val r = sent?.results?.find { it.id == id } ?: state.admin.freeResults.find { it.id == id }
    Page("Результат", nav::home) {
        if (r == null) {
            Text("Этого результата больше нет.", style = MaterialTheme.typography.bodyLarge)
            return@Page
        }
        val g = r.grade
        Text(resultTitle(r, sent?.task), style = MaterialTheme.typography.titleMedium)
        Text("Верно ${g.correct} из ${g.total} (${g.percent}%)", style = MaterialTheme.typography.headlineMedium)
        Soft("${date(r.finishedAt)}, время ${duration(g.ms)}, в среднем ${"%.1f".format(g.ms / 1000.0 / maxOf(1, g.total))} с на пример")
        Card {
            r.decoded.forEach { a ->
                Row {
                    Text(
                        "${a.question.text} = ${a.given ?: "время вышло"}", Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge, color = if (a.correct) Ink.green else Ink.red,
                    )
                    Text(
                        (if (a.correct) "" else "верно ${a.question.answer}   ") + "%.1f с".format(a.ms / 1000.0),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}
