package io.github.lector81.suplus.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Stale protokolu SUPLA (z proto.h biblioteki SUPLA, GPL-2.0). Liczby sa w kolejnosci little-endian, struktury bez wyrownania. */
object P {
    const val PROTO_VERSION = 29
    const val PROTO_VERSION_OLDEST = 19
    const val PROTO_VERSION_MAX = 30
    const val HEADER = 18
    const val MAX_DATA = 131072
    val TAG = byteArrayOf(0x53, 0x55, 0x50, 0x4C, 0x41)

    // wywolania
    const val VERSION_ERROR = 30
    const val PING = 40
    const val REGISTER_CLIENT_D = 87
    const val REGISTER_CLIENT_RESULT_D = 96
    const val LOCATION_UPDATE = 130
    const val LOCATION_PACK = 140
    const val VALUE_UPDATE = 170
    const val VALUE_UPDATE_B = 171
    const val GET_NEXT = 180
    const val OAUTH_REQUEST = 340
    const val OAUTH_RESULT = 350
    const val CHANNEL_PACK_D = 362
    const val CHANNEL_PACK_E = 363
    const val GROUP_PACK = 380
    const val GROUP_PACK_B = 381
    const val GROUP_RELATION_PACK = 390
    const val RELATION_PACK = 395
    const val VALUE_PACK = 400
    const val VALUE_PACK_B = 401
    const val EXTENDED_VALUE_PACK = 405
    const val STATE_PACK = 408
    const val SCENE_PACK = 900
    const val SCENE_STATE_PACK = 910
    const val EXECUTE_ACTION = 1000
    const val TIMER_ARM = 800
    const val GET_CHANNEL_CONFIG = 1200
    const val CHANNEL_CONFIG = 1210
    const val ACTION_RESULT = 1020
    const val GET_VALUE_WITH_AUTH = 1030
    const val GET_VALUE_RESULT = 1040

    // rozmiary
    const val EMAIL = 256
    const val PASSWORD = 64
    const val ACCESS_PASSWORD = 33
    const val VALUE_WITH_AUTH = 4 + 33 + 256 + 16 + 16 + 65 + 4   // TCS_GetChannelValueWithAuth
    const val KEY = 16
    const val CLIENT_NAME = 201
    const val SOFTVER = 21
    const val SERVER_NAME = 65
    const val CAPTION = 401
    const val PACK_MAX = 20
    const val RELATION_PACK_MAX = 100
    const val EXTENDED_PACK_MAX = 5
    const val CHANNEL_STATE = 50                             // TDSC_ChannelState
    const val UNIT = 15
    const val OAUTH_TOKEN = 256
    const val EV_IMPULSE_COUNTER = 20
    const val EV_ELECTRICITY_METER_V3 = 14
    const val METER_HEAD = 144                               // TElectricityMeter_ExtendedValue_V3 bez listy pomiarow
    const val METER_MEASUREMENT = 62
    const val METER_VOLTAGE = 0x2
    const val METER_CURRENT = 0x4
    const val METER_POWER = 0x8
    const val METER_CURRENT_OVER_65A = 0x1000
    const val METER_POWER_KW = 0x100000
    const val METER_FORWARD = 0x100                          // energia pobrana i oddana, suma z faz
    const val METER_REVERSE = 0x200
    const val STATE_BATTERY_LEVEL = 0x4
    const val STATE_BATTERY_POWERED = 0x8
    const val STATE_BATTERY_STATE = 0x20000

    const val RESULT_TRUE = 3
    const val CODE_OFFLINE = 38
    const val SUBJECT_CHANNEL = 1
    const val SUBJECT_GROUP = 2
    const val SUBJECT_SCENE = 3
    const val RELATION_METER = 3
    const val RELATION_MASTER = 20
    const val RELATION_SOURCE = 21
    const val RELATION_PUMP = 22
    const val RELATION_MAIN_THERMOMETER = 4
    const val TYPE_RELAY = 2900
    const val FLAG_TIMER = 0x01000000                         // kanal umie wlaczyc albo wylaczyc sie na czas
    const val FUNC_ACTION_TRIGGER = 700
    const val SUBV_SENSOR = 1
}

/** Akcje SUPLA (ACTION_* z proto.h) */
object Action {
    const val OPEN = 10
    const val CLOSE = 20
    const val SHUT = 30
    const val REVEAL = 40
    const val SHUT_PARTIALLY = 51
    const val TURN_ON = 60
    const val TURN_OFF = 70
    const val SET_RGBW = 80
    const val OPEN_CLOSE = 90
    const val STOP = 100
    const val STEP_BY_STEP = 160
    const val HVAC_SET = 230
    const val PROGRAM_MODE = 231
    const val MANUAL_MODE = 232
    const val EXECUTE = 3000
    const val INTERRUPT = 3001
}

class ProtocolException(message: String) : Exception(message)

class Packet(val version: Int, val rrId: Int, val callId: Int, val data: ByteArray)

fun le(data: ByteArray): ByteBuffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)

/** Tekst UTF-8 w polu o stalym rozmiarze, zawsze z zerem na koncu; przyciety nie rozcina znaku. */
internal fun ByteBuffer.putText(s: String, size: Int) {
    val b = s.toByteArray(Charsets.UTF_8)
    var n = minOf(b.size, size - 1)
    if (n < b.size) while (n > 0 && (b[n].toInt() and 0xC0) == 0x80) n--
    put(b, 0, n)
    repeat(size - n) { put(0) }
}

fun encodePacket(version: Int, rrId: Int, callId: Int, data: ByteArray): ByteArray {
    val out = ByteBuffer.allocate(P.HEADER + data.size + P.TAG.size).order(ByteOrder.LITTLE_ENDIAN)
    out.put(P.TAG).put(version.toByte()).putInt(rrId).putInt(callId).putInt(data.size).put(data).put(P.TAG)
    return out.array()
}

/** Sklada pakiety z kawalkow danych odebranych z sieci. */
class PacketReader {
    private var buf = ByteArray(4096)
    private var len = 0

    fun feed(data: ByteArray, onPacket: (Packet) -> Unit) {
        if (len + data.size > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, len + data.size))
        System.arraycopy(data, 0, buf, len, data.size)
        len += data.size
        var pos = 0
        while (len - pos >= P.HEADER) {
            if (!tagAt(pos)) throw ProtocolException("niezrozumiała odpowiedź serwera")
            val h = ByteBuffer.wrap(buf, pos + P.TAG.size, P.HEADER - P.TAG.size).order(ByteOrder.LITTLE_ENDIAN)
            val version = h.get().toInt() and 255
            val rr = h.int
            val call = h.int
            val size = h.int
            if (version == 0 || version > P.PROTO_VERSION_MAX) throw ProtocolException("nieobsługiwana wersja protokołu $version")
            if (size < 0 || size > P.MAX_DATA) throw ProtocolException("nieprawidłowy rozmiar pakietu")
            val total = P.HEADER + size + P.TAG.size
            if (len - pos < total) break
            if (!tagAt(pos + P.HEADER + size)) throw ProtocolException("uszkodzony pakiet")
            onPacket(Packet(version, rr, call, buf.copyOfRange(pos + P.HEADER, pos + P.HEADER + size)))
            pos += total
        }
        System.arraycopy(buf, pos, buf, 0, len - pos)
        len -= pos
    }

    private fun tagAt(at: Int): Boolean = P.TAG.indices.all { buf[at + it] == P.TAG[it] }
}
