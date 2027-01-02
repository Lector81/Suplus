package io.github.lector81.suplus.core

import java.util.Locale
import kotlin.math.abs

/**
 * Znaczenie kanalow SUPLA dla panelu (odpowiednik channels.cpp i announce.cpp z SupLans): rodzaj urzadzenia, opis stanu
 * i akcja do wyslania. Zgodnosc z SupLans sprawdza ChannelsTest na wzorcach wygenerowanych z tamtego kodu.
 */

/** Kanal w postaci przyslanej przez serwer. value to 8 bajtow stanu, najmlodszy bajt pierwszy. */
data class SuplaChannel(
    val id: Int,
    val func: Int,
    val online: Boolean = false,
    val hasSensor: Boolean = false,
    val value: Long = 0,
    val sub0: Int = 0,
    val sub1: Int = 0,
    val caption: String = "",
    /** Termostat: kanal z pomiarem temperatury. */
    val thermoId: Int = 0,
    /** Kanal przypisany w SUPLA do innego (czujnik bramy, termometr termostatu): ID tamtego. */
    val parentId: Int = 0,
    /** Wlacznik: ID przypisanego licznika. Sam licznik zostaje osobnym kanalem. */
    val meterId: Int = 0,
    /** Kanaly przypisane do tego. */
    val links: List<Assigned> = emptyList(),
    /** Termostat podrzedny: ID glownego. Ma wlasna temperature i przyciski, wiec zostaje osobnym kafelkiem. */
    val masterId: Int = 0,
    /** Urzadzenie umie wlaczyc albo wylaczyc kanal na czas. */
    val timer: Boolean = false,
    /** Zawor na zwyklym przekazniku (typ kanalu, a nie funkcja): value jest juz przeliczone na znaczenie prawdziwego zaworu. */
    val relayValve: Boolean = false,
    val battery: Battery? = null,
    /** Kanaly pomiarowe i liczniki: jednostka i liczba miejsc po przecinku z SUPLA Cloud. */
    val units: Units? = null,
    val meter: Meter? = null,
    /** Lokalizacja z SUPLA Cloud, np. "Salon". */
    val locationId: Int = 0,
    val location: String = "",
    /** Numer ikony wybranej w SUPLA Cloud. */
    val icon: Int = 0,
    /** Numer wlasnej ikony wgranej do SUPLA Cloud, 0 = brak. */
    val userIcon: Int = 0,
    /** Furtka albo drzwi z czujnikiem zamka wybranym w panelu: czy zamkniete na klucz. null = nie wiadomo. */
    val locked: Boolean? = null,
) {
    fun byte(i: Int): Int = (value ushr (8 * i) and 255).toInt()
    fun s8(i: Int): Int = byte(i).toByte().toInt()
    fun u16(i: Int): Int = (value ushr (8 * i) and 0xFFFF).toInt()
    fun s16(i: Int): Int = u16(i).toShort().toInt()
    fun s32(i: Int): Int = (value ushr (8 * i)).toInt()
    val double: Double get() = Double.fromBits(value)
}

/** Bateria czujnika. level = null: urzadzenie zglasza tylko niski stan. */
data class Battery(val level: Int?, val low: Boolean)

data class Units(val before: String, val after: String, val precision: Int?)

/** taken, given = energia pobrana i oddana w kWh. Biezacy pomiar licznika energii. Fazy bez napiecia, pradu i mocy sa pomijane; null = licznik nie podaje tej wielkosci. */
data class Meter(val power: Double?, val phases: List<Phase>, val taken: Double? = null, val given: Double? = null)
data class Phase(val number: Int, val volts: Double?, val amps: Double?, val watts: Double?)

data class Room(val id: Int, val name: String)

/** Dlaczego zawor jest zamkniety. Po zalaniu i po zamknieciu recznym panel go nie otwiera. */
enum class ValveAlert(val text: String) { NONE(""), FLOOD("Zalanie"), MANUAL("Zamknięty ręcznie"), MOTOR("Problem z silnikiem") }

/** Swiatlo: jasnosc bieli i koloru 0-100, kolor 0xRRGGBB, barwa bieli 0 (ciepla) - 100 (zimna). null = lampa tego nie ma. */
data class Light(val white: Int?, val color: Int?, val glow: Int?, val warmth: Int?)

/** Serwer rozroznia kilka stanow. 2 = polaczony, ale niedostepny; 3 = uspiony czujnik bateryjny, ktory nie dal znaku na czas; 4 = trwa aktualizacja. */
fun isOnline(state: Int): Boolean = state == 1 || state == 4   // tak samo jak w oficjalnej aplikacji

enum class Kind { READONLY, GATE, LOCK, SWITCH, SHUTTER, VALVE, HVAC }
enum class Gate { UNKNOWN, CLOSED, OPEN, PARTIAL, OFFLINE }
/** Wyglad bramy na ikonie. */
enum class GateLook(val title: String) { SLIDING("Przesuwna"), WING("Dwuskrzydłowa"), BARRIER("Szlaban"), GARAGE("Garażowa"), WICKET("Furtka") }

/** Rodzaj bramy wedlug ikony z SUPLA Cloud; null = to nie brama ani furtka. */
fun gateLook(func: Int, icon: Int): GateLook? = when (func) {
    20, 60 -> if (icon == 1) GateLook.WING else if (icon == 2) GateLook.BARRIER else GateLook.SLIDING
    30, 70 -> GateLook.GARAGE
    10, 50 -> GateLook.WICKET
    else -> null
}

enum class Tone { GREY, GREEN, RED, ORANGE, YELLOW, CYAN }
enum class HvacMode { OFF, MANUAL, PROGRAM }

/** Co termostat robi w tej chwili. WAITING = wlaczony, ale temperatura jest osiagnieta. */
enum class HvacWork { OFFLINE, OFF, WAITING, HEATING, COOLING }
enum class Event { NONE, ON, OFF, PARTIAL }

/** HOLD = impuls / przelaczenie, A = otworz / wlacz / podnies, B = zamknij / wylacz / opusc, SET = procent, TEMP = dziesiate stopnia,
 * COLOR = jasnosc koloru w najstarszym bajcie i 0xRRGGBB, WHITE = barwa bieli 0-100 */
enum class Op { HOLD, A, B, STOP, SET, TEMP, MANUAL, PROGRAM, COLOR, WHITE }

object Hvac {
    const val HEAT_SET = 1
    const val COOL_SET = 2
    const val HEATING = 4
    const val COOLING = 8
    const val WEEKLY = 16
    const val COOL = 1024
}

/** Temperatura zadana w dziesiatych stopnia. dual = grzanie i chlodzenie (lo = grzanie, hi = chlodzenie). */
data class Setpoint(val ok: Boolean, val cool: Boolean, val dual: Boolean, val lo: Int, val hi: Int)

private val OPENING = setOf(50, 60, 70, 100, 120, 125, 230)
private val BINARY = setOf(80, 235, 236, 240, 990, 1000, 1010, 1020, 1030, 1040, 1050)

fun kindOf(func: Int): Kind = when (func) {
    20, 30 -> Kind.GATE
    10, 90 -> Kind.LOCK
    130, 140, 300, 960, 970, 180, 185, 190, 200, 205 -> Kind.SWITCH
    110, 115, 900, 910, 920, 930, 940, 950 -> Kind.SHUTTER
    500, 510 -> Kind.VALVE
    420, 422, 425, 426 -> Kind.HVAC
    else -> Kind.READONLY
}

fun funcName(func: Int): String = when (func) {
    20 -> "Brama wjazdowa"
    30 -> "Brama garażowa"
    10 -> "Furtka"
    90 -> "Drzwi"
    130 -> "Włącznik"
    140 -> "Światło"
    300 -> "Automat schodowy"
    960 -> "Pompa"
    970 -> "Źródło ciepła"
    180, 185 -> "Ściemniacz"
    190, 200, 205 -> "Oświetlenie RGB"
    110 -> "Roleta"
    115 -> "Okno dachowe"
    900 -> "Żaluzja fasadowa"
    910 -> "Markiza"
    920 -> "Ekran projektora"
    930 -> "Zasłona"
    940 -> "Żaluzja pionowa"
    950 -> "Brama rolowana"
    500, 510 -> "Zawór"
    420, 422, 425, 426 -> "Termostat"
    40 -> "Termometr"
    42 -> "Wilgotność"
    45 -> "Temperatura i wilgotność"
    in OPENING -> "Czujnik otwarcia"
    310, 315 -> "Licznik energii"
    320 -> "Licznik gazu"
    330 -> "Licznik wody"
    340 -> "Licznik ciepła"
    350 -> "Licznik zdarzeń"
    360 -> "Licznik czasu"
    520, 530 -> "Pomiar"
    80 -> "Czujnik cieczy"
    210 -> "Głębokość"
    220 -> "Odległość"
    235 -> "Karta hotelowa"
    236 -> "Uzbrojenie alarmu"
    240 -> "Czujnik poczty"
    250 -> "Wiatr"
    260 -> "Ciśnienie"
    270 -> "Opady"
    280 -> "Waga"
    980 -> "Zbiornik"
    981 -> "Szambo"
    982 -> "Zbiornik wody"
    990 -> "Czujnik poziomu"
    1000 -> "Czujnik zalania"
    1010 -> "Czujnik ruchu"
    1020 -> "Czujnik"
    1030 -> "Czujnik dymu"
    1040 -> "Czujnik czadu"
    1050 -> "Czujnik gazu"
    else -> "Kanał"
}

/** Liczniki impulsow: prad, gaz, woda, cieplo. */
fun isCounter(func: Int): Boolean = func == 315 || func == 320 || func == 330 || func == 340 || func == 350 || func == 360

/** Kanaly ogolnego przeznaczenia: pomiar i licznik. */
fun isGeneral(func: Int): Boolean = func == 520 || func == 530

/** Odczyty, ktore warto pokazac takze wtedy, gdy czujnik chwilowo milczy. Nigdy bramy, drzwi ani okna. */
fun isReading(func: Int): Boolean = isMeasure(func) || isCounter(func) || isGeneral(func)

fun isMeasure(func: Int): Boolean = func == 40 || func == 42 || func == 45

/** Czy przy kanale mozna wlaczyc ostrzezenie o dlugim otwarciu. */
fun canWarn(func: Int): Boolean = kindOf(func) == Kind.GATE || kindOf(func) == Kind.LOCK || (func in OPENING && func != 120)

/** Czy przy kanale mozna wlaczyc ostrzezenie o zbyt dlugim wlaczeniu: swiatla, gniazdka i wlaczniki. */
fun canWarnOn(func: Int): Boolean = kindOf(func) == Kind.SWITCH

/** Czy kanal ma czujnik dwustanowy, ktorego logike mozna odwrocic. */
fun canInvert(func: Int): Boolean = kindOf(func) == Kind.GATE || kindOf(func) == Kind.LOCK || func in OPENING || func in BINARY

fun hasSlider(func: Int): Boolean = kindOf(func) == Kind.SHUTTER || func in setOf(180, 185, 190, 200, 205)

fun hasColor(func: Int): Boolean = func == 190 || func == 200 || func == 205
fun hasWarmth(func: Int): Boolean = func == 185 || func == 205

/** Lampa, ktorej mozna ustawic jasnosc albo kolor. */
fun isLamp(func: Int): Boolean = func == 180 || func == 185 || hasColor(func)

fun lightOf(c: SuplaChannel): Light? {
    if (!c.online || !isLamp(c.func)) return null
    fun percent(i: Int) = c.byte(i).coerceAtMost(100)
    val color = hasColor(c.func)
    return Light(
        white = if (c.func != 190) percent(0) else null,
        color = if (color) c.byte(4) shl 16 or (c.byte(3) shl 8) or c.byte(2) else null,
        glow = if (color) percent(1) else null,
        warmth = if (hasWarmth(c.func)) percent(7) else null,
    )
}

fun colorParam(rgb: Int, glow: Int): Int = glow.coerceIn(0, 100) shl 24 or (rgb and 0xFFFFFF)

fun valveAlert(c: SuplaChannel): ValveAlert {
    if (kindOf(c.func) != Kind.VALVE || !c.online) return ValveAlert.NONE
    val closed = c.byte(0) != 0
    val f = c.byte(1)
    return when {
        closed && f and 1 != 0 -> ValveAlert.FLOOD
        closed && f and 2 != 0 -> ValveAlert.MANUAL
        f and 4 != 0 -> ValveAlert.MOTOR
        else -> ValveAlert.NONE
    }
}

/** Powod, dla ktorego nie otwieramy zaworu bez potwierdzenia ostrzezenia; pusty = mozna. */
fun valveBlock(a: ValveAlert): String = when (a) {
    ValveAlert.FLOOD -> "zamknięty przez zalanie, nic nie wysłano"
    ValveAlert.MANUAL -> "zamknięty ręcznie, nic nie wysłano"
    else -> ""
}

/** Ostrzezenie przed otwarciem zaworu, pokazywane razem z pytaniem; puste = bez ostrzezenia. */
fun valveWarning(a: ValveAlert): String = when (a) {
    ValveAlert.NONE -> ""
    ValveAlert.FLOOD -> "Zawór zamknął się z powodu zalania. Najpierw sprawdź, czy wyciek jest usunięty. Otwarcie skasuje alarm."
    ValveAlert.MANUAL -> "Zawór zamknięto ręcznie. Najpierw sprawdź, czy powodem nie było zalanie."
    ValveAlert.MOTOR -> "Zawór zgłasza problem z silnikiem i może nie otworzyć się do końca. Sprawdź, czy nic go nie blokuje."
}

fun gateState(c: SuplaChannel, invert: Boolean): Gate {
    if (!c.online) return Gate.OFFLINE
    if (!c.hasSensor) return Gate.UNKNOWN
    val closed = (c.sub0 != 0) != invert
    if (!closed && c.sub1 != 0) return Gate.PARTIAL
    return if (closed) Gate.CLOSED else Gate.OPEN
}

fun isOn(c: SuplaChannel): Boolean = when (c.func) {
    180, 185 -> c.byte(0) > 0
    190 -> c.byte(1) > 0
    200, 205 -> c.byte(0) > 0 || c.byte(1) > 0
    else -> c.byte(0) != 0
}

private fun hvacOn(c: SuplaChannel) = c.byte(1) > 1

fun fmt(pattern: String, v: Double): String = String.format(Locale.ROOT, pattern, v).replace('.', ',')

/** Opis stanu. Pusty tekst = SUPLA nie podaje stanu tego kanalu. */
fun stateText(c: SuplaChannel, invert: Boolean): Pair<String, Tone> {
    if (!c.online) return "Offline" to Tone.GREY
    val none = "" to Tone.GREY
    when (kindOf(c.func)) {
        Kind.GATE, Kind.LOCK -> {
            val end = if (c.func == 90) "te" else "ta"
            val dl = if (c.func == 90) "Zamknięte" else "Zamknięta"
            return when (gateState(c, invert)) {
                Gate.CLOSED -> if (c.locked == true) "$dl na klucz" to Tone.GREEN else if (c.locked == false) "$dl, zamek otwarty" to Tone.GREEN else dl to Tone.GREEN
                Gate.OPEN -> "Otwar$end" to Tone.RED
                Gate.PARTIAL -> "Częściowo otwar$end" to Tone.ORANGE
                else -> if (c.locked == null) none else (if (c.locked) "Zamek zamknięty" else "Zamek otwarty") to Tone.GREY
            }
        }

        Kind.SWITCH -> {
            val on = isOn(c)
            val text = if (on && (c.func == 180 || c.func == 185)) "Włączone ${c.byte(0)}%" else if (on) "Włączone" else "Wyłączone"
            return text to if (on) Tone.YELLOW else Tone.GREY
        }

        Kind.SHUTTER -> {
            val p = c.s8(0)
            return when {
                p < 0 -> "Pozycja nieznana" to Tone.GREY
                p >= 100 -> "Zamknięte" to Tone.GREEN
                p == 0 -> "Otwarte" to Tone.CYAN
                else -> "Zamknięte $p%" to Tone.ORANGE
            }
        }

        Kind.VALVE -> {
            val p = c.byte(0)
            return when {
                c.func == 510 && p in 1..99 -> "Zamknięty $p%" to Tone.ORANGE
                p != 0 -> "Zamknięty" to Tone.ORANGE
                else -> "Otwarty" to Tone.GREEN
            }
        }

        Kind.HVAC -> {
            val f = c.u16(6)
            return when {
                !hvacOn(c) -> "Wyłączony" to Tone.GREY
                f and Hvac.HEATING != 0 -> "Grzeje" to Tone.ORANGE
                f and Hvac.COOLING != 0 -> "Chłodzi" to Tone.CYAN
                else -> "Włączony" to Tone.GREEN
            }
        }

        Kind.READONLY -> Unit
    }
    if (c.func in OPENING) {
        val closed = (c.byte(0) != 0) != invert
        return if (closed) "Zamknięte" to Tone.GREEN else "Otwarte" to Tone.RED
    }
    if (c.func in BINARY) {
        val act = (c.byte(0) != 0) != invert
        return if (act) "Aktywny" to Tone.ORANGE else "Nieaktywny" to Tone.GREY
    }
    val d = c.double
    val size = d >= 0 && d < 1e9                             // wartosci ujemne = brak pomiaru
    val text = when (c.func) {
        40 -> if (d > -273.0 && d < 10000.0) fmt("%.1f °C", d) else ""
        42, 45 -> {
            val t = c.s32(0) / 1000.0
            val h = c.s32(4) / 1000.0
            val okT = c.func == 45 && t > -273.0
            val okH = h in 0.0..100.0
            listOfNotNull(if (okT) fmt("%.1f °C", t) else null, if (okH) fmt("%.0f%%", h) else null).joinToString("  ")
        }

        250 -> if (size) fmt("%.1f m/s", d) else ""
        260 -> if (size) fmt("%.0f hPa", d) else ""
        270 -> if (size) fmt("%.1f mm", d / 1000) else ""
        280 -> if (!size) "" else if (d >= 1000) fmt("%.2f kg", d / 1000) else fmt("%.0f g", d)
        210, 220 -> if (size) fmt("%.2f m", d) else ""
        310 -> fmt("%.2f kWh", (c.value ushr 8 and 0xFFFFFFFFL) / 100.0)
        315, 320, 330, 340 -> {
            // liczba bez znaku w tysiecznych; tyle samo miejsc po przecinku co w aplikacji Supla
            val unit = c.units?.after?.ifEmpty { null } ?: if (c.func == 315) "kWh" else if (c.func == 340) "" else "m³"
            if (c.value < 0) "" else "${fmt("%.3f", c.value / 1000.0)} $unit".trim()
        }

        350 -> if (c.value < 0) "" else "${fmt("%.0f", c.value / 1000.0)} ${c.units?.after.orEmpty()}".trim()
        360 -> if (c.value < 0) "" else (c.value / 1000).let { t -> if (t >= 3600) "${t / 3600} h ${t / 60 % 60} min" else if (t >= 60) "${t / 60} min ${t % 60} s" else "$t s" }
        520, 530 -> if (d.isNaN() || d.isInfinite()) "" else {
            val u = c.units
            val n = fmt("%.${(u?.precision ?: 2).coerceIn(0, 4)}f", d)
            (u?.before ?: "") + (if (n.none { it in '1'..'9' }) n.removePrefix("-") else n) + (u?.after ?: "")
        }

        980, 981, 982 -> if (c.byte(0) in 1..101) "${c.byte(0) - 1}%" else ""
        else -> ""
    }
    return if (text.isEmpty()) none else text to Tone.CYAN
}

/** Polozenie rolety albo jasnosc 0-100, null = nieznane. */
fun level(c: SuplaChannel): Int? {
    if (!c.online || !hasSlider(c.func)) return null
    val p = c.s8(if (c.func == 190) 1 else 0)
    return if (p < 0) null else minOf(p, 100)
}

fun temperature(c: SuplaChannel): Double? {
    if (!c.online) return null
    val d = when (c.func) {
        40 -> c.double
        45 -> c.s32(0) / 1000.0
        else -> return null
    }
    return if (d > -273.0 && d < 1000.0) d else null
}

fun humidity(c: SuplaChannel): Double? {
    if (!c.online || (c.func != 42 && c.func != 45)) return null
    return (c.s32(4) / 1000.0).takeIf { it in 0.0..100.0 }
}

fun setpoint(c: SuplaChannel): Setpoint {
    if (kindOf(c.func) != Kind.HVAC) return Setpoint(false, false, false, 0, 0)
    val f = c.u16(6)
    val mode = c.byte(1)
    val hs = f and Hvac.HEAT_SET != 0
    val cs = f and Hvac.COOL_SET != 0
    val dual = mode == 4 && hs && cs
    val cool = !dual && (mode == 3 || (c.func == 420 && f and Hvac.COOL != 0) || (!hs && cs))
    fun tenth(v: Int) = (v + if (v < 0) -5 else 5) / 10
    val lo = tenth(c.s16(if (cool) 4 else 2))
    return Setpoint(if (cool) cs else hs, cool, dual, lo, if (dual) tenth(c.s16(4)) else lo)
}

/** Dozwolona temperatura zadana w dziesiatych stopnia. */
fun setpointRange(func: Int): IntRange = when (func) {
    426 -> 50..800                                           // ciepla woda uzytkowa
    425 -> 0..500                                            // termostat roznicowy: roznica temperatur
    else -> 50..350
}

/** Temperatura zadana po nacisnieciu - lub +. Nigdy nie przeskakuje w strone przeciwna do nacisnietego przycisku. */
fun stepSetpoint(func: Int, current: Int, delta: Int): Int {
    val r = setpointRange(func)
    return (current + delta).coerceIn(minOf(r.first, current), maxOf(r.last, current))
}

fun hvacWork(c: SuplaChannel): HvacWork = when {
    !c.online -> HvacWork.OFFLINE
    !hvacOn(c) -> HvacWork.OFF
    c.u16(6) and Hvac.HEATING != 0 -> HvacWork.HEATING
    c.u16(6) and Hvac.COOLING != 0 -> HvacWork.COOLING
    else -> HvacWork.WAITING
}

fun hvacMode(c: SuplaChannel): HvacMode =
    if (!hvacOn(c)) HvacMode.OFF else if (c.u16(6) and Hvac.WEEKLY != 0) HvacMode.PROGRAM else HvacMode.MANUAL

/** Stan do ostrzezenia o otwarciu: ON = otwarte / wlaczone, OFF = zamkniete / wylaczone. */
fun eventOf(c: SuplaChannel, invert: Boolean): Event {
    if (!c.online) return Event.NONE
    fun two(on: Boolean) = if (on) Event.ON else Event.OFF
    return when (kindOf(c.func)) {
        Kind.GATE, Kind.LOCK -> when (gateState(c, invert)) {
            Gate.OPEN -> Event.ON
            Gate.CLOSED -> Event.OFF
            Gate.PARTIAL -> Event.PARTIAL
            else -> Event.NONE
        }

        Kind.SWITCH -> two(isOn(c))
        Kind.HVAC -> two(hvacOn(c))
        Kind.VALVE -> two(c.byte(0) == 0)
        Kind.SHUTTER -> c.s8(0).let { if (it < 0) Event.NONE else if (it == 0) Event.ON else if (it >= 100) Event.OFF else Event.PARTIAL }
        Kind.READONLY -> when (c.func) {
            in OPENING -> two((c.byte(0) != 0) == invert)
            in BINARY -> two((c.byte(0) != 0) != invert)
            else -> Event.NONE
        }
    }
}

/** Akcja do wyslania (id > 0) albo powod, dla ktorego nic nie wolno wyslac. */
data class Decision(val action: Int, val why: String = "")

/** sure = uzytkownik potwierdzil ostrzezenie o zaworze. Bez tego zawor zamkniety przez zalanie sie nie otworzy, takze gdy stan zmienil sie tuz przed dotknieciem. */
fun decide(c: SuplaChannel, invert: Boolean, op: Op, sure: Boolean = false): Decision {
    val k = kindOf(c.func)
    if (k == Kind.READONLY) return Decision(0, "tego kanału nie można sterować")
    if (!c.online) return Decision(0, "urządzenie offline")
    val on = Decision(Action.TURN_ON)
    val off = Decision(Action.TURN_OFF)
    when (op) {
        Op.STOP -> if (k == Kind.SHUTTER) return Decision(Action.STOP)
        Op.SET -> if (hasSlider(c.func)) return Decision(if (k == Kind.SHUTTER) Action.SHUT_PARTIALLY else Action.SET_RGBW)
        Op.COLOR -> if (hasColor(c.func)) return Decision(Action.SET_RGBW)
        Op.WHITE -> if (hasWarmth(c.func)) return Decision(Action.SET_RGBW)
        Op.TEMP -> if (k == Kind.HVAC && setpoint(c).ok) return Decision(Action.HVAC_SET)
        Op.MANUAL -> if (k == Kind.HVAC) return Decision(Action.MANUAL_MODE)
        Op.PROGRAM -> if (k == Kind.HVAC) return Decision(Action.PROGRAM_MODE)
        Op.HOLD, Op.A, Op.B -> return when (k) {
            Kind.GATE -> {
                // Impuls recznie wysylamy zawsze. "Otworz" i "zamknij" tylko wtedy, gdy czujnik jednoznacznie pokazuje stan przeciwny:
                // impuls w trakcie ruchu moglby zatrzymac lub odwrocic brame.
                val g = gateState(c, invert)
                when {
                    op == Op.HOLD || g == (if (op == Op.A) Gate.CLOSED else Gate.OPEN) -> Decision(Action.OPEN_CLOSE)
                    g == Gate.PARTIAL -> Decision(0, "częściowo otwarta, nic nie wysłano")
                    g == Gate.OPEN -> Decision(0, "już otwarta")
                    g == Gate.CLOSED -> Decision(0, "już zamknięta")
                    else -> Decision(0, "stan nieznany, nic nie wysłano")
                }
            }

            Kind.LOCK -> Decision(Action.OPEN)
            Kind.SWITCH -> if (op == Op.HOLD) (if (isOn(c)) off else on) else if (op == Op.A) on else off
            Kind.HVAC -> if (op == Op.HOLD) (if (hvacOn(c)) off else on) else if (op == Op.A) on else off
            Kind.SHUTTER -> Decision(if (op == Op.HOLD) Action.STEP_BY_STEP else if (op == Op.A) Action.REVEAL else Action.SHUT)
            Kind.VALVE -> {
                val open = if (op == Op.HOLD) c.byte(0) != 0 else op == Op.A
                val why = if (open && !(sure && op == Op.A)) valveBlock(valveAlert(c)) else ""   // zamknac wolno zawsze
                if (why.isNotEmpty()) Decision(0, why) else Decision(if (open) Action.OPEN else Action.CLOSE)
            }

            Kind.READONLY -> Decision(0)
        }
    }
    return Decision(0, "niedozwolone polecenie")
}

/** Kanal przygotowany do pokazania na ekranie. */
data class ChannelView(
    val id: Int,
    val func: Int,
    val kind: Kind,
    val name: String,
    val online: Boolean,
    val child: Boolean,
    val gate: Gate,
    val event: Event,
    val state: String,
    val tone: Tone,
    val on: Boolean,
    val level: Int?,
    val temp: Double?,
    val hum: Double?,
    val set: Setpoint,
    val mode: HvacMode,
    val work: HvacWork = HvacWork.OFF,
    val battery: Battery? = null,
    /** Ostatni znany odczyt, gdy biezacego nie ma. */
    val old: Old? = null,
    val meter: Meter? = null,
    val light: Light? = null,
    val valve: ValveAlert = ValveAlert.NONE,
    val room: Room? = null,
    val parts: List<Part> = emptyList(),
    /** Stan licznika przypisanego do wlacznika, np. "123,45 kWh". */
    val counter: String? = null,
    val timer: Boolean = false,
    /** Termostat: otwarcie glowicy w procentach, gdy urzadzenie je podaje. */
    val opening: Int? = null,
    /** Kanal przypisany do innego, ale z wlasnymi ostrzezeniami i powiadomieniami. */
    val watchable: Boolean = false,
    val owner: String? = null,
    /** Nazwa termostatu glownego, gdy ten jest podrzedny. */
    val master: String? = null,
    val look: GateLook? = null,
    /** Licznik z historia: ten kanal albo przypisany do niego. */
    val meterRef: CounterRef? = null,
    /** Kanal, ktorego wykres mozna pokazac: ten albo przypisany licznik lub termometr. */
    val chart: CounterRef? = null,
    /** Numer wlasnej ikony z SUPLA Cloud, 0 = brak. */
    val userIcon: Int = 0,
    /** Kanal umie tylko pokazywac stan, bo tak wybral uzytkownik. */
    val sensorOnly: Boolean = false,
    /** Okres, z ktorego jest pokazany stan licznika, np. "24 h"; pusty = stan calkowity. */
    val span: String = "",
    /** Kolejnosc pomiarow na kafelku wlacznika z licznikiem. */
    val measures: List<Measure> = Measure.entries,
    /** Furtka albo drzwi: czy zamek jest zamkniety; null = nie ma czujnika zamka albo milczy. */
    val locked: Boolean? = null,
)

data class Old(val at: Long, val state: String, val temp: Double?, val hum: Double?)

fun viewOf(c: SuplaChannel, invert: Boolean, reading: Reading? = null, sensorBattery: Battery? = null, find: (Int) -> SuplaChannel?): ChannelView {
    val kind = kindOf(c.func)
    val (text, tone) = stateText(c, invert)
    val measured = if (kind == Kind.HVAC && c.thermoId != 0) find(c.thermoId) ?: c else c
    val counter = if (c.meterId == 0) null else find(c.meterId)?.takeIf { it.online }
    val meter = c.meter ?: counter?.meter
    val owner = if (c.parentId == 0) null else find(c.parentId)
    return ChannelView(
        id = c.id, func = c.func, kind = kind,
        name = c.caption.ifBlank { funcName(c.func) },
        online = c.online, child = c.parentId != 0,
        gate = if (kind == Kind.GATE || kind == Kind.LOCK) gateState(c, invert) else Gate.UNKNOWN,
        event = eventOf(c, invert),
        state = text, tone = tone, on = isOn(c), level = level(c),
        temp = temperature(measured), hum = humidity(c),
        set = setpoint(c), mode = if (kind == Kind.HVAC) hvacMode(c) else HvacMode.OFF,
        work = if (kind == Kind.HVAC) hvacWork(c) else HvacWork.OFF,
        battery = c.battery ?: measured.battery ?: sensorBattery,
        meter = if (c.online) meter else null,
        light = lightOf(c),
        counter = counter?.takeIf { c.online }?.let { stateText(it, false).first }?.ifEmpty { null },
        timer = c.timer, look = gateLook(c.func, c.icon), userIcon = c.userIcon,
        locked = if (c.online) c.locked else null,
        chart = chartRef(c, find),
        meterRef = counterRef(c) ?: if (c.meterId == 0) null else find(c.meterId)?.let { counterRef(it) },
        opening = if (kind == Kind.HVAC && c.online && c.byte(0) in 3..102) c.byte(0) - 2 else null,
        watchable = watchable(c, owner), owner = owner?.let { it.caption.ifBlank { funcName(it.func) } },
        valve = valveAlert(c),
        room = if (c.locationId == 0) null else Room(c.locationId, c.location.ifBlank { "Lokalizacja ${c.locationId}" }),
        old = if (reading == null || hasReading(c)) null else {
            val o = c.copy(online = true, value = reading.value)
            Old(reading.at, stateText(o, false).first, temperature(o), humidity(o)).takeIf { it.state.isNotEmpty() }
        },
    )
}

/** Wlacznik uzyty jako wejscie: panel tylko pokazuje, czy jest zalaczony. */
fun canBeSensor(func: Int): Boolean = func == 130 || func == 140

private fun asSensor(v: ChannelView, c: SuplaChannel, invert: Boolean): ChannelView {
    val active = isOn(c) != invert
    return v.copy(
        kind = Kind.READONLY, sensorOnly = true, event = if (!c.online) Event.NONE else if (active) Event.ON else Event.OFF, timer = false,
        state = if (!c.online) "Offline" else if (active) "Aktywny" else "Nieaktywny", tone = if (c.online && active) Tone.ORANGE else Tone.GREY,
    )
}

/** Wszystkie kanaly gotowe do pokazania. Bateria czujnika przypisanego do bramy lub termostatu jest widoczna na ich kafelkach. */
fun viewsOf(list: List<SuplaChannel>, inverted: Set<Int>, readings: Map<Int, Reading> = emptyMap(), sensorsOnly: Set<Int> = emptySet()): List<ChannelView> {
    val byId = list.associateBy { it.id }
    val sensors = list.filter { it.parentId != 0 && it.battery != null }.groupBy { it.parentId }
        .mapValues { (_, l) -> l.mapNotNull { it.battery }.minBy { if (it.low) -1 else it.level ?: 100 } } + list.filter { kindOf(it.func) == Kind.LOCK }
        .mapNotNull { c -> c.links.mapNotNull { byId[it.id]?.battery }.minByOrNull { if (it.low) -1 else it.level ?: 100 }?.let { c.id to it } }
    return withParts(list, list.map { c -> viewOf(c, c.id in inverted, readings[c.id], sensors[c.id]) { byId[it] }.let { v -> if (c.id in sensorsOnly && canBeSensor(c.func)) asSensor(v, c, c.id in inverted) else v } })
}

/** Czujnik przypisany np. do termostatu powiadamia sam; przy bramie i drzwiach robi to brama. */
fun watchable(c: SuplaChannel, owner: SuplaChannel?): Boolean =
    c.parentId != 0 && kindOf(c.func) == Kind.READONLY && canInvert(c.func) && owner != null && kindOf(owner.func).let { it != Kind.GATE && it != Kind.LOCK }

/** Pomiary przy wlaczniku. Kolejnosc domyslna; uzytkownik moze ja zmienic dla kazdego kanalu. */
enum class Measure(val title: String) { COUNTER("Licznik"), POWER("Moc"), VOLTS("Napięcie"), AMPS("Natężenie") }

/** Pomiary, ktore ten wlacznik podaje, w kolejnosci z kafelka. Napiecie i prad tylko przy jednej fazie. */
fun measuresOf(v: ChannelView): List<Pair<Measure, String>> {
    if (v.kind != Kind.SWITCH) return emptyList()
    val p = v.meter?.phases?.singleOrNull()
    return v.measures.mapNotNull { m ->
        when (m) {
            Measure.COUNTER -> v.counter
            Measure.POWER -> v.meter?.power?.let { powerText(it) }
            Measure.VOLTS -> p?.volts?.let { fmt("%.0f V", it) }
            Measure.AMPS -> p?.amps?.let { fmt("%.2f A", it) }
        }?.let { m to it }
    }
}

fun counterTexts(v: ChannelView): List<String> = measuresOf(v).map { it.second }

/** Zapis kolejnosci, np. "POWER.COUNTER.VOLTS.AMPS". Nieznane nazwy pomija, brakujace dopisuje na koncu; null = kolejnosc domyslna. */
fun readMeasures(s: String): List<Measure>? =
    (s.split('.').mapNotNull { n -> Measure.entries.firstOrNull { it.name == n } } + Measure.entries).distinct().takeIf { it != Measure.entries.toList() }

/** Widoczne pomiary dostaja nowa kolejnosc, a te, ktorych kanal nie podaje, zostaja za nimi. */
fun reorder(all: List<Measure>, shown: List<Measure>): List<Measure> = (shown + all).distinct()

/** Moc na kafelku: "0,0 W", "104,3 W", "12,3 kW". */
fun powerText(w: Double): String = if (abs(w) >= 10_000) fmt("%.1f kW", w / 1000) else fmt("%.1f W", if (abs(w) < 0.05) 0.0 else w)

/** Krocej, w zdaniach i przy fazach: "7,4 W", "1250 W", "12,3 kW". */
fun shortPower(w: Double): String {
    val a = abs(w)
    return if (a >= 10_000) fmt("%.1f kW", w / 1000) else if (a >= 10 || a < 0.05) fmt("%.0f W", if (a < 0.05) 0.0 else w) else fmt("%.1f W", w)
}

fun phaseText(p: Phase, power: Boolean): String = listOfNotNull(
    p.volts?.let { fmt("%.0f V", it) }, p.amps?.let { fmt("%.2f A", it) }, if (power) p.watts?.let { shortPower(it) } else null,
).joinToString(" · ")
