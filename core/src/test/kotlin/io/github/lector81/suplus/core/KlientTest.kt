package io.github.lector81.suplus.core

import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Klient w calosci: prawdziwe gniazda i atrapa serwera SUPLA. */
class KlientTest {
    private class Server(val oldVersion: Int = 0) {
        val socket = ServerSocket(0)
        val received = LinkedBlockingQueue<Packet>()
        @Volatile var client: Socket? = null

        init {
            thread(isDaemon = true) {
                while (!socket.isClosed) {
                    val c = try { socket.accept() } catch (_: IOException) { break }
                    client = c
                    thread(isDaemon = true) { serve(c) }
                }
            }
        }

        private fun serve(c: Socket) {
            val r = PacketReader()
            val buf = ByteArray(1000)
            try {
                while (true) {
                    val n = c.getInputStream().read(buf)
                    if (n < 0) break
                    r.feed(buf.copyOf(n)) {
                        received.add(it)
                        if (it.callId == P.REGISTER_CLIENT_D) {
                            if (oldVersion in 1 until it.version) send(P.VERSION_ERROR, byteArrayOf(1, oldVersion.toByte()))
                            else {
                                send(P.REGISTER_CLIENT_RESULT_D, data(31) { putInt(3); position(20); put(60) })
                                send(P.CHANNEL_PACK_E, channel(5, 140, "Lampa"))
                            }
                        }
                    }
                }
            } catch (_: IOException) {
            }
        }

        fun data(n: Int, f: ByteBuffer.() -> Unit): ByteArray = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN).apply(f).array()

        fun channel(id: Int, func: Int, name: String): ByteArray {
            val b = name.toByteArray() + 0
            return data(8 + 72 + b.size) {
                putInt(1); putInt(0); put(1); putInt(id); position(position() + 12); putInt(func); position(position() + 12 + 4 + 8 + 1)
                put(1); putLong(0); putLong(0); put(0); putInt(b.size); put(b)
            }.let { it.copyOf(8 + 1 + 4 * 7 + 4 + 4 + 8 + 2 + 17 + 4 + b.size) }
        }

        fun send(call: Int, data: ByteArray) = client!!.getOutputStream().write(encodePacket(if (oldVersion > 0) oldVersion else 29, 1, call, data))
        fun next(call: Int): Packet {
            while (true) {
                val p = assertNotNull(received.poll(5, TimeUnit.SECONDS), "brak pakietu $call")
                if (p.callId == call) return p
            }
        }
    }

    private val events = LinkedBlockingQueue<Any>()
    private var client: SuplaClient? = null

    private fun client(port: () -> Int) = SuplaClient(
        connector = { host ->
            val s = Socket(host, port())
            object : Connection {
                override val input = s.getInputStream()
                override val output = s.getOutputStream()
                override fun close() = s.close()
            }
        },
        identity = { Identity("127.0.0.1", "a@b.pl", "", ByteArray(16), ByteArray(16), "Test", "Suplus") },
        inverted = { false },
        listener = object : SuplaClient.Listener {
            override fun onStatus(status: LinkStatus) { events.add(status) }
            override fun onChannels(channels: List<SuplaChannel>) { events.add(channels) }
            override fun onMessage(text: String) { events.add(text) }
            override fun onRegistered() = Unit
        },
        retryMs = 100,
    ).also { client = it }

    @AfterTest
    fun after() { client?.stop() }

    private inline fun <reified T> await(match: (T) -> Boolean): T {
        while (true) {
            val e = assertNotNull(events.poll(8, TimeUnit.SECONDS), "brak zdarzenia ${T::class}")
            if (e is T && match(e)) return e
        }
    }

    @Test
    fun polaczenieIPolecenie() {
        val srv = Server()
        val c = client { srv.socket.localPort }
        c.start()
        await<LinkStatus> { it.link == Link.OK }
        assertEquals("Lampa", await<List<SuplaChannel>> { it.isNotEmpty() }.single().caption)
        srv.next(P.GET_NEXT)
        c.send(Op.HOLD, 5)
        assertEquals("Lampa: wysłano włącz", await<String> { true })
        val a = le(srv.next(P.EXECUTE_ACTION).data)
        assertEquals(listOf(Action.TURN_ON, 5), listOf(a.int, a.int))
        c.send(Op.B, 5)                                                          // juz wylaczona: komunikat mowi prawde, a polecenie i tak idzie
        assertEquals("Lampa: już wyłączone", await<String> { true })
        assertEquals(Action.TURN_OFF, le(srv.next(P.EXECUTE_ACTION).data).int)
        srv.send(P.ACTION_RESULT, ByteArray(13).also { it[0] = 38; it[5] = 5; it[9] = 1 })
        assertEquals("Kanał „Lampa” jest offline.", await<String> { true })
        assertEquals(false, await<List<SuplaChannel>> { true }.single().online)
        c.send(Op.HOLD, 5)
        assertEquals("Kanał „Lampa” jest offline.", await<String> { true })
        srv.send(P.ACTION_RESULT, ByteArray(13).also { it[0] = 24; it[5] = 5; it[9] = 1 })
        assertEquals("Lampa: brak uprawnień do tego polecenia.", await<String> { true })
        srv.send(P.ACTION_RESULT, ByteArray(13).also { it[0] = 99.toByte(); it[5] = 77; it[9] = 1 })
        assertEquals("Serwer odrzucił polecenie (kod 99).", await<String> { true })
    }

    @Test
    fun ponawiaPoZerwaniu() {
        val srv = Server()
        val c = client { srv.socket.localPort }
        c.start()
        await<LinkStatus> { it.link == Link.OK }
        srv.client!!.close()
        await<LinkStatus> { it.link == Link.ERROR }
        await<LinkStatus> { it.link == Link.OK }
        c.reconnect()                                                            // nowe ustawienia: nowa sesja bez bledu na ekranie
        await<LinkStatus> { assertTrue(it.link != Link.ERROR, it.detail); it.link == Link.OK }
    }

    @Test
    fun starszySerwer() {
        val srv = Server(oldVersion = 25)
        client { srv.socket.localPort }.start()
        assertEquals(29, srv.next(P.REGISTER_CLIENT_D).version)
        assertEquals(25, srv.next(P.REGISTER_CLIENT_D).version)
        await<LinkStatus> { it.link == Link.OK }
    }

    @Test
    fun bezPolaczeniaPolecenieJestOdrzucane() {
        val c = client { 1 }
        c.start()
        await<LinkStatus> { it.link == Link.ERROR }
        c.send(Op.HOLD, 5)
        assertTrue(await<String> { true }.startsWith("Komenda: brak"))
    }
}
