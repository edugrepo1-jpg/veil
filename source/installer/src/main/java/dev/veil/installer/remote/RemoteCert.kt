package dev.veil.installer.remote

import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager

/**
 * This phone's identity with Android TV's remote service: one self-signed RSA-2048 certificate, made
 * once and kept in the app's private files (like the ADB key in [dev.veil.installer.Adb]). The TV
 * remembers it after pairing; deleting the files means pairing again.
 */
class RemoteCert(dir: File) {
    val key: PrivateKey
    val certificate: X509Certificate

    init {
        val keyFile = File(dir, "remote-key.pk8")
        val certFile = File(dir, "remote-cert.der")
        if (keyFile.exists() && certFile.exists()) {
            key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
            certificate = certFile.inputStream().use {
                CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate
            }
        } else {
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val name = X500Name("CN=Veil Remote")
            val now = System.currentTimeMillis()
            val holder = JcaX509v3CertificateBuilder(
                name,
                BigInteger(64, SecureRandom()),
                Date(now - 86_400_000L),
                Date(now + 3650L * 86_400_000L),
                name,
                pair.public,
            ).build(JcaContentSignerBuilder("SHA256withRSA").build(pair.private))
            certificate = JcaX509CertificateConverter().getCertificate(holder)
            key = pair.private
            keyFile.writeBytes(key.encoded)
            certFile.writeBytes(certificate.encoded)
        }
    }
}

/**
 * Mutual-TLS connections to the TV (ports 6467 for pairing, 6466 for control). The phone presents
 * [RemoteCert]; the TV presents a self-signed certificate, trusted on first contact while pairing
 * and pinned to that exact certificate afterwards.
 */
object Tls {
    fun connect(
        host: String,
        port: Int,
        cert: RemoteCert,
        pinned: X509Certificate?,
        connectTimeoutMs: Int = 6_000,
        readTimeoutMs: Int = 15_000,
    ): SSLSocket {
        val context = SSLContext.getInstance("TLSv1.2")
        context.init(
            arrayOf<javax.net.ssl.KeyManager>(ClientKeyManager(cert)),
            arrayOf<TrustManager>(PinningTrust(pinned)),
            SecureRandom(),
        )
        val socket = context.socketFactory.createSocket() as SSLSocket
        socket.connect(InetSocketAddress(host, port), connectTimeoutMs)
        socket.soTimeout = readTimeoutMs
        socket.startHandshake()
        return socket
    }

    fun peerCertificate(socket: SSLSocket): X509Certificate {
        val chain = socket.session.peerCertificates
        return chain.firstOrNull() as? X509Certificate ?: throw CertificateException("A TV não apresentou certificado")
    }
}

private class ClientKeyManager(private val cert: RemoteCert) : X509ExtendedKeyManager() {
    private val alias = "veil-remote"

    override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?): Array<String> = arrayOf(alias)

    override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?): String = alias

    override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? = null

    override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?): String? = null

    override fun chooseEngineClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, engine: SSLEngine?): String = alias

    override fun chooseEngineServerAlias(keyType: String?, issuers: Array<out Principal>?, engine: SSLEngine?): String? = null

    override fun getCertificateChain(alias: String?): Array<X509Certificate> = arrayOf(cert.certificate)

    override fun getPrivateKey(alias: String?): PrivateKey = cert.key
}

private class PinningTrust(private val pinned: X509Certificate?) : X509TrustManager {
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        val expected = pinned ?: return // First contact (pairing): the code shown on the TV establishes trust.
        val actual = chain?.firstOrNull() ?: throw CertificateException("A TV não apresentou certificado")
        if (!MessageDigest.isEqual(expected.encoded, actual.encoded)) {
            throw CertificateException("O certificado da TV mudou — pareie de novo")
        }
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}
