package io.github.lector81.suplus.core

import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Dane, ktorymi aplikacja przedstawia sie serwerowi. guid i authKey sa losowane raz i zapamietywane. */
class Identity(
    val server: String,
    val email: String,
    val password: String,
    val guid: ByteArray,
    val authKey: ByteArray,
    val clientName: String,
    val softVer: String,
)

/**
 * Sesja protokolu SUPLA (odpowiednik supla_proto.cpp z SupLans): rejestracja jako aplikacja kliencka, lista kanalow i ich stan,
 * wysylanie akcji. Nie dotyka sieci: dane przychodza przez [receive], a wychodza przez [send].
 */
class SuplaSession(private val version: Int, private val clock: () -> Long = System::currentTimeMillis, private val send: (ByteArray) -> Unit) {
    enum class State { REGISTERING, REGISTERED, REJECTED, VERSION_ERROR }

    var state = State.REGISTERING
        private set
    var resultCode = 0
        private set
    var activityTimeout = 120
        private set
    /** Wersja protokolu, ktora podal serwer po odrzuceniu naszej (0 = nie podal). */
    var serverVersion = 0
        private set
    /** Rosnie po kazdej zmianie listy lub stanu kanalow. */
    var changes = 0
        private set
    /** Wyniki akcji odebrane od serwera, jeszcze nieodczytane. */
    val actionResults = ArrayDeque<ActionResult>()

    /** Odpowiedzi na [askToken], jeszcze nieodczytane; null = serwer odmowil. */
    val tokens = ArrayDeque<CloudToken?>()

    val channels: List<SuplaChannel> get() = map.values.map { c ->
        c.copy(battery = batteries[c.id], units = units[c.id], meter = meters[c.id], location = locations[c.locationId] ?: "")
    }

    val scenes: List<Scene> get() = sceneMap.values.toList()
    val groups: List<Group> get() = groupMap.values.map { it.copy(members = groupMembers[it.id]?.toSet() ?: emptySet()) }

    private val map = LinkedHashMap<Int, SuplaChannel>()
    private val sceneMap = LinkedHashMap<Int, Scene>()
    private val groupMap = LinkedHashMap<Int, Group>()
    private val groupMembers = HashMap<Int, LinkedHashSet<Int>>()
    private val batteries = HashMap<Int, Battery>()
    private val units = HashMap<Int, Units>()
    private val meters = HashMap<Int, Meter>()
    private val locations = HashMap<Int, String>()
    private val reader = PacketReader()
    private var rrId = 0
    private var relationsFromStart = true

    fun find(id: Int): SuplaChannel? = map[id]

    private fun call(callId: Int, data: ByteArray = ByteArray(0)) {
        rrId++
        if (rrId == 0) rrId++
        send(encodePacket(version, rrId, callId, data))
    }

    private fun body(size: Int, fill: ByteBuffer.() -> Unit): ByteArray =
        ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(fill).array()

    // ---- wysylanie ----
    fun register(id: Identity) {
        val size = P.EMAIL + P.PASSWORD + P.KEY + P.KEY + P.CLIENT_NAME + P.SOFTVER + P.SERVER_NAME
        call(P.REGISTER_CLIENT_D, body(size) {
            putText(id.email, P.EMAIL)
            putText(id.password, P.PASSWORD)
            put(id.authKey, 0, P.KEY)
            put(id.guid, 0, P.KEY)
            putText(id.clientName, P.CLIENT_NAME)
            putText(id.softVer, P.SOFTVER)
            putText(id.server, P.SERVER_NAME)
        })
    }

    fun ping(nowMs: Long = System.currentTimeMillis()) = call(P.PING, body(16) {
        putLong(nowMs / 1000)
        putLong(nowMs % 1000 * 1000)
    })

    fun action(channelId: Int, actionId: Int, param: ByteArray = ByteArray(0), subject: Int = P.SUBJECT_CHANNEL) {
        // serwer oczekuje calej struktury TCS_Action albo skroconej do uzytych parametrow - tak jak w srpc.c
        call(P.EXECUTE_ACTION, body(11 + param.size) {
            putInt(actionId)
            putInt(channelId)
            put(subject.toByte())
            putShort(param.size.toShort())
            put(param)
        })
    }

    /** Roleta: 0 = otwarta, 100 = zamknieta. */
    fun shutPartially(channelId: Int, percent: Int) = action(channelId, Action.SHUT_PARTIALLY, body(16) {
        put(percent.coerceIn(0, 100).toByte())
        put(0)
        put(-1)                                              // bez zmiany pochylenia lameli
    })

    fun setBrightness(channelId: Int, percent: Int, rgb: Boolean, cct: Boolean) = action(channelId, Action.SET_RGBW, body(16) {
        val p = percent.coerceIn(0, 100).toByte()
        put(if (rgb) -1 else p)                              // -1 = bez zmiany
        put(if (rgb) p else -1)
        putInt(0)
        put(0)
        put(0)
        put(0)
        put(if (cct) -1 else 0)
    })

    /** Kolor 0xRRGGBB i jego jasnosc; biel bez zmian. */
    fun setColor(channelId: Int, rgb: Int, glow: Int, cct: Boolean) = action(channelId, Action.SET_RGBW, body(16) {
        put(-1)
        put(glow.coerceIn(0, 100).toByte())
        putInt(rgb and 0xFFFFFF)
        put(0)
        put(0)
        put(0)
        put(if (cct) -1 else 0)
    })

    /** Barwa bieli: 0 = ciepla, 100 = zimna. */
    fun setWarmth(channelId: Int, value: Int) = action(channelId, Action.SET_RGBW, body(16) {
        put(-1)
        put(-1)
        putInt(0)
        put(0)
        put(0)
        put(0)
        put(value.coerceIn(0, 100).toByte())
    })

    /** Termostat: setne czesci stopnia, null = bez zmiany. */
    fun setTemperature(channelId: Int, heat: Int?, cool: Int?) {
        if (heat == null && cool == null) return
        action(channelId, Action.HVAC_SET, body(11) {
            putInt(0)
            put(0)                                           // tryb bez zmian
            putShort((heat ?: 0).toShort())
            putShort((cool ?: 0).toShort())
            putShort(((if (heat != null) Hvac.HEAT_SET else 0) or (if (cool != null) Hvac.COOL_SET else 0)).toShort())
        })
    }

    /** Wlacza albo wylacza na podany czas; potem urzadzenie samo wraca do poprzedniego stanu, takze bez lacznosci. */
    fun timer(channelId: Int, on: Boolean, ms: Int) = call(P.TIMER_ARM, body(9) {
        putInt(channelId)
        putInt(ms)
        put(if (on) 1 else 0)
    })

    /** Prosi o dostep do SUPLA Cloud: historii licznikow i ikon. */
    fun askToken() = call(P.OAUTH_REQUEST)

    /** Prosi o ustawienia kanalu: jednostke i dokladnosc. Serwer odpowiada pakietem CHANNEL_CONFIG. */
    private fun askConfig(channelId: Int) = call(P.GET_CHANNEL_CONFIG, body(9) {
        putInt(channelId)
        put(0)                                               // SUPLA_CONFIG_TYPE_DEFAULT
        putInt(0)
    })

    // ---- odbior ----
    fun receive(data: ByteArray) {
        reader.feed(data) { p ->
            try {
                handle(p)
            } catch (_: BufferUnderflowException) {
                throw ProtocolException("niepełne dane od serwera (pakiet ${p.callId})")
            }
        }
    }

    private fun handle(p: Packet) {
        val d = le(p.data)
        var next = true                                      // po paczkach danych klient prosi serwer o kolejne
        when (p.callId) {
            P.VERSION_ERROR -> {
                d.get()
                serverVersion = d.get().toInt() and 255
                state = State.VERSION_ERROR
                next = false
            }

            P.REGISTER_CLIENT_RESULT_D -> {
                resultCode = d.int
                if (resultCode == P.RESULT_TRUE) {
                    d.position(20)                           // ClientID, 4 liczniki, flagi
                    val t = d.get().toInt() and 255
                    if (t > 0) activityTimeout = t
                    state = State.REGISTERED
                } else state = State.REJECTED
                next = false
            }

            P.CHANNEL_PACK_D -> takeChannels(d, false)
            P.CHANNEL_PACK_E -> takeChannels(d, true)
            P.RELATION_PACK -> takeRelations(d)
            P.VALUE_UPDATE -> takeValue(d, false)
            P.VALUE_UPDATE_B -> takeValue(d, true)
            P.VALUE_PACK, P.VALUE_PACK_B -> {
                val n = count(d, P.PACK_MAX)
                repeat(n) { takeValue(d, p.callId == P.VALUE_PACK_B) }
            }

            P.ACTION_RESULT -> {
                val code = d.get().toInt() and 255
                d.int                                        // akcja
                actionResults.addLast(ActionResult(code, d.int, d.int))
                next = false
            }

            P.OAUTH_RESULT -> {
                val ok = d.get().toInt() == 1
                val seconds = d.int
                val n = d.int
                if (ok && (n !in 1..P.OAUTH_TOKEN || n > d.remaining())) throw ProtocolException("nieprawidłowy dostęp do SUPLA Cloud")
                tokens.addLast(if (ok) CloudToken.of(text(d, n), seconds) else null)
                next = false
            }

            P.STATE_PACK -> takeStates(d)
            P.EXTENDED_VALUE_PACK -> takeExtended(d)
            P.CHANNEL_CONFIG -> {
                takeConfig(d)
                next = false
            }

            P.LOCATION_UPDATE -> takeLocation(d)
            P.LOCATION_PACK -> repeat(count(d, P.PACK_MAX)) { takeLocation(d) }

            P.GROUP_PACK, P.GROUP_PACK_B -> repeat(count(d, P.PACK_MAX)) {
                d.get()                                      // EOL
                val id = d.int
                d.int                                        // lokalizacja
                val func = d.int
                d.int                                        // ikona
                if (p.callId == P.GROUP_PACK_B) d.int        // ikona uzytkownika
                d.int                                        // flagi
                groupMap[id] = Group(id, func, caption(d, d.int))
                changes++
            }

            P.GROUP_RELATION_PACK -> repeat(count(d, P.RELATION_PACK_MAX)) {
                d.get()
                val group = d.int
                if (groupMembers.getOrPut(group) { LinkedHashSet() }.add(d.int)) changes++
            }

            P.SCENE_PACK -> repeat(count(d, P.PACK_MAX)) {
                d.get()
                val id = d.int
                repeat(3) { d.int }                          // lokalizacja, ikony
                val name = caption(d, d.short.toInt() and 0xFFFF)
                sceneMap[id] = Scene(id, name, sceneMap[id]?.until ?: 0)
                changes++
            }

            P.SCENE_STATE_PACK -> repeat(count(d, P.PACK_MAX)) {
                d.get()
                val id = d.int
                d.int                                        // ile juz trwa
                val left = d.int.toLong() and 0xFFFFFFFFL
                d.int                                        // kto uruchomil
                caption(d, d.short.toInt() and 0xFFFF)
                sceneMap[id] = (sceneMap[id] ?: Scene(id, "")).copy(until = if (left == 0L) 0 else clock() + left)
                changes++
            }

            else -> next = false
        }
        if (next) call(P.GET_NEXT)
    }

    private fun caption(d: ByteBuffer, n: Int): String {
        if (n < 0 || n > P.CAPTION || n > d.remaining()) throw ProtocolException("nieprawidłowa nazwa sceny lub grupy")
        return text(d, n)
    }

    private fun count(d: ByteBuffer, max: Int): Int {
        val n = d.int
        d.int                                                // ile jeszcze zostalo
        if (n < 0 || n > max) throw ProtocolException("nieprawidłowa liczba pozycji: $n")
        return n
    }

    private fun takeChannels(d: ByteBuffer, e: Boolean) {
        repeat(count(d, P.PACK_MAX)) {
            d.get()                                          // EOL
            val id = d.int
            d.int                                            // urzadzenie
            val locationId = d.int
            val type = d.int
            val func = d.int.let { if (it == P.FUNC_ACTION_TRIGGER) 0 else it }   // wyzwalacz akcji nie ma stanu ani sterowania: ukryty jak kanal bez funkcji
            val icon = d.int
            val userIcon = d.int
            d.int                                            // producent, produkt
            val flags = if (e) { d.int; d.long } else d.int.toLong()   // przed flagami suma konfiguracji
            d.get()                                          // wersja protokolu urzadzenia
            val online = d.get().toInt()
            val value = d.long
            val sub = d.long
            val subType = d.get().toInt()
            val n = d.int
            if (n < 0 || n > P.CAPTION || n > d.remaining()) throw ProtocolException("nieprawidłowa nazwa kanału")
            val raw = ByteArray(n)
            d.get(raw)
            val end = raw.indexOf(0).let { if (it < 0) n else it }
            val old = map[id]
            val relayValve = type == P.TYPE_RELAY && kindOf(func) == Kind.VALVE
            refused -= id
            map[id] = SuplaChannel(
                id = id,
                func = func,
                online = isOnline(online),
                hasSensor = subType == P.SUBV_SENSOR,
                value = if (relayValve) fromRelay(value) else value,
                sub0 = (sub and 255).toInt(),
                sub1 = (sub ushr 8 and 255).toInt(),
                caption = String(raw, 0, end, Charsets.UTF_8),
                thermoId = old?.thermoId ?: 0,
                parentId = old?.parentId ?: 0,
                meterId = old?.meterId ?: 0,
                links = old?.links ?: emptyList(),
                masterId = old?.masterId ?: 0,
                relayValve = relayValve,
                timer = flags and P.FLAG_TIMER.toLong() != 0L,
                locationId = locationId,
                icon = icon,
                userIcon = userIcon,
            )
            if (isGeneral(func)) askConfig(id)
            changes++
        }
    }

    private val refused = HashSet<Int>()

    /** Serwer twierdzi, ze urzadzenie jest offline, choc jeszcze o tym nie uprzedzil: pokaz to od razu. */
    fun refuse(id: Int) {
        val c = map[id]?.takeIf { it.online } ?: return
        refused += id
        map[id] = c.copy(online = false)
        changes++
    }

    /** Bez zadnej wiadomosci o kanale nie wolno go trwale blokowac: po chwili wraca do poprzedniego stanu. */
    fun forgive(id: Int) {
        if (!refused.remove(id)) return
        map[id] = map[id]?.copy(online = true) ?: return
        changes++
    }

    /** Prawdziwy zawor: 1 = zamkniety, a drugi bajt to alarmy. Przekaznik: 1 = wlaczony, czyli otwarty, a drugi bajt znaczy co innego. */
    private fun fromRelay(value: Long): Long = if (value and 255 != 0L) 0 else 1

    private fun takeValue(d: ByteBuffer, b: Boolean) {
        d.get()
        val id = d.int
        val online = d.get().toInt()
        val value = d.long
        val sub = d.long
        val sub0 = (sub and 255).toInt()
        val sub1 = (sub ushr 8 and 255).toInt()
        val subType = if (b) d.get().toInt() else null
        refused -= id
        val c = map[id] ?: SuplaChannel(id, 0)
        map[id] = c.copy(
            online = isOnline(online),
            value = if (c.relayValve) fromRelay(value) else value,
            sub0 = sub0,
            sub1 = sub1,
            hasSensor = if (subType != null) subType == P.SUBV_SENSOR else c.hasSensor || sub0 != 0 || sub1 != 0,
        )
        changes++
    }

    /** Stan urzadzen (TDSC_ChannelState): potrzebna jest tylko bateria. */
    private fun takeStates(d: ByteBuffer) {
        repeat(count(d, P.PACK_MAX)) {
            val at = d.position()
            d.int                                            // odbiorca
            val id = d.int
            val fields = d.int
            d.position(at + 26)
            val level = d.get().toInt() and 255
            val powered = d.get().toInt() != 0
            d.position(at + 40)
            val state = d.get().toInt()
            d.position(at + P.CHANNEL_STATE)
            fun has(f: Int) = fields and f != 0
            val low = has(P.STATE_BATTERY_STATE) && state == 1
            val known = level.takeIf { has(P.STATE_BATTERY_LEVEL) && it in 1..100 }
            val b = if (has(P.STATE_BATTERY_POWERED) && !powered || known == null && !low) null else Battery(known, low)
            if (batteries[id] != b) {
                if (b == null) batteries.remove(id) else batteries[id] = b
                changes++
            }
        }
    }

    /** Dodatkowe dane kanalow; z licznikow impulsow bierzemy jednostke. */
    private fun takeExtended(d: ByteBuffer) {
        val n = count(d, P.EXTENDED_PACK_MAX)
        d.int                                                // rozmiar paczki
        repeat(n) {
            val id = d.int
            val type = d.get().toInt()
            val size = d.int
            if (size < 0 || size > d.remaining()) throw ProtocolException("nieprawidłowe dane licznika")
            val end = d.position() + size
            if (type == P.EV_IMPULSE_COUNTER && size >= 20) {
                d.position(d.position() + 11)                // koszt, cena, waluta
                setUnits(id, Units("", text(d, 9).replace("m3", "m³"), null))
            }
            if (type == P.EV_ELECTRICITY_METER_V3 && size >= P.METER_HEAD + P.METER_MEASUREMENT) takeMeter(id, d)
            d.position(end)
        }
    }

    private fun takeMeter(id: Int, d: ByteBuffer) {
        val at = d.position()
        val has = d.getInt(at + 132)
        if (d.getInt(at + 140) < 1) return                   // bez pomiarow
        val m = at + P.METER_HEAD + 2                        // pierwszy pomiar jest biezacy, pomijamy czestotliwosc
        // MEW-01 ustawia oba znaczniki pradu; dokladnosc 0,01 A obowiazuje tylko wtedy, gdy jest sam OVER_65A (tak jak na serwerze i w oficjalnej aplikacji)
        val amp = if (has and P.METER_CURRENT_OVER_65A != 0 && has and P.METER_CURRENT == 0) 0.01 else 0.001
        val watt = if (has and P.METER_POWER_KW != 0) 0.01 else 0.00001
        val phases = (0..2).map { i ->
            Phase(
                i + 1,
                if (has and P.METER_VOLTAGE != 0) (d.getShort(m + 2 * i).toInt() and 0xFFFF) * 0.01 else null,
                if (has and (P.METER_CURRENT or P.METER_CURRENT_OVER_65A) != 0) (d.getShort(m + 6 + 2 * i).toInt() and 0xFFFF) * amp else null,
                if (has and (P.METER_POWER or P.METER_POWER_KW) != 0) d.getInt(m + 12 + 4 * i) * watt else null,
            )
        }
        fun energy(flag: Int, from: Int) = if (has and flag != 0) (0..2).sumOf { d.getLong(at + from + 8 * it) * 0.00001 } else null
        val meter = Meter(
            if (phases[0].watts == null) null else phases.sumOf { it.watts ?: 0.0 },
            phases.filter { (it.volts ?: 0.0) != 0.0 || (it.amps ?: 0.0) != 0.0 || (it.watts ?: 0.0) != 0.0 },
            energy(P.METER_FORWARD, 0), energy(P.METER_REVERSE, 24),
        )
        if (meters.put(id, meter) != meter) changes++
    }

    private fun takeLocation(d: ByteBuffer) {
        d.get()                                              // EOL
        val id = d.int
        val n = d.int
        if (n < 0 || n > P.CAPTION || n > d.remaining()) throw ProtocolException("nieprawidłowa nazwa lokalizacji")
        val name = text(d, n)
        if (locations.put(id, name) != name) changes++
    }

    private fun takeConfig(d: ByteBuffer) {
        val ok = d.get().toInt() == 1
        val id = d.int
        val func = d.int
        val type = d.get().toInt()
        val size = d.short.toInt() and 0xFFFF
        if (!ok || type != 0 || !isGeneral(func) || size < 50 || size > d.remaining()) return
        d.position(d.position() + (if (func == 530) 1 else 0) + 16)   // rodzaj licznika; przeliczenie robi serwer
        val precision = d.get().toInt() and 255
        val before = text(d, P.UNIT)
        val after = text(d, P.UNIT)
        val tightBefore = d.get().toInt() != 0
        val tightAfter = d.get().toInt() != 0
        setUnits(id, Units(
            if (before.isEmpty() || tightBefore) before else "$before ",
            if (after.isEmpty() || tightAfter) after else " $after",
            precision,
        ))
    }

    private fun setUnits(id: Int, u: Units) {
        if (units.put(id, u) != u) changes++
    }

    private fun text(d: ByteBuffer, size: Int): String {
        val raw = ByteArray(size)
        d.get(raw)
        val end = raw.indexOf(0).let { if (it < 0) size else it }
        return String(raw, 0, end, Charsets.UTF_8)
    }

    /** Ktory kanal jest przypisany do ktorego. Znacznik: 2 = poczatek listy, 1 = koniec; po zmianie serwer przysyla cala liste od nowa. */
    private fun takeRelations(d: ByteBuffer) {
        repeat(count(d, P.RELATION_PACK_MAX)) {
            val eol = d.get().toInt()
            val child = d.int
            val parent = d.int
            val type = d.short.toInt()
            if (relationsFromStart || eol and 2 != 0) map.keys.toList().forEach { map[it] = map.getValue(it).copy(thermoId = 0, parentId = 0, meterId = 0, links = emptyList(), masterId = 0) }
            relationsFromStart = eol and 1 != 0
            changes++
            if (child == 0 || parent == 0 || child == parent) return@repeat
            // powiazanie liczy sie tylko wtedy, gdy widac oba kanaly - inaczej czujnik nie bylby widoczny nigdzie
            val p = map[parent] ?: return@repeat
            if (type == P.RELATION_METER) {                  // licznik ma wlasny kafelek, a wlacznik pokazuje jego moc
                map[parent] = p.copy(meterId = child)
                return@repeat
            }
            val c = map[child]
            if (type == P.RELATION_MASTER) {
                if (c != null) map[child] = c.copy(masterId = parent)
                return@repeat
            }
            val link = Assigned(child, type)
            map[parent] = p.copy(thermoId = if (type == P.RELATION_MAIN_THERMOMETER) child else p.thermoId, links = if (link in p.links) p.links else p.links + link)
            if (c == null) return@repeat
            if (p.func != 0 && p.parentId != child && c.parentId == 0) map[child] = c.copy(parentId = parent)
        }
    }
}

/** Odpowiedz serwera na polecenie. subject = P.SUBJECT_*. */
class ActionResult(val code: Int, val id: Int, val subject: Int)

fun offlineText(name: String, subject: Int = P.SUBJECT_CHANNEL) = if (subject == P.SUBJECT_GROUP) "Grupa „$name” jest offline." else "Kanał „$name” jest offline."

/** Dlaczego serwer nie wykonal polecenia. */
fun refusal(name: String, r: ActionResult): String {
    val why = when (r.code) {
        P.CODE_OFFLINE -> if (r.subject != P.SUBJECT_SCENE) return offlineText(name, r.subject) else "urządzenie jest offline"
        2 -> "nie udało się wykonać polecenia"
        4 -> "serwer jest chwilowo niedostępny"
        8 -> "urządzenie jest wyłączone w SUPLA Cloud"
        10 -> "lokalizacja jest wyłączona w SUPLA Cloud"
        22, 24 -> "brak uprawnień do tego polecenia"
        25, 34 -> "nie ma już tego w SUPLA Cloud"
        31 -> "wyłączone w SUPLA Cloud"
        33 -> "to urządzenie nie zna tego polecenia"
        35 -> "nieprawidłowa wartość"
        else -> "serwer odrzucił polecenie (kod ${r.code})"
    }
    return if (name.isEmpty()) why.replaceFirstChar { it.uppercase() } + "." else "$name: $why."
}

fun registrationError(code: Int): String = when (code) {
    4 -> "serwer chwilowo niedostępny"
    5 -> "błędny e-mail lub hasło"
    9 -> "identyfikator dostępu wyłączony"
    11 -> "aplikacja zablokowana w SUPLA Cloud"
    12 -> "przekroczony limit aplikacji"
    14 -> "błąd identyfikatora aplikacji (GUID)"
    17 -> "włącz rejestrację aplikacji w SUPLA Cloud"
    18 -> "przypisz aplikacji identyfikator dostępu w SUPLA Cloud"
    19 -> "usuń aplikację w SUPLA Cloud i zarejestruj ponownie"
    31 -> "konto SUPLA jest nieaktywne"
    else -> "nieznany błąd rejestracji (kod $code)"
}
