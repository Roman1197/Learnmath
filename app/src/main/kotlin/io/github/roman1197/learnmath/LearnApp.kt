package io.github.roman1197.learnmath

import android.app.Application
import android.content.Context
import android.util.AtomicFile
import android.util.Log
import io.github.roman1197.learnmath.core.AppJson
import io.github.roman1197.learnmath.core.AppState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.io.FileNotFoundException

class LearnApp : Application() {
    lateinit var store: Store
        private set
    lateinit var sync: SyncManager
        private set

    override fun onCreate() {
        super.onCreate()
        Notify.createChannels(this)
        store = Store(File(filesDir, "state.json"))
        sync = SyncManager(this, store)
        SyncWorker.schedule(this)
    }
}

val Context.app: LearnApp get() = applicationContext as LearnApp

/** Всё состояние приложения в одном JSON-файле. */
class Store(file: File) {
    private val atomic = AtomicFile(file)
    private val flow = MutableStateFlow(load(file))
    val state: StateFlow<AppState> = flow
    val now: AppState get() = flow.value

    private fun load(file: File): AppState = try {
        AppJson.decodeFromString<AppState>(atomic.readFully().decodeToString()).migrated()
    } catch (_: FileNotFoundException) {
        AppState()
    } catch (e: Exception) {
        // Прогресс дороже: испорченный файл не затираем, а откладываем в сторону.
        Log.e("Store", "state.json не читается", e)
        file.copyTo(File(file.path + ".broken"), overwrite = true)
        AppState()
    }

    @Synchronized
    fun <T> updateWith(change: (AppState) -> Pair<AppState, T>): T {
        val (next, value) = change(flow.value)
        if (next != flow.value) {
            val out = atomic.startWrite()
            try {
                out.write(AppJson.encodeToString(next).toByteArray())
                atomic.finishWrite(out)
            } catch (e: Exception) {
                atomic.failWrite(out)
                throw e
            }
            flow.value = next
        }
        return value
    }

    fun update(change: (AppState) -> AppState) = updateWith { change(it) to Unit }
}
