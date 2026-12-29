package dev.veil.installer.remote

import android.content.Context
import android.util.Base64
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

/** The TV this phone paired with for the remote: its address, its name, and its pinned certificate. */
object RemoteStore {
    private const val PREFS = "tv_remote"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun host(c: Context): String? = prefs(c).getString("host", null)?.takeIf { it.isNotBlank() }

    fun name(c: Context): String = prefs(c).getString("name", null)?.takeIf { it.isNotBlank() } ?: host(c) ?: "TV"

    fun save(c: Context, host: String, name: String, serverCert: X509Certificate) {
        prefs(c).edit()
            .putString("host", host)
            .putString("name", name)
            .putString("pin", Base64.encodeToString(serverCert.encoded, Base64.NO_WRAP))
            .apply()
    }

    fun pinnedCert(c: Context): X509Certificate? {
        val text = prefs(c).getString("pin", null) ?: return null
        return runCatching {
            val der = Base64.decode(text, Base64.NO_WRAP)
            CertificateFactory.getInstance("X.509").generateCertificate(der.inputStream()) as X509Certificate
        }.getOrNull()
    }

    fun paired(c: Context): Boolean = host(c) != null && pinnedCert(c) != null

    fun forget(c: Context) {
        prefs(c).edit().remove("host").remove("name").remove("pin").apply()
    }
}
