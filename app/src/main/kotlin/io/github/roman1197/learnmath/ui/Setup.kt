package io.github.roman1197.learnmath.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import io.github.roman1197.learnmath.Notify
import io.github.roman1197.learnmath.core.AppState
import io.github.roman1197.learnmath.core.PairCode
import io.github.roman1197.learnmath.core.Role

@Composable
fun SetupScreen(state: AppState, app: LearnApp) {
    var joining by rememberSaveable { mutableStateOf(false) }
    if (joining) {
        JoinScreen(state, app) { joining = false }
        return
    }
    Page(null, null) {
        Monster(7, Mood.SLY, Modifier.fillMaxWidth().height(200.dp))
        Text("Монстры таблицы", style = MaterialTheme.typography.headlineLarge)
        Text("Кто будет пользоваться этим телефоном?", style = MaterialTheme.typography.bodyLarge)
        BigButton("Я учусь") { joining = true }
        PlainButton("Я отправляю задания") {
            app.store.update { it.copy(role = Role.ADMIN, code = it.code ?: PairCode.generate()) }
        }
        Soft("На одном телефоне выбирают «Я учусь», на другом «Я отправляю задания». Второй телефон получает уведомления.")
    }
}

@Composable
private fun JoinScreen(state: AppState, app: LearnApp, onBack: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(state.student.name) }
    var code by rememberSaveable { mutableStateOf("") }
    val parsed = PairCode.parse(code)
    Page("Знакомство", onBack) {
        OutlinedTextField(
            name, { name = it.take(30) }, Modifier.fillMaxWidth().testTag("name"),
            label = { Text("Как тебя зовут?") }, singleLine = true,
        )
        OutlinedTextField(
            code, { code = it.take(500) }, Modifier.fillMaxWidth().testTag("code"),
            label = { Text("Код связи") },
            supportingText = {
                Text(
                    when {
                        parsed != null -> "Код подходит"
                        code.isBlank() -> "Вставь сообщение с кодом целиком"
                        else -> "В коде 16 букв и цифр. Проверь, что он вставлен полностью"
                    },
                )
            },
        )
        BigButton("Начать", enabled = name.isNotBlank() && parsed != null) {
            app.store.update { it.joinAsStudent(parsed!!, name.trim()) }
            app.sync.flush()
        }
        PlainButton("Пока без кода") {
            app.store.update { it.copy(role = Role.STUDENT, student = it.student.copy(name = name.trim())) }
        }
        Soft("Без кода можно играть, но задания и уведомления работать не будут. Код добавляется позже в настройках.")
    }
}

fun shareCode(context: Context, code: String) {
    val text = "Код связи для «Монстры таблицы»: ${PairCode.format(code)}\n" +
        "Открой приложение, нажми «Я учусь» и вставь это сообщение."
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, "Отправить код"))
}

@Composable
fun SettingsScreen(state: AppState, app: LearnApp, nav: Nav) {
    val context = LocalContext.current
    var switching by remember { mutableStateOf(false) }
    var resetting by remember { mutableStateOf(false) }
    val admin = state.role == Role.ADMIN

    Page("Настройки", nav::home) {
        if (admin && state.code != null) {
            Card {
                Text("Код связи", style = MaterialTheme.typography.titleMedium)
                Text(PairCode.format(state.code!!), Modifier.testTag("pairCode"), style = MaterialTheme.typography.bodyLarge)
                Soft("Не публикуй его: кто знает код, может читать результаты и отправлять задания.")
                PlainButton("Отправить код") { shareCode(context, state.code!!) }
                PlainButton("Создать новый код", color = Ink.red) { resetting = true }
            }
        }
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Уведомлять сразу", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Switch(state.instantOn, { on -> app.store.update { it.copy(instant = on) } })
            }
            Soft(
                if (state.instantOn) "Приложение держит связь, поэтому в шторке есть тихая строка «На связи»."
                else "Новое проверяется примерно раз в 15 минут и при открытии приложения.",
            )
        }
        BackgroundHelp()
        if (state.code == null || !admin) {
            PlainButton(if (state.code == null) "Ввести код связи" else "Изменить имя или код") {
                nav.home()
                app.store.update { it.copy(role = null) }
            }
        }
        PlainButton(if (admin) "Перейти в режим ученицы" else "Перейти в режим админа") {
            if (admin) {
                nav.home()
                app.store.update { it.joinAsStudent(it.code!!, it.student.name.ifBlank { "Проверка" }) }
                app.sync.flush()
            } else {
                switching = true
            }
        }
        if (admin) Soft("Так можно проверить всё на одном телефоне. Чтобы вернуться, понадобятся первые 4 знака кода связи.")
    }

    if (switching) SwitchDialog(state, app, nav) { switching = false }
    if (resetting) {
        AlertDialog(
            onDismissRequest = { resetting = false },
            title = { Text("Создать новый код?") },
            text = { Text("Телефон ученицы отвяжется, и ей придётся ввести новый код. История останется.") },
            confirmButton = {
                TextButton({ app.store.update { it.newPair(PairCode.generate()) }; resetting = false }) { Text("Создать") }
            },
            dismissButton = { TextButton({ resetting = false }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun SwitchDialog(state: AppState, app: LearnApp, nav: Nav, close: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    val right = state.code == null || typed.trim().uppercase() == state.code!!.take(4)
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Режим админа") },
        text = {
            if (state.code != null) {
                OutlinedTextField(
                    typed, { typed = it.take(4) }, Modifier.testTag("pin"),
                    label = { Text("Первые 4 знака кода связи") }, singleLine = true,
                )
            } else {
                Text("Этот телефон будет отправлять задания.")
            }
        },
        confirmButton = {
            TextButton({
                nav.home()
                app.store.update { it.copy(role = Role.ADMIN, code = it.code ?: PairCode.generate()) }
                close()
            }, enabled = right) { Text("Перейти") }
        },
        dismissButton = { TextButton(close) { Text("Отмена") } },
    )
}

/** Без этих разрешений телефон усыпляет приложение и уведомления опаздывают. */
@SuppressLint("BatteryLife")
@Composable
fun BackgroundHelp() {
    val context = LocalContext.current
    val power = context.getSystemService(PowerManager::class.java)
    val awake = power.isIgnoringBatteryOptimizations(context.packageName)
    val allowed = Notify.allowed(context)
    if (awake && allowed) return
    Card(fill = Ink.marker) {
        Text("Чтобы уведомления не терялись", style = MaterialTheme.typography.titleMedium)
        if (!allowed) {
            PlainButton("Разрешить уведомления") {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            }
        }
        if (!awake) {
            PlainButton("Разрешить работу в фоне") {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
                )
            }
        }
    }
}
