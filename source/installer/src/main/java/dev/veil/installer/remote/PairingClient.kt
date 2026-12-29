package dev.veil.installer.remote

import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.net.SocketTimeoutException
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import javax.net.ssl.SSLSocket

/**
 * One-time pairing with an Android TV on port 6467: connects with this phone's certificate, gets the
 * TV to show its 6-character code ([begin]), then proves the code was read off the screen ([submitCode]).
 * On success the TV remembers this phone and [submitCode] returns the TV's certificate to pin for the
 * control connection.
 *
 * Blocking calls: run on a background thread. Protocol: Google TV pairing protocol (polo.proto), as
 * implemented by tronikos/androidtvremote2 (Apache-2.0) and Ayaan48/universal-tv-remote (reference).
 */
class PairingClient(private val host: String, private val cert: RemoteCert) : Closeable {
    class Rejected(message: String) : Exception(message)

    private var socket: SSLSocket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null
    private var serverCert: X509Certificate? = null

    /** Connects and runs the handshake up to the point where the TV puts the code on screen. */
    fun begin(clientName: String) {
        val s = Tls.connect(host, PAIRING_PORT, cert, pinned = null, connectTimeoutMs = 6_000, readTimeoutMs = 15_000)
        socket = s
        input = s.inputStream
        output = s.outputStream
        serverCert = Tls.peerCertificate(s)

        send(Pairing.request(clientName))
        await { it.requestAck }
        send(Pairing.options())
        await { it.options }
        send(Pairing.configuration())
        await { it.configurationAck }
    }

    /**
     * Sends the proof for [code] and waits for the TV's acknowledgement. Throws [PairingSecret.BadCode]
     * before sending anything when the code is malformed or its checksum doesn't match; returns the
     * TV's certificate (to pin) when the TV accepts.
     */
    fun submitCode(code: String): X509Certificate {
        val server = serverCert ?: throw Rejected("Conexão de pareamento não iniciada")
        val clientKey = cert.certificate.publicKey as? RSAPublicKey ?: throw Rejected("Chave do celular inválida")
        val serverKey = server.publicKey as? RSAPublicKey ?: throw Rejected("Certificado da TV inesperado")
        val digest = PairingSecret.compute(clientKey, serverKey, code)
        send(Pairing.secret(digest))
        await { it.secretAck }
        return server
    }

    override fun close() {
        runCatching { socket?.close() }
        socket = null
        input = null
        output = null
        serverCert = null
    }

    private fun send(message: ByteArray) {
        val out = output ?: throw Rejected("Conexão de pareamento fechada")
        Framing.writeDelimited(out, message)
    }

    private fun await(matches: (Pairing.Incoming) -> Boolean): Pairing.Incoming {
        val stream = input ?: throw Rejected("Conexão de pareamento fechada")
        while (true) {
            val bytes = try {
                Framing.readDelimited(stream)
            } catch (e: SocketTimeoutException) {
                throw Rejected("A TV parou de responder. Confira se está ligada e tente de novo.")
            }
            if (bytes == null) throw Rejected("A TV encerrou o pareamento")
            val msg = Pairing.parse(bytes)
            when (msg.status) {
                Pairing.STATUS_OK -> Unit
                Pairing.STATUS_BAD_SECRET -> throw Rejected("Código incorreto — confira na TV")
                Pairing.STATUS_BAD_CONFIGURATION -> throw Rejected("A TV recusou a configuração do pareamento")
                else -> throw Rejected("A TV recusou o pareamento (código ${msg.status})")
            }
            if (matches(msg)) return msg
        }
    }

    companion object {
        const val PAIRING_PORT = 6467
    }
}
