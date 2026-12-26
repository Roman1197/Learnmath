package io.github.roman1197.learnmath

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.roman1197.learnmath.core.Mode
import io.github.roman1197.learnmath.core.Notice
import io.github.roman1197.learnmath.core.Result
import io.github.roman1197.learnmath.core.Task

object Notify {
    const val LIVE_ID = 1
    private const val EVENTS = "events"
    private const val LIVE = "live"

    fun createChannels(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(
            listOf(
                NotificationChannel(EVENTS, "Задания и результаты", NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(LIVE, "Постоянная связь", NotificationManager.IMPORTANCE_MIN),
            ),
        )
    }

    fun allowed(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED)

    fun show(context: Context, notice: Notice) {
        val (id, title, text) = when (notice) {
            is Notice.TaskArrived -> Triple(
                notice.task.id, "Новое задание: ${notice.task.title}",
                notice.task.note.ifBlank { "${notice.task.count} примеров. Открой и реши!" },
            )
            is Notice.ResultArrived -> Triple(notice.result.id, resultTitle(notice.result, notice.task), resultText(notice.result))
            is Notice.StudentConnected -> Triple("hello", "Телефоны связаны", "${notice.name} на связи, можно отправлять задания")
        }
        if (!allowed(context)) return
        val n = NotificationCompat.Builder(context, EVENTS)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(0xFF5B49D6.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open(context))
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, 2, n)
        } catch (_: SecurityException) {
            // Разрешение отозвали между проверкой и показом. Результат всё равно виден в приложении.
        }
    }

    fun live(context: Context): Notification = NotificationCompat.Builder(context, LIVE)
        .setSmallIcon(R.drawable.ic_notify)
        .setContentTitle("На связи")
        .setContentText("Уведомления придут сразу")
        .setOngoing(true)
        .setContentIntent(open(context))
        .build()

    private fun open(context: Context) = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
    )
}

fun resultTitle(r: Result, task: Task?): String = when {
    task != null && r.grade.percent >= task.passPercent -> "Задание сдано: ${r.title}"
    task != null -> "Задание пока не сдано: ${r.title}"
    r.mode == Mode.BOSS && r.won == true -> "Победа: ${r.title}"
    else -> r.title
}

fun resultText(r: Result): String {
    val g = r.grade
    val base = "Верно ${g.correct} из ${g.total} (${g.percent}%) за ${duration(g.ms)}"
    val wrong = g.mistakes.take(5).joinToString(", ") { it.question.text }
    return if (wrong.isEmpty()) "$base. Без ошибок!" else "$base. Ошибки: $wrong"
}

fun duration(ms: Long): String {
    val s = ms / 1000
    return if (s < 60) "$s с" else "${s / 60} мин ${s % 60} с"
}
