package io.github.lector81.suplus.core

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

enum class Link { NO_CONFIG, CONNECTING, OK, ERROR }

data class LinkStatus(val link: Link, val detail: String = "", val code: Int = 0)

interface Connection : Closeable {
    val input: InputStream
    val output: OutputStream
}

fun interface Connector {
    /** Laczy sie z serwerem SUPLA. Komunikat wyjatku jest pokazywany na ekranie. */
    fun open(host: String): Connection
}

/** Serwer przedstawil inny certyfikat niz dotychczas. */
class CertificateChangedException(message: String) : IOException(message)

/**
 * Klient SUPLA (odpowiednik supla_client.cpp): wlasny watek utrzymuje polaczenie, ponawia je po bledach i wysyla polecenia.
 * Zdarzenia przychodza na watku klienta.
 */
class SuplaClient(
    private val connector: Connector,
    private val identity: () -> Identity?,
    private val inverted: (Int) -> Boolean,
    private val listener: Listener,
    private val retryMs: Long = 3000,
) {
    interface Listener {
        fun onStatus(status: LinkStatus)
        fun onChannels(channels: List<SuplaChannel>)
        fun onLists(scenes: List<Scene>, groups: List<Group>) = Unit
        fun onMessage(text: String)

        /** Serwer odmowil wykonania polecenia. */
        fun onRefused(subject: Int, id: Int, name: String, offline: Boolean, text: String) = onMessage(text)
        fun onRegistered()

        /** Dostep do SUPLA Cloud, o ktory poprosil [askToken]; null = serwer odmowil. */
        fun onToken(token: CloudToken?) = Unit
    }

    companion object {
        const val CODE_NETWORK = -1
        const val CODE_CERTIFICATE = -20
    }

    private sealed class Ev {
        class Data(val session: Int, val bytes: ByteArray) : Ev()
        class Closed(val session: Int) : Ev()
        class Command(val op: Op, val id: Int, val param: Int, val at: Long, val subject: Int = P.SUBJECT_CHANNEL) : Ev()
        class Socket(val id: Int, val offMs: Int) : Ev()
        object Token : Ev()
        object Wake : Ev()
    }

    private val queue = LinkedBlockingQueue<Ev>()
    private var worker: Thread? = null

    @Volatile private var running = false
    @Volatile private var generation = 0
    @Volatile private var connection: Connection? = null
    @Volatile private var settingsNo = 0
    private var sessionNo = 0
    private var version = P.PROTO_VERSION

    @Synchronized
    fun start() {
        if (running) return
        running = true
        val g = ++generation
        queue.clear()
        worker = thread(name = "supla", isDaemon = true) { loop(g) }
    }

    @Synchronized
    fun stop() {
        if (!running) return
        running = false
        generation++
        closeQuietly()
        queue.offer(Ev.Wake)
        worker = null
    }

    /** Zmieniono ustawienia polaczenia albo wrocila siec: polacz od razu, bez czekania. */
    fun reconnect() {
        if (!running) return
        settingsNo++
        closeQuietly()
        queue.offer(Ev.Wake)
    }

    /** Jak [reconnect], ale nie przerywa dzialajacego polaczenia. */
    fun retryNow() {
        if (running) queue.offer(Ev.Wake)
    }

    fun send(op: Op, id: Int, param: Int = 0) {
        if (running) queue.offer(Ev.Command(op, id, param, now())) else listener.onMessage("Brak połączenia z SUPLA")
    }

    fun sendGroup(op: Op, id: Int, param: Int = 0) = sendTo(P.SUBJECT_GROUP, op, id, param)

    /** Gniazdko z ladowarka tabletu, bez komunikatow: wylacza je na [offMs] milisekund, a przy 0 wlacza. */
    fun socket(id: Int, offMs: Int) {
        if (running) queue.offer(Ev.Socket(id, offMs))
    }

    /** Odpowiedz przychodzi w [Listener.onToken]; bez polaczenia nie przyjdzie zadna. */
    fun askToken() {
        if (running) queue.offer(Ev.Token)
    }

    /** Uruchamia scene albo przerywa te, ktora trwa. */
    fun sendScene(id: Int, run: Boolean) = sendTo(P.SUBJECT_SCENE, if (run) Op.A else Op.STOP, id, 0)

    private fun sendTo(subject: Int, op: Op, id: Int, param: Int) {
        if (running) queue.offer(Ev.Command(op, id, param, now(), subject)) else listener.onMessage("Brak połączenia z SUPLA")
    }

    private fun now() = System.nanoTime() / 1_000_000
    private fun alive(g: Int) = running && generation == g

    private fun closeQuietly() {
        val c = connection
        // zamkniecie gniazda TLS wysyla dane, wiec nie moze sie odbyc na glownym watku Androida
        if (c != null) thread(isDaemon = true) { runCatching { c.close() } }
    }

    private fun loop(g: Int) {
        var backoff = retryMs
        while (alive(g)) {
            val settings = settingsNo
            val id = identity()
            if (id == null) {
                listener.onStatus(LinkStatus(Link.NO_CONFIG, "podaj e-mail konta SUPLA"))
                pause(g, 60_000, "brak konfiguracji")
                continue
            }
            listener.onStatus(LinkStatus(Link.CONNECTING, "łączenie z ${id.server}"))
            val conn = try {
                connector.open(id.server)
            } catch (e: Exception) {
                if (!alive(g)) return
                val code = if (e is CertificateChangedException) CODE_CERTIFICATE else CODE_NETWORK
                listener.onStatus(LinkStatus(Link.ERROR, e.message ?: "nie można połączyć z ${id.server}", code))
                backoff = if (pause(g, backoff, "brak połączenia z SUPLA")) retryMs else minOf(backoff * 2, 60_000)
                continue
            }
            connection = conn
            val end = try {
                session(g, settings, conn, id)
            } catch (e: ProtocolException) {
                End(e.message ?: "błąd protokołu", -3)
            } catch (e: IOException) {
                End("połączenie zerwane", -2)
            } finally {
                connection = null
                runCatching { conn.close() }
            }
            if (!alive(g)) return
            if (settings != settingsNo) {
                backoff = retryMs
                continue
            }
            if (end.wasRegistered) backoff = retryMs
            if (end.code > 0) backoff = 30_000                // serwer odrzucil rejestracje: nie zasypuj go probami
            listener.onStatus(LinkStatus(if (end.quick) Link.CONNECTING else Link.ERROR, end.reason, end.code))
            if (end.quick) continue
            backoff = if (pause(g, backoff, "brak połączenia z SUPLA")) retryMs else minOf(backoff * 2, 60_000)
        }
    }

    private class End(val reason: String, val code: Int, val quick: Boolean = false, val wasRegistered: Boolean = false)

    /** Czeka przed kolejna proba i odrzuca polecenia. true = przerwano czekanie (nowe ustawienia, wrocila siec). */
    private fun pause(g: Int, ms: Long, why: String): Boolean {
        val until = now() + ms
        while (alive(g)) {
            val left = until - now()
            if (left <= 0) return false
            when (queue.poll(left, TimeUnit.MILLISECONDS)) {
                is Ev.Command -> listener.onMessage("Komenda: $why")
                is Ev.Wake -> return true
                else -> Unit
            }
        }
        return true
    }

    private fun session(g: Int, settings: Int, conn: Connection, id: Identity): End {
        val no = ++sessionNo
        val out = conn.output
        val s = SuplaSession(version) { out.write(it); out.flush() }
        thread(name = "supla-odbior", isDaemon = true) {
            val buf = ByteArray(8192)
            try {
                while (true) {
                    val n = conn.input.read(buf)
                    if (n < 0) break
                    if (n > 0) queue.offer(Ev.Data(no, buf.copyOf(n)))
                }
            } catch (_: IOException) {
            }
            queue.offer(Ev.Closed(no))
        }
        s.register(id)
        val started = now()
        var lastRx = started
        var lastPing = started
        var registered = false
        var seen = -1
        var latest: List<SuplaChannel> = emptyList()
        val refused = HashMap<Int, Long>()                   // kanaly, ktorych serwer nie mogl wlasnie dosiegnac
        var lists: Pair<List<Scene>, List<Group>>? = null

        while (alive(g)) {
            if (settings != settingsNo) return End("nowe ustawienia połączenia", 0, quick = true)
            val ev = queue.poll(500, TimeUnit.MILLISECONDS)
            when (ev) {
                is Ev.Data -> if (ev.session == no) {
                    lastRx = now()
                    s.receive(ev.bytes)
                }

                is Ev.Closed -> if (ev.session == no) return End("połączenie zamknięte przez serwer", -2, wasRegistered = registered)
                is Ev.Command -> if (!registered) listener.onMessage("Komenda: brak połączenia z SUPLA") else if (now() - ev.at < 5000) command(s, ev)
                is Ev.Socket -> if (registered) s.find(ev.id)?.takeIf { it.online && it.timer }?.let {
                    if (ev.offMs > 0) s.timer(it.id, false, ev.offMs) else s.action(it.id, Action.TURN_ON)
                }

                is Ev.Token -> if (registered) s.askToken()
                is Ev.Wake, null -> Unit
            }
            when (s.state) {
                SuplaSession.State.REJECTED -> return End(registrationError(s.resultCode), s.resultCode)
                SuplaSession.State.VERSION_ERROR -> {
                    val v = s.serverVersion
                    if (v !in P.PROTO_VERSION_OLDEST until version) return End("serwer używa nieobsługiwanej wersji protokołu ($v)", -4)
                    version = v
                    return End("uzgadnianie wersji protokołu", -4, quick = true)
                }

                SuplaSession.State.REGISTERING -> if (now() - started > 20_000) return End("brak odpowiedzi na rejestrację", -5)
                SuplaSession.State.REGISTERED -> {
                    if (!registered) {
                        registered = true
                        listener.onStatus(LinkStatus(Link.OK, "połączono"))
                        listener.onRegistered()
                    }
                    val every = maxOf(s.activityTimeout - 10, 10) * 1000L
                    if (now() - lastPing >= every) {
                        lastPing = now()
                        s.ping()
                    }
                    if (now() - lastRx > (s.activityTimeout + 30) * 1000L) return End("serwer przestał odpowiadać", -6, wasRegistered = true)
                }
            }
            while (s.tokens.isNotEmpty()) listener.onToken(s.tokens.removeFirst())
            while (s.actionResults.isNotEmpty()) {
                val r = s.actionResults.removeFirst()
                if (r.code == P.RESULT_TRUE) continue
                val name = when (r.subject) {
                    P.SUBJECT_SCENE -> s.scenes.firstOrNull { it.id == r.id }?.name
                    P.SUBJECT_GROUP -> s.groups.firstOrNull { it.id == r.id }?.name
                    else -> s.find(r.id)?.let { it.caption.ifBlank { funcName(it.func) } }
                }.orEmpty()
                val offline = r.code == P.CODE_OFFLINE
                if (offline && r.subject == P.SUBJECT_CHANNEL) {
                    s.refuse(r.id)
                    refused[r.id] = now()
                }
                listener.onRefused(r.subject, r.id, name, offline, refusal(name, r))
            }
            refused.entries.removeAll { (id, at) -> (now() - at > 30_000).also { if (it) s.forgive(id) } }
            // po ponownym polaczeniu stara lista zostaje na ekranie, az serwer przysle nowa
            if (registered && s.changes != seen && s.changes > 0) {
                seen = s.changes
                val list = s.channels
                if (list != latest) {
                    latest = list
                    listener.onChannels(list)
                }
                val more = s.scenes to s.groups
                if (more != lists) {
                    lists = more
                    listener.onLists(more.first, more.second)
                }
            }
        }
        return End("zatrzymano", 0)
    }

    private fun group(s: SuplaSession, q: Ev.Command) {
        val g = s.groups.firstOrNull { it.id == q.id } ?: return listener.onMessage("Grupa: niedostępna")
        val flooded = g.members.any { id -> s.find(id)?.let { valveBlock(valveAlert(it)).isNotEmpty() } == true }
        val d = decideGroup(g.func, q.op, flooded, sure = q.param == 1)
        if (d.action == 0) return listener.onMessage("${g.name}: ${d.why}")
        s.action(g.id, d.action, subject = P.SUBJECT_GROUP)
        val views = g.members.mapNotNull { id -> s.find(id)?.let { viewOf(it, inverted(id)) { null } } }
        listener.onMessage("${g.name}: ${allAlready(views, q.op) ?: "wysłano do grupy"}")
    }

    private fun scene(s: SuplaSession, q: Ev.Command) {
        val x = s.scenes.firstOrNull { it.id == q.id } ?: return listener.onMessage("Scena: niedostępna")
        s.action(x.id, if (q.op == Op.A) Action.EXECUTE else Action.INTERRUPT, subject = P.SUBJECT_SCENE)
        listener.onMessage("${x.name}: ${if (q.op == Op.A) "uruchamiam" else "przerywam"}")
    }

    private fun command(s: SuplaSession, q: Ev.Command) {
        if (q.subject == P.SUBJECT_GROUP) return group(s, q)
        if (q.subject == P.SUBJECT_SCENE) return scene(s, q)
        val c = s.find(q.id) ?: return listener.onMessage("Kanał: niedostępny")
        val name = c.caption.ifBlank { funcName(c.func) }
        if (!c.online) return listener.onMessage(offlineText(name))
        val d = decide(c, inverted(c.id), q.op, sure = q.param == 1)
        if (d.action == 0) return listener.onMessage("$name: ${d.why}")
        // polecenie i tak idzie: pozycja rolety jest liczona z czasu, a silnik moze ja jeszcze dosunac. Zmienia sie tylko komunikat.
        val same = if (q.op == Op.A || q.op == Op.B || q.op == Op.SET || q.op == Op.TEMP) already(viewOf(c, inverted(c.id)) { null }, q.op, q.param) else null
        val done = when (q.op) {
            Op.SET -> {
                if (kindOf(c.func) == Kind.SHUTTER) s.shutPartially(c.id, q.param)
                else s.setBrightness(c.id, q.param, c.func == 190, c.func == 185 || c.func == 205)
                "ustawiam ${q.param}%"
            }

            Op.COLOR -> {
                s.setColor(c.id, q.param, q.param ushr 24, hasWarmth(c.func))
                "ustawiam kolor"
            }

            Op.WHITE -> {
                s.setWarmth(c.id, q.param)
                "ustawiam barwę bieli"
            }

            Op.TEMP -> {
                val sp = setpoint(c)
                val high = q.param + (sp.hi - sp.lo)         // grzanie + chlodzenie: przesuwamy caly zakres
                s.setTemperature(
                    c.id,
                    heat = if (sp.cool) null else q.param * 10,
                    cool = if (sp.dual) high * 10 else if (sp.cool) q.param * 10 else null,
                )
                "ustawiam ${fmt("%.1f °C", q.param / 10.0)}"
            }

            else -> {
                s.action(c.id, d.action)
                when (d.action) {
                    Action.TURN_ON -> "wysłano włącz"
                    Action.TURN_OFF -> "wysłano wyłącz"
                    Action.OPEN -> "wysłano otwórz"
                    Action.CLOSE -> "wysłano zamknij"
                    Action.REVEAL -> "wysłano odsłoń"
                    Action.SHUT -> "wysłano zasłoń"
                    Action.STOP -> "wysłano stop"
                    Action.MANUAL_MODE -> "tryb ręczny"
                    Action.PROGRAM_MODE -> "tryb programu"
                    Action.OPEN_CLOSE -> if (q.op == Op.A) "wysłano otwórz" else if (q.op == Op.B) "wysłano zamknij" else "wysłano impuls"
                    else -> "wysłano"
                }
            }
        }
        listener.onMessage("$name: ${same ?: done}")
    }
}
