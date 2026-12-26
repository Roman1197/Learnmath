package io.github.roman1197.learnmath

import android.Manifest
import android.app.NotificationManager
import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Весь путь на одном телефоне через настоящий сервер: задание, решение, проверка, уведомление. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class FullCycleTest {
    @get:Rule
    val ui = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    private fun shot(name: String) {
        ui.waitForIdle()
        Thread.sleep(400)
        val dir = File(context.getExternalFilesDir(null), "shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use {
            instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun tap(text: String) = ui.onNodeWithText(text).performScrollTo().performClick()

    private fun solve(mistakeAt: Int? = null) {
        var i = 0
        while (ui.onAllNodesWithTag("outcome").fetchSemanticsNodes().isEmpty()) {
            val node = ui.onNodeWithTag("question").fetchSemanticsNode()
            val text = node.config.getOrNull(SemanticsProperties.Text)!!.first().text
            val (a, op, b) = Regex("""(\d+) ([×÷]) (\d+)""").find(text)!!.destructured
            var answer = if (op == "×") a.toInt() * b.toInt() else a.toInt() / b.toInt()
            if (i == mistakeAt) answer += 1
            "$answer".forEach { ui.onNodeWithTag("key-$it").performClick() }
            ui.onNodeWithTag("key-Ответить").performClick()
            ui.waitForIdle()
            if (i == mistakeAt) {
                shot("06-mistake")
                ui.onNodeWithText("Понятно, дальше").performClick()
                ui.waitForIdle()
            }
            i++
        }
    }

    @Test
    fun taskIsSentSolvedCheckedAndReported() {
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        ActivityScenario.launch(MainActivity::class.java).use {
            shot("01-setup")
            tap("Я отправляю задания")
            shot("02-admin-empty")
            val code = context.app.store.now.code!!

            tap("Новое задание")
            shot("03a-new-task-top")
            ui.onNodeWithTag("table-7").performScrollTo().performClick()
            ui.onNodeWithTag("table-8").performScrollTo().performClick()
            tap("Деление")
            ui.onNodeWithTag("Сколько примеров: 10").performScrollTo().performClick()
            shot("03-new-task")
            tap("Отправить задание")

            tap("Настройки")
            tap("Перейти в режим ученицы")
            try {
                ui.waitUntilAtLeastOneExists(hasTestTag("task"), 60_000)
            } finally {
                shot("04-student-home")
            }

            ui.onNodeWithTag("level-MUL-7").performScrollTo().performClick()
            shot("05-boss")
            solve(mistakeAt = 3)
            shot("07-boss-outcome")
            ui.onNodeWithText("Монстр ускорился: теперь 10 с на пример").assertExists()
            tap("На главную")

            ui.onAllNodesWithTag("task").onFirst().performClick()
            shot("08-task")
            solve()
            shot("09-task-outcome")
            tap("На главную")
            tap("Мои успехи")
            shot("10-progress")
            ui.onNodeWithText("Каждый пример").performScrollTo()
            shot("10b-progress-grid")
            ui.onNodeWithText("←").performClick()

            tap("Настройки")
            tap("Перейти в режим админа")
            ui.onNodeWithTag("pin").performTextInput(code.take(4))
            ui.onNodeWithText("Перейти").performClick()
            try {
                ui.waitUntilAtLeastOneExists(hasText("Сдано"), 60_000)
            } finally {
                shot("11-admin-result")
            }

            val titles = context.getSystemService(NotificationManager::class.java).activeNotifications
                .map { it.notification.extras.getString("android.title").orEmpty() }
            assertTrue("$titles", titles.any { it.startsWith("Задание сдано") } && titles.any { it.startsWith("Победа") })

            tap("Статистика")
            ui.onNodeWithText("Секунд на пример").assertExists()
            shot("11b-admin-stats")
            ui.onNodeWithText("←").performClick()
            tap("Новое задание")
            tap("Умный подбор")
            shot("11c-smart-task")
            ui.onNodeWithText("←").performClick()

            ui.onAllNodesWithTag("result").onFirst().performScrollTo().performClick()
            shot("12-result")
            instrumentation.uiAutomation.executeShellCommand("cmd statusbar expand-notifications").close()
            Thread.sleep(1_500)
            shot("13-notifications")
            instrumentation.uiAutomation.executeShellCommand("cmd statusbar collapse").close()
        }
    }
}
