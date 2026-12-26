package io.github.roman1197.learnmath.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Клиент ntfy: https://docs.ntfy.sh/subscribe/api/ */
class Ntfy(private val baseUrl: String = "https://ntfy.sh") {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS) // сервер шлёт keepalive чаще
        .build()

    suspend fun publish(topic: String, text: String): Unit = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("$baseUrl/$topic").post(text.toRequestBody()).build()
        http.newCall(request).execute().use {
            if (!it.isSuccessful) throw IOException("ntfy publish: HTTP ${it.code}")
        }
    }

    suspend fun poll(topic: String, since: String): List<NetMessage> {
        val list = mutableListOf<NetMessage>()
        read("$baseUrl/$topic/json?poll=1&since=$since") { list += it }
        return list
    }

    /** Держит соединение и отдаёт сообщения сразу. Возвращается, когда сервер закрыл поток. */
    suspend fun stream(topic: String, since: String, onMessage: suspend (NetMessage) -> Unit) =
        read("$baseUrl/$topic/json?since=$since", onMessage)

    private suspend fun read(url: String, onMessage: suspend (NetMessage) -> Unit) = withContext(Dispatchers.IO) {
        val call = http.newCall(Request.Builder().url(url).build())
        coroutineScope {
            // Чтение сокета блокирующее, поэтому при отмене закрываем его из соседней корутины.
            val closer = launch {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) throw IOException("ntfy read: HTTP ${response.code}")
                    val source = response.body.source()
                    while (true) {
                        val line = source.readUtf8Line() ?: break
                        ensureActive()
                        parse(line)?.let { onMessage(it) }
                    }
                }
            } catch (e: IOException) {
                ensureActive() // сокет закрыла отмена, а не обрыв связи
                throw e
            } finally {
                closer.cancel()
            }
        }
    }

    private fun parse(line: String): NetMessage? = runCatching {
        val o = AppJson.parseToJsonElement(line).jsonObject
        if (o["event"]?.jsonPrimitive?.content != "message") return null
        NetMessage(
            o.getValue("id").jsonPrimitive.content,
            o.getValue("time").jsonPrimitive.long,
            o["message"]?.jsonPrimitive?.content.orEmpty(),
        )
    }.getOrNull()
}
