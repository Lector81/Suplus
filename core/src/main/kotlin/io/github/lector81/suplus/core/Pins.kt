package io.github.lector81.suplus.core

import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlin.concurrent.thread

/** Kod PIN do ustawien. Zapisany jest tylko skrot z losowa sola, nie sam kod. */
object Pins {
    const val LENGTH = 4
    const val TRIES = 5
    private const val ROUNDS = 5000

    fun ok(pin: String) = pin.length == LENGTH && pin.all { it in '0'..'9' }
    fun make(pin: String): String = ByteArray(16).also { SecureRandom().nextBytes(it) }.let { salt -> hex(salt) + ":" + hash(pin, salt) }
    fun fits(pin: String, stored: String): Boolean {
        val salt = stored.substringBefore(':').chunked(2).map { (it.toIntOrNull(16) ?: return false).toByte() }.toByteArray()
        if (salt.size != 16 || !ok(pin)) return false
        return MessageDigest.isEqual(hash(pin, salt).toByteArray(), stored.substringAfter(':').toByteArray())
    }

    private fun hash(pin: String, salt: ByteArray) = hex(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), salt, ROUNDS, 256)).encoded)
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
}

/** Wynik sprawdzenia identyfikatora dostepu, jak w SuplaWatch. */
enum class Access(val text: String) {
    OK(""),
    BAD("SUPLA odrzuciła te dane. Sprawdź, czy to numer i hasło identyfikatora dostępu, a nie lokalizacji lub aplikacji."),
    OTHER("Ten identyfikator jest z innego konta SUPLA niż panel."),
    DISABLED("Ten identyfikator dostępu jest wyłączony albo nieaktywny."),
    NET("Nie udało się połączyć z SUPLA. Sprawdź internet i spróbuj ponownie.");

    companion object {
        fun of(code: Int) = when (code) {
            P.RESULT_TRUE, P.CODE_OFFLINE -> OK              // dane poprawne, a kanal nalezy do tego konta
            36, 34 -> OTHER                                  // CLIENT_NOT_EXISTS, SUBJECT_NOT_FOUND: haslo dobre, ale to inne konto
            9, 11, 31 -> DISABLED                            // ACCESSID_DISABLED, CLIENT_DISABLED, INACTIVE
            4 -> NET                                         // TEMPORARILY_UNAVAILABLE
            else -> BAD
        }
    }
}

/**
 * Potwierdza numer i haslo identyfikatora dostepu z SUPLA Cloud. Pyta o kanal [channel], ktory panel na pewno widzi: po nim serwer
 * rozpoznaje wlasciwe konto. Osobne polaczenie, bez rejestracji, wiec na koncie nic sie nie zmienia.
 */
fun checkAccess(connector: Connector, id: Identity, access: Int, password: String, channel: Int, waitMs: Long = 15_000): Access {
    if (access <= 0 || password.isEmpty()) return Access.BAD
    if (channel <= 0) return Access.NET
    var version = P.PROTO_VERSION
    repeat(2) {                                              // druga proba po uzgodnieniu starszej wersji protokolu
        var code: Int? = null
        var older = 0
        try {
            val c = connector.open(id.server)
            // gniazdo moze czekac na dane bez konca, wiec po czasie zamyka je drugi watek
            val guard = thread(isDaemon = true) { try { Thread.sleep(waitMs); c.close() } catch (_: InterruptedException) { } catch (_: IOException) { } }
            try {
                c.output.write(encodePacket(version, 1, P.GET_VALUE_WITH_AUTH, le(ByteArray(P.VALUE_WITH_AUTH)).apply {
                    putInt(access)
                    putText(password, P.ACCESS_PASSWORD)
                    putText("", P.EMAIL)                     // pusty e-mail: serwer sprawdza identyfikator, a nie klucz panelu
                    put(id.authKey, 0, P.KEY)
                    put(id.guid, 0, P.KEY)
                    putText(id.server, P.SERVER_NAME)
                    putInt(channel)
                }.array()))
                c.output.flush()
                val reader = PacketReader()
                val buf = ByteArray(2048)
                while (code == null && older == 0) {
                    val n = c.input.read(buf)
                    if (n < 0) break
                    reader.feed(buf.copyOf(n)) { p ->
                        if (p.callId == P.GET_VALUE_RESULT && p.data.size >= 5 && le(p.data).getInt(1) == channel) code = p.data[0].toInt() and 255
                        if (p.callId == P.VERSION_ERROR && p.data.size >= 2) older = p.data[1].toInt() and 255
                    }
                }
            } finally {
                guard.interrupt()
                runCatching { c.close() }
            }
        } catch (_: IOException) {
        } catch (_: ProtocolException) {
        }
        code?.let { return Access.of(it) }
        if (older !in P.PROTO_VERSION_OLDEST until version) return Access.NET
        version = older
    }
    return Access.NET
}
