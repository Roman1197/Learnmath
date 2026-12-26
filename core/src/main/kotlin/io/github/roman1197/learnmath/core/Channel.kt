package io.github.roman1197.learnmath.core

import kotlinx.serialization.Serializable

/** Сообщение, как его отдаёт сервер. */
data class NetMessage(val id: String, val time: Long, val text: String)

@Serializable
data class OutItem(val envelope: Envelope, val lastSent: Long = 0)

/**
 * Надёжная доставка поверх сервера, который хранит сообщения только 12 часов.
 * Каждое сообщение лежит в [outbox] и отправляется повторно, пока другая сторона не подтвердит его.
 */
@Serializable
data class Channel(
    val outbox: List<OutItem> = emptyList(),
    val seen: List<String> = emptyList(),
    val seenNet: List<String> = emptyList(),
    val lastTime: Long = 0,
) {
    fun enqueue(body: Body, id: String = newId()): Channel = copy(outbox = outbox + OutItem(Envelope(id, body)))

    /** С какого момента спрашивать сервер. Запас нужен, потому что сообщения попадают в кэш с задержкой. */
    val since: String get() = if (lastTime == 0L) "all" else (lastTime - 600).toString()

    fun due(now: Long): List<OutItem> =
        outbox.filter { it.lastSent == 0L || now - it.lastSent >= RESEND_MS || it.lastSent > now }

    fun markSent(id: String, now: Long): Channel =
        copy(outbox = outbox.map { if (it.envelope.id == id) it.copy(lastSent = now) else it })

    data class Received(val channel: Channel, val bodies: List<Body>, val ackIds: List<String>)

    fun receive(topic: SecureTopic, messages: List<NetMessage>): Received {
        var out = outbox
        val known = seen.toMutableList()
        val bodies = mutableListOf<Body>()
        val acks = mutableListOf<String>()
        val fresh = messages.filter { it.id !in seenNet }.distinctBy { it.id }
        for (m in fresh) {
            val e = topic.open(m.text) ?: continue
            if (e.body is Body.Ack) {
                val ids = e.body.ids.toSet()
                out = out.filterNot { it.envelope.id in ids }
            } else {
                acks += e.id // повторное сообщение тоже подтверждаем: первое подтверждение могло потеряться
                if (e.id !in known) {
                    known += e.id
                    bodies += e.body
                }
            }
        }
        return Received(
            Channel(
                out, known.takeLast(500), (seenNet + fresh.map { it.id }).takeLast(300),
                maxOf(lastTime, messages.maxOfOrNull { it.time } ?: 0),
            ),
            bodies, acks,
        )
    }

    companion object {
        const val RESEND_MS = 3 * 60 * 60 * 1000L
    }
}
