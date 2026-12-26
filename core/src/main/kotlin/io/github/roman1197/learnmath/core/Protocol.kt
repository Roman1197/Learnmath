package io.github.roman1197.learnmath.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
}

@Serializable
enum class Role { ADMIN, STUDENT }

@Serializable
data class Task(
    val id: String,
    val title: String,
    val tables: List<Int>,
    val ops: List<Op>,
    val count: Int,
    val secondsPerQuestion: Int? = null,
    val passPercent: Int = 90,
    val note: String = "",
    val createdAt: Long = 0,
    /** Примеры подбирает телефон ученицы по её ошибкам. */
    val smart: Boolean = false,
    /** Время на пример подстраивается под её скорость. */
    val autoTime: Boolean = false,
) {
    /** Не доверяем числам из сети: слишком большое задание уронило бы приложение. */
    val valid: Boolean
        get() = tables.isNotEmpty() && tables.all { it in 2..10 } && ops.isNotEmpty() && count in 1..MAX_COUNT

    companion object {
        const val MAX_COUNT = 50
    }
}

@Serializable
data class Result(
    val id: String,
    val mode: Mode,
    val title: String,
    val answers: String,
    val finishedAt: Long,
    val taskId: String? = null,
    val won: Boolean? = null,
) {
    val decoded: List<Answer> get() = AnswerCodec.decode(answers)
    val grade: Grade get() = Grade.of(decoded)
}

@Serializable
sealed interface Body {
    @Serializable @SerialName("task")
    data class NewTask(val task: Task) : Body

    @Serializable @SerialName("cancel")
    data class CancelTask(val taskId: String) : Body

    @Serializable @SerialName("result")
    data class Done(val result: Result) : Body

    @Serializable @SerialName("hello")
    data class Hello(val name: String) : Body

    @Serializable @SerialName("ack")
    data class Ack(val ids: List<String>) : Body
}

@Serializable
data class Envelope(val id: String, val body: Body)

fun newId(): String = ByteArray(9).also { SecureRandom().nextBytes(it) }
    .let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }

/** Код связи двух телефонов: 16 знаков, 80 бит. Из него выводятся и адреса, и ключ шифрования. */
object PairCode {
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    fun generate(): String {
        val random = SecureRandom()
        return (1..16).map { ALPHABET[random.nextInt(32)] }.joinToString("")
    }

    fun format(code: String): String = code.chunked(4).joinToString("-")

    /** Принимает и сам код, и целое сообщение, в котором он есть. */
    fun parse(text: String): String? {
        val upper = text.uppercase()
        val grouped = Regex("""(?<![0-9A-Z])[0-9A-Z]{4}(?:-[0-9A-Z]{4}){3}(?![0-9A-Z])""").find(upper)?.value
        val raw = (grouped ?: upper).filterNot { it == '-' || it.isWhitespace() }
            .replace('O', '0').replace('I', '1').replace('L', '1')
        return raw.takeIf { it.length == 16 && it.all { c -> c in ALPHABET } }
    }
}

/** Шифрует сообщения одного направления (AES-256-GCM). Сервер видит только набор байтов. */
class SecureTopic(code: String, from: Role) {
    val name: String = "lm" + sha256("learnmath|topic|$from|$code").joinToString("") { "%02x".format(it) }.take(40)
    private val key = SecretKeySpec(sha256("learnmath|key|$code"), "AES")

    fun seal(envelope: Envelope): String {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val body = cipher(Cipher.ENCRYPT_MODE, iv).doFinal(deflate(AppJson.encodeToString(envelope).toByteArray()))
        return Base64.getEncoder().encodeToString(iv + body)
    }

    /** null, если сообщение чужое или повреждено. */
    fun open(text: String): Envelope? = runCatching {
        val bytes = Base64.getDecoder().decode(text)
        val plain = cipher(Cipher.DECRYPT_MODE, bytes.copyOf(12)).doFinal(bytes, 12, bytes.size - 12)
        AppJson.decodeFromString<Envelope>(inflate(plain).decodeToString())
    }.getOrNull()

    private fun cipher(mode: Int, iv: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, key, GCMParameterSpec(128, iv))
        updateAAD(name.toByteArray())
    }

    private fun sha256(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray())

    private fun deflate(data: ByteArray): ByteArray {
        val d = Deflater(Deflater.BEST_COMPRESSION, true)
        d.setInput(data)
        d.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!d.finished()) out.write(buf, 0, d.deflate(buf))
        d.end()
        return out.toByteArray()
    }

    private fun inflate(data: ByteArray): ByteArray {
        val i = Inflater(true)
        i.setInput(data)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!i.finished()) {
            val n = i.inflate(buf)
            check(n > 0 || i.finished()) { "Обрезанные данные" }
            out.write(buf, 0, n)
            check(out.size() < 100_000) { "Слишком большое сообщение" }
        }
        i.end()
        return out.toByteArray()
    }
}
