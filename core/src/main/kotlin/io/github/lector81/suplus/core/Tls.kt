package io.github.lector81.suplus.core

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** Zapamietany klucz serwera: "system" = certyfikat byl potwierdzony przez urzad, inaczej skrot klucza publicznego. */
interface PinStore {
    fun get(host: String): String?
    fun set(host: String, pin: String)
}

/**
 * Polaczenie TLS z serwerem SUPLA (port 2016). Certyfikat potwierdzony przez urzad certyfikacji jest przyjmowany zawsze.
 * Prywatne serwery SUPLA maja certyfikaty wlasne, wiec taki klucz jest zapamietywany przy pierwszym polaczeniu, a kazda pozniejsza
 * zmiana zatrzymuje polaczenie do czasu decyzji uzytkownika. Sprawdzenie nastepuje przed wyslaniem jakichkolwiek danych.
 */
class TlsConnector(private val pins: PinStore, private val port: Int = 2016) : Connector {
    override fun open(host: String): Connection {
        val raw = Socket()
        try {
            raw.connect(InetSocketAddress(host, port), 10_000)
            raw.tcpNoDelay = true
            raw.soTimeout = 12_000
            val chain = arrayOfNulls<Array<X509Certificate>>(1)
            val recorder = object : X509TrustManager {       // tylko zapisuje certyfikaty; decyzja zapada w verify()
                override fun checkClientTrusted(c: Array<X509Certificate>, a: String) = throw SSLException("klient")
                override fun checkServerTrusted(c: Array<X509Certificate>, a: String) { chain[0] = c }
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
            val ctx = SSLContext.getInstance("TLS").apply { init(null, arrayOf(recorder), null) }
            val tls = ctx.socketFactory.createSocket(raw, host, port, true) as SSLSocket
            tls.startHandshake()
            verify(host, tls, chain[0] ?: throw SSLException("serwer nie podał certyfikatu"))
            tls.soTimeout = 0
            return object : Connection {
                override val input: InputStream = tls.inputStream
                override val output: OutputStream = tls.outputStream
                override fun close() = tls.close()
            }
        } catch (e: Exception) {
            runCatching { raw.close() }
            throw when (e) {
                is CertificateChangedException -> e
                is UnknownHostException -> IOException("nie znaleziono serwera $host (brak internetu?)", e)
                is SocketTimeoutException -> IOException("serwer $host nie odpowiada", e)
                is SSLException -> IOException("błąd szyfrowania z $host", e)
                else -> IOException("nie można połączyć z $host", e)
            }
        }
    }

    private fun verify(host: String, tls: SSLSocket, chain: Array<X509Certificate>) {
        val leaf = chain.firstOrNull() ?: throw SSLException("serwer nie podał certyfikatu")
        val trusted = runCatching {
            Trust.manager().checkServerTrusted(chain, "ECDHE_RSA")
            HttpsURLConnection.getDefaultHostnameVerifier().verify(host, tls.session)
        }.getOrDefault(false)
        val pin = if (trusted) "system" else sha256(leaf.publicKey.encoded)
        val known = pins.get(host)
        if (!trusted && known != null && known != pin)
            throw CertificateChangedException("certyfikat serwera $host zmienił się – potwierdź go w zakładce Panel")
        if (known != pin) pins.set(host, pin)
    }

    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
}

/**
 * Urzedy certyfikacji: systemowe, a na Androidzie 6 i 7 takze dolaczone do aplikacji. Tamte systemy nie znaja nowszych urzedow
 * (np. Let's Encrypt) i odrzucalyby poprawne certyfikaty.
 */
object Trust {
    @Volatile var extra: List<X509Certificate> = emptyList()

    fun manager(): X509TrustManager {
        val system = of(null)
        val more = extra
        if (more.isEmpty()) return system
        val own = of(KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            more.forEachIndexed { i, c -> setCertificateEntry("u$i", c) }
        })
        return object : X509TrustManager {
            override fun checkClientTrusted(c: Array<X509Certificate>, a: String) = system.checkClientTrusted(c, a)
            override fun checkServerTrusted(c: Array<X509Certificate>, a: String) = try {
                system.checkServerTrusted(c, a)
            } catch (_: CertificateException) {
                own.checkServerTrusted(c, a)
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers + own.acceptedIssuers
        }
    }

    private fun of(keys: KeyStore?): X509TrustManager {
        val f = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        f.init(keys)
        return f.trustManagers.filterIsInstance<X509TrustManager>().first()
    }
}

/** "https://svr5.supla.org/abc" -> "svr5.supla.org" */
fun cleanHost(s: String): String = s.trim().lowercase().removePrefix("https://").removePrefix("http://").substringBefore('/').substringBefore(':').trim()
