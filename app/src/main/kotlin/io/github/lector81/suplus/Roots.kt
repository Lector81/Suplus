package io.github.lector81.suplus

import android.content.Context
import android.util.Log
import io.github.lector81.suplus.core.Trust
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext

/**
 * Android 6 i 7 nie zna nowszych urzedow certyfikacji (np. Let's Encrypt), a tych systemow nikt juz nie aktualizuje. Dolaczamy je
 * z listy Mozilli (res/raw/urzedy.pem) obok systemowych. Dotyczy wszystkich polaczen aplikacji: SUPLA, pogody i GitHuba.
 */
fun addRoots(context: Context) {
    runCatching {
        val certs = context.resources.openRawResource(R.raw.urzedy).use { CertificateFactory.getInstance("X.509").generateCertificates(it) }
        Trust.extra = certs.filterIsInstance<X509Certificate>()
        HttpsURLConnection.setDefaultSSLSocketFactory(SSLContext.getInstance("TLS").apply { init(null, arrayOf(Trust.manager()), null) }.socketFactory)
    }.onFailure { Log.w("Suplus", "urzedy certyfikacji", it) }
}
