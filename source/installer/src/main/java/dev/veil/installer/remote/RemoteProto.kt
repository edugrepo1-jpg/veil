package dev.veil.installer.remote

import java.math.BigInteger
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey

/**
 * Android TV Remote v2 protocol messages, encoded and decoded by hand on top of [ProtoWriter] / [ProtoReader].
 *
 * Sources (protocol reference, no code copied):
 *  - Google TV pairing protocol (polo.proto / pairing messages) — Apache-2.0, AOSP external/google-tv-pairing-protocol
 *  - tronikos/androidtvremote2 (remotemessage.proto, pairing.py, remote.py) — Apache-2.0
 *  - Ayaan48/universal-tv-remote (behaviour notes for handshake, IME, voice) — reference only
 *  - Community protocol notes: github.com/Aymkdn/assistant-freebox-cloud wiki
 * Plain Kotlin: unit-tested on the PC in RemoteProtoTest.
 */

/** Android key codes for RemoteKeyInject (subset of android.view.KeyEvent / RemoteKeyCode enum). */
object Keys {
    const val HOME = 3
    const val BACK = 4
    const val DPAD_UP = 19
    const val DPAD_DOWN = 20
    const val DPAD_LEFT = 21
    const val DPAD_RIGHT = 22
    const val DPAD_CENTER = 23
    const val VOLUME_UP = 24
    const val VOLUME_DOWN = 25
    const val POWER = 26
    const val SPACE = 62
    const val ENTER = 66
    const val DEL = 67
    const val MENU = 82
    const val SEARCH = 84
    const val MEDIA_PLAY_PAUSE = 85
    const val MEDIA_STOP = 86
    const val MEDIA_NEXT = 87
    const val MEDIA_PREVIOUS = 88
    const val MEDIA_REWIND = 89
    const val MEDIA_FAST_FORWARD = 90
    const val VOLUME_MUTE = 164
    const val INFO = 165
    const val CHANNEL_UP = 166
    const val CHANNEL_DOWN = 167
    const val GUIDE = 172
    const val SETTINGS = 176
    const val TV_INPUT = 178
    const val SLEEP = 223
    const val WAKEUP = 224
}

/** RemoteDirection enum of remotemessage.proto. */
object Directions {
    const val START_LONG = 1
    const val END_LONG = 2
    const val SHORT = 3
}

/** Pairing handshake (port 6467): Google's "polo" OuterMessage framing, proto2. */
object Pairing {
    const val PROTOCOL_VERSION = 2
    const val STATUS_OK = 200
    const val STATUS_BAD_CONFIGURATION = 401
    const val STATUS_BAD_SECRET = 402
    const val ENCODING_HEXADECIMAL = 3
    const val ROLE_INPUT = 1
    const val CODE_LENGTH = 6
    const val SERVICE_NAME = "atvremote"

    private fun base(): ProtoWriter = ProtoWriter().intAlways(1, PROTOCOL_VERSION).intAlways(2, STATUS_OK)

    fun request(clientName: String): ByteArray =
        base().message(10, ProtoWriter().string(1, SERVICE_NAME).string(2, clientName)).toByteArray()

    fun options(): ByteArray {
        val encoding = ProtoWriter().intAlways(1, ENCODING_HEXADECIMAL).intAlways(2, CODE_LENGTH)
        val body = ProtoWriter().message(1, encoding).intAlways(3, ROLE_INPUT)
        return base().message(20, body).toByteArray()
    }

    fun configuration(): ByteArray {
        val encoding = ProtoWriter().intAlways(1, ENCODING_HEXADECIMAL).intAlways(2, CODE_LENGTH)
        val body = ProtoWriter().message(1, encoding, always = true).intAlways(2, ROLE_INPUT)
        return base().message(30, body).toByteArray()
    }

    fun secret(digest: ByteArray): ByteArray =
        base().message(40, ProtoWriter().bytes(1, digest)).toByteArray()

    data class Incoming(
        val protocolVersion: Int = 0,
        val status: Int = 0,
        val requestAck: Boolean = false,
        val options: Boolean = false,
        val configurationAck: Boolean = false,
        val secretAck: Boolean = false,
        val hasSecret: Boolean = false,
    )

    fun parse(bytes: ByteArray): Incoming {
        var version = 0
        var status = 0
        var requestAck = false
        var options = false
        var configurationAck = false
        var secretAck = false
        var hasSecret = false
        val r = ProtoReader(bytes)
        while (true) {
            val tag = r.nextTag()
            if (tag == 0) break
            val field = tag ushr 3
            val wire = tag and 7
            if (wire == 0) {
                when (field) {
                    1 -> version = r.readVarint().toInt()
                    2 -> status = r.readVarint().toInt()
                    else -> r.skip(wire)
                }
            } else if (wire == 2) {
                when (field) {
                    10 -> r.readSub() // pairing_request (client -> TV only; ignored if echoed)
                    11 -> { r.readSub(); requestAck = true }
                    20 -> { r.readSub(); options = true }
                    31 -> { r.readSub(); configurationAck = true }
                    40 -> { r.readSub(); hasSecret = true }
                    41 -> { r.readSub(); secretAck = true }
                    else -> r.skip(wire)
                }
            } else {
                r.skip(wire)
            }
        }
        return Incoming(version, status, requestAck, options, configurationAck, secretAck, hasSecret)
    }
}

/**
 * The proof the TV checks when the person types the 6-character hex code shown on screen:
 * SHA-256(client modulus || client exponent || server modulus || server exponent || code[2..6] bytes),
 * and its first byte must equal the code's first byte. Same as the official pairing protocol.
 */
object PairingSecret {
    class BadCode(message: String) : Exception(message)

    fun valid(code: String): Boolean = parse(code) != null

    fun compute(client: RSAPublicKey, server: RSAPublicKey, code: String): ByteArray {
        val raw = parse(code) ?: throw BadCode(if (formatProblem(code)) "O código tem 6 caracteres (0-9, A-F)" else "Código incorreto — confira na TV")
        val digest = MessageDigest.getInstance("SHA-256").apply {
            update(unsigned(client.modulus))
            update(unsigned(client.publicExponent))
            update(unsigned(server.modulus))
            update(unsigned(server.publicExponent))
            update(raw.copyOfRange(1, 3))
        }.digest()
        if (digest[0] != raw[0]) throw BadCode("Código incorreto — confira na TV")
        return digest
    }

    private fun formatProblem(code: String): Boolean {
        val c = code.trim()
        return c.length != 6 || c.any { Character.digit(it, 16) < 0 }
    }

    /** The 3 bytes of the 6-character hex code, or null when it isn't 6 hex digits. */
    private fun parse(code: String): ByteArray? {
        val c = code.trim()
        if (c.length != 6) return null
        val out = ByteArray(3)
        for (i in 0 until 3) {
            val hi = Character.digit(c[i * 2], 16)
            val lo = Character.digit(c[i * 2 + 1], 16)
            if (hi < 0 || lo < 0) return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    /** BigInteger.toByteArray() adds a leading zero sign byte; the protocol hashes the bare magnitude. */
    private fun unsigned(v: BigInteger): ByteArray {
        val raw = v.toByteArray()
        return if (raw.size > 1 && raw[0] == 0.toByte()) raw.copyOfRange(1, raw.size) else raw
    }
}

/** Messages on the control connection (port 6466): RemoteMessage, proto3. */
object RemoteMsg {
    /**
     * What this phone supports, sent in RemoteConfigure / RemoteSetActive:
     * PING(1) | KEY(2) | IME(4) | VOICE(8) | POWER(32) | VOLUME(64) | APP_LINK(512) = 623.
     * (tronikos/androidtvremote2 sends the same mask with PING; Ayaan48's app sends 622 without PING.)
     */
    const val FEATURES = 1 or 2 or 4 or 8 or 32 or 64 or 512

    /** Smallest chunk the TV accepts; shorter recordings are zero-padded up to this. */
    const val MIN_VOICE_CHUNK = 8 * 1024

    /** Largest samples payload per RemoteVoicePayload message. */
    const val MAX_VOICE_CHUNK = 20 * 1024

    fun configure(code: Int, deviceInfo: DeviceInfo): ByteArray {
        val info = ProtoWriter()
            .string(1, deviceInfo.model)
            .string(2, deviceInfo.vendor)
            .intAlways(3, 1)
            .string(4, "1")
            .string(5, deviceInfo.packageName)
            .string(6, deviceInfo.appVersion)
        val body = ProtoWriter().intAlways(1, code).message(2, info, always = true)
        return ProtoWriter().message(1, body).toByteArray()
    }

    fun setActive(code: Int): ByteArray = ProtoWriter().message(2, ProtoWriter().intAlways(1, code)).toByteArray()

    fun pingResponse(val1: Int): ByteArray = ProtoWriter().message(9, ProtoWriter().intAlways(1, val1)).toByteArray()

    fun key(code: Int, direction: Int = Directions.SHORT): ByteArray =
        ProtoWriter().message(10, ProtoWriter().intAlways(1, code).intAlways(2, direction)).toByteArray()

    /**
     * Types [text] into the text field focused on the TV, replacing what's there. The edit has to carry
     * the counters the TV last sent (ime_counter / field_counter), or the TV ignores it.
     */
    fun imeBatchEdit(imeCounter: Int, fieldCounter: Int, text: String): ByteArray {
        val field = ProtoWriter().intAlways(1, text.length).intAlways(2, text.length).string(3, text)
        val edit = ProtoWriter().intAlways(1, 1).message(2, field, always = true)
        val batch = ProtoWriter().intAlways(1, imeCounter).intAlways(2, fieldCounter).message(3, edit)
        return ProtoWriter().message(21, batch).toByteArray()
    }

    fun voiceBegin(sessionId: Int): ByteArray =
        ProtoWriter().message(30, ProtoWriter().intAlways(1, sessionId)).toByteArray()

    fun voicePayload(sessionId: Int, samples: ByteArray): ByteArray =
        ProtoWriter().message(31, ProtoWriter().intAlways(1, sessionId).bytes(2, samples)).toByteArray()

    fun voiceEnd(sessionId: Int): ByteArray =
        ProtoWriter().message(32, ProtoWriter().intAlways(1, sessionId)).toByteArray()

    fun appLink(url: String): ByteArray = ProtoWriter().message(90, ProtoWriter().string(1, url)).toByteArray()

    /** Everything the TV can tell us, decoded. */
    sealed interface Incoming {
        data class Error(val value: Boolean) : Incoming
        data class Ping(val val1: Int) : Incoming
        data class Volume(val level: Int, val max: Int, val muted: Boolean) : Incoming
        data class ImeKeyInject(val imeCounter: Int, val fieldCounter: Int, val text: String, val label: String) : Incoming
        data class ImeBatchEdit(val imeCounter: Int, val fieldCounter: Int) : Incoming
        data class ImeShow(val counterField: Int, val text: String, val label: String) : Incoming
        data class VoiceBegin(val sessionId: Int) : Incoming
        data class VoiceEnd(val sessionId: Int) : Incoming
        data class Start(val started: Boolean) : Incoming
        object Configure : Incoming
        object SetActive : Incoming
    }

    data class DeviceInfo(val model: String, val vendor: String, val packageName: String, val appVersion: String)

    private class FieldStatus(val counter: Int, val value: String, val label: String)

    private fun parseFieldStatus(r: ProtoReader): FieldStatus {
        var counter = 0
        var value = ""
        var label = ""
        while (true) {
            val tag = r.nextTag()
            if (tag == 0) break
            val field = tag ushr 3
            val wire = tag and 7
            when {
                field == 1 && wire == 0 -> counter = r.readVarint().toInt()
                field == 2 && wire == 2 -> value = r.readString()
                field == 6 && wire == 2 -> label = r.readString()
                else -> r.skip(wire)
            }
        }
        return FieldStatus(counter, value, label)
    }

    /** Decodes one RemoteMessage into the events this app cares about (unknown fields are skipped). */
    fun parse(bytes: ByteArray): List<Incoming> {
        val out = ArrayList<Incoming>(1)
        val r = ProtoReader(bytes)
        while (true) {
            val tag = r.nextTag()
            if (tag == 0) break
            val field = tag ushr 3
            val wire = tag and 7
            if (wire != 2) {
                r.skip(wire)
                continue
            }
            when (field) {
                1 -> { r.readSub(); out += Incoming.Configure }
                2 -> { r.readSub(); out += Incoming.SetActive }
                3 -> out += parseError(r.readSub())
                8 -> out += parsePing(r.readSub())
                20 -> parseImeKeyInject(r.readSub(), out)
                21 -> parseImeBatch(r.readSub(), out)
                22 -> parseImeShow(r.readSub(), out)
                30 -> parseVoiceBegin(r.readSub(), out)
                32 -> parseVoiceEnd(r.readSub(), out)
                40 -> out += parseStart(r.readSub())
                50 -> out += parseVolume(r.readSub())
                else -> r.skip(wire)
            }
        }
        return out
    }

    private fun parseError(r: ProtoReader): Incoming.Error {
        var value = false
        while (true) {
            val tag = r.nextTag()
            if (tag == 0) break
            val field = tag ushr 3
            val wire = tag and 7
            if (field == 1 && wire == 0) value = r.readVarint() != 0L else r.skip(wire)
        }
        return Incoming.Error(value)
    }

    private fun parsePing(r: ProtoReader): Incoming.Ping {
        var val1 = 0
        while (true) {
            val tag = r.nextTag()
            if (tag == 0) break
            val field = tag ushr 3
            val wire = tag and 7
            if (field == 1 && wire == 0) val1 = r.readVarint().toInt() else r.skip(wire)
        }
        return Incoming.Ping(val1)
    }

    private fun parseImeKeyInject(r: ProtoReader, out: MutableList<Incoming>) {
        var imeCounter = 0
        var fieldCounter = 0
        var text = ""
        var label = ""
        while (true) {
            val tag = r.nextTag()
            if (tag == 0) break
            val field = tag ushr 3
            val wire = tag and 7
            if (wire == 2 && field == 1) {
                // RemoteAppInfo: counter = 1
                val app = r.readSub()
                while (true) {
                    val t = app.nextTag()
                    if (t == 0) break
                    val f = t ushr 3
                    val w = t and 7
                    if (f == 1 && w == 0) imeCounter = app.readVarint().toInt() else app.skip(w)
                }
            } else if (wire == 2 && field == 2) {
                val st = parseFieldStatus(r.readSub())
                fieldCounter = st.counter
                text = st.value
                label = st.label
            } else {
                r.skip(wire)
            }
        }
        out += Incoming.ImeKeyInject(imeCounter, fieldCounter, text, label)
    }

    private fun parseImeBatch(r: ProtoReader, out: MutableList<Incoming>) {
        var imeCounter = 0
        var fieldCounter = 0
        while (true) {
            val tag = r.nextTag()
            if (tag == 0) break
            val field = tag ushr 3
            val wire = tag and 7
            when {
                field == 1 && wire == 0 -> imeCounter = r.readVarint().toInt()
                field == 2 && wire == 0 -> fieldCounter = r.readVarint().toInt()
                else -> r.skip(wire)
            }
        }
        out += Incoming.ImeBatchEdit(imeCounter, fieldCounter)
    }

    private fun parseImeShow(r: ProtoReader, out: MutableList<Incoming>) {
        var counter = 0
        var text = ""
        var label = ""
        while (true) {
            val tag = r.nextTag()
            if (tag == 0) break
            val field = tag ushr 3
            val wire = tag and 7
            if (field == 2 && wire == 2) {
                val st = parseFieldStatus(r.readSub())
                counter = st.counter
                text = st.value
                label = st.label
            } else {
                r.skip(wire)
            }
        }
        out += Incoming.ImeShow(counter, text, label)
    }

    private fun parseVoiceBegin(r: ProtoReader, out: MutableList<Incoming>) {
        var sessionId = 0
        while (true) {
            val tag = r.nextTag()
            if (tag == 0) break
            val field = tag ushr 3
            val wire = tag and 7
            if (field == 1 && wire == 0) sessionId = r.readVarint().toInt() else r.skip(wire)
        }
        out += Incoming.VoiceBegin(sessionId)
    }

    private fun parseVoiceEnd(r: ProtoReader, out: MutableList<Incoming>) {
        var sessionId = 0
        while (true) {
            val tag = r.nextTag()
            if (tag == 0) break
            val field = tag ushr 3
            val wire = tag and 7
            if (field == 1 && wire == 0) sessionId = r.readVarint().toInt() else r.skip(wire)
        }
        out += Incoming.VoiceEnd(sessionId)
    }

    private fun parseStart(r: ProtoReader): Incoming.Start {
        var started = false
        while (true) {
            val tag = r.nextTag()
            if (tag == 0) break
            val field = tag ushr 3
            val wire = tag and 7
            if (field == 1 && wire == 0) started = r.readVarint() != 0L else r.skip(wire)
        }
        return Incoming.Start(started)
    }

    private fun parseVolume(r: ProtoReader): Incoming.Volume {
        var level = 0
        var max = 0
        var muted = false
        while (true) {
            val tag = r.nextTag()
            if (tag == 0) break
            val field = tag ushr 3
            val wire = tag and 7
            when {
                field == 6 && wire == 0 -> max = r.readVarint().toInt()
                field == 7 && wire == 0 -> level = r.readVarint().toInt()
                field == 8 && wire == 0 -> muted = r.readVarint() != 0L
                else -> r.skip(wire)
            }
        }
        return Incoming.Volume(level, max, muted)
    }
}
