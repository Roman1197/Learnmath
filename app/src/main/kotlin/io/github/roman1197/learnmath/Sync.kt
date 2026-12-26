package io.github.roman1197.learnmath

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.roman1197.learnmath.core.AppState
import io.github.roman1197.learnmath.core.Body
import io.github.roman1197.learnmath.core.Envelope
import io.github.roman1197.learnmath.core.NetMessage
import io.github.roman1197.learnmath.core.Notice
import io.github.roman1197.learnmath.core.Ntfy
import io.github.roman1197.learnmath.core.Role
import io.github.roman1197.learnmath.core.SecureTopic
import io.github.roman1197.learnmath.core.newId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Обмен с другим телефоном. Экран, сервис и фоновая задача пользуются одним экземпляром. */
class SyncManager(private val context: Context, private val store: Store) {
    private data class Link(val role: Role, val code: String) {
        val mine = SecureTopic(code, role)
        val theirs = SecureTopic(code, if (role == Role.ADMIN) Role.STUDENT else Role.ADMIN)
    }

    private val ntfy = Ntfy()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sending = Mutex()
    private var listeners = 0
    private var listening: Job? = null

    private val _online = MutableStateFlow<Boolean?>(null)
    /** null, пока ещё не пробовали связаться. */
    val online: StateFlow<Boolean?> = _online

    private fun link(s: AppState): Link? {
        val role = s.role ?: return null
        return Link(role, s.code ?: return null)
    }

    /** Забрать новое и отправить накопившееся. false, если связи нет. */
    suspend fun syncOnce(): Boolean {
        val link = link(store.now) ?: return true
        return try {
            receive(link, ntfy.poll(link.theirs.name, store.now.channel(link.role).since))
            // Роль могли сменить сразу после отправки задания или игры: досылаем и то, что осталось от другой роли.
            Role.entries.forEach { sendDue(Link(it, link.code)) }
            _online.value = true
            true
        } catch (e: IOException) {
            Log.w(TAG, "Нет связи: ${e.message}")
            _online.value = false
            false
        }
    }

    private suspend fun receive(link: Link, messages: List<NetMessage>) {
        if (messages.isEmpty()) return
        val (acks, notices) = store.updateWith { s ->
            // Пока шёл запрос, код или роль могли смениться.
            if (link(s) != link) return@updateWith s to (emptyList<String>() to emptyList<Notice>())
            val r = s.channel(link.role).receive(link.theirs, messages)
            var next = s.withChannel(link.role, r.channel)
            val found = r.bodies.mapNotNull { body ->
                val (applied, notice) = next.apply(link.role, body)
                next = applied
                notice
            }
            next to (r.ackIds to found)
        }
        Log.i(TAG, "${link.role}: пришло ${messages.size}, новых событий ${notices.size}")
        notices.forEach { Notify.show(context, it) }
        if (acks.isNotEmpty()) ntfy.publish(link.mine.name, link.mine.seal(Envelope(newId(), Body.Ack(acks))))
    }

    private suspend fun sendDue(link: Link) = sending.withLock {
        if (store.now.code != link.code) return@withLock
        val active = store.now.role == link.role
        // Подтверждения читает только активная роль, поэтому неактивная отправляет по одному разу, без повторов.
        store.now.channel(link.role).due(System.currentTimeMillis()).filter { active || it.lastSent == 0L }.forEach { item ->
            ntfy.publish(link.mine.name, link.mine.seal(item.envelope))
            Log.i(TAG, "${link.role}: отправлено ${item.envelope.body::class.simpleName}")
            store.update {
                if (it.code != link.code) it
                else it.withChannel(link.role, it.channel(link.role).markSent(item.envelope.id, System.currentTimeMillis()))
            }
        }
    }

    /** Отправить сейчас, а если сети нет, то как только появится, даже если приложение закроют. */
    fun flush() {
        scope.launch {
            if (!syncOnce()) SyncWorker.whenOnline(context)
        }
    }

    @Synchronized
    fun startListening() {
        if (listeners++ > 0) return
        listening = scope.launch {
            store.state.map(::link).distinctUntilChanged().collectLatest { link ->
                if (link != null) listen(link)
            }
        }
    }

    @Synchronized
    fun stopListening() {
        if (--listeners == 0) listening?.cancel()
    }

    private suspend fun listen(link: Link) {
        var pause = 2_000L
        while (true) {
            if (syncOnce()) {
                pause = 2_000L
                try {
                    coroutineScope {
                        val catchUp = launch { catchUp(link) }
                        ntfy.stream(link.theirs.name, store.now.channel(link.role).since) { receive(link, listOf(it)) }
                        catchUp.cancel()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    Log.i(TAG, "Поток прервался: ${e.message}")
                }
            }
            delay(pause)
            pause = minOf(pause * 2, 5 * 60_000L)
        }
    }

    /**
     * Сервер кладёт сообщения в кэш с задержкой, и отправленное между опросом и открытием потока
     * не видно ни там, ни там. Поэтому переспрашиваем вскоре после подключения и дальше изредка.
     */
    private suspend fun catchUp(link: Link) {
        for (wait in listOf(3_000L, 10_000L, 30_000L)) {
            delay(wait)
            if (link(store.now) == link) syncOnce()
        }
        while (true) {
            delay(10 * 60_000L)
            if (link(store.now) == link) syncOnce()
        }
    }

    private companion object {
        const val TAG = "Sync"
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = if (applicationContext.app.sync.syncOnce()) Result.success() else Result.retry()

    companion object {
        private val connected = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "sync", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(connected).build(),
            )
        }

        fun whenOnline(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "flush", ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(connected)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build(),
            )
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Работает и при пустом намерении: здесь только перезапуск собственного сервиса.
        LiveService.refresh(context)
    }
}
