package dev.veil.installer

import dev.veil.installer.remote.Directions
import dev.veil.installer.remote.Framing
import dev.veil.installer.remote.Keys
import dev.veil.installer.remote.Pairing
import dev.veil.installer.remote.PairingSecret
import dev.veil.installer.remote.ProtoReader
import dev.veil.installer.remote.ProtoWriter
import dev.veil.installer.remote.RemoteMsg
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey

/** PC tests for the hand-written Android TV Remote v2 protobuf messages and pairing proof. */
class RemoteProtoTest {

    // ---- tiny protobuf inspection helpers for the tests ----

    private fun lenField(bytes: ByteArray, number: Int): ByteArray? {
        val r = ProtoReader(bytes)
        while (true) {
            val tag = r.nextTag()
            if (tag == 0) return null
            val f = tag ushr 3
            val w = tag and 7
            if (f == number && w == 2) return r.readBytes()
            r.skip(w)
        }
    }

    private fun varintField(bytes: ByteArray, number: Int): Long? {
        val r = ProtoReader(bytes)
        while (true) {
            val tag = r.nextTag()
            if (tag == 0) return null
            val f = tag ushr 3
            val w = tag and 7
            if (f == number && w == 0) return r.readVarint()
            r.skip(w)
        }
    }

    // ---- wire format ----

    @Test fun varintAndTagEncoding() {
        val w = ProtoWriter().tag(1, 0).varint(1)
        assertArrayEquals(byteArrayOf(0x08, 0x01), w.toByteArray())
        // 300 encodes as two bytes (0xAC 0x02)
        assertArrayEquals(byteArrayOf(0xAC.toByte(), 0x02), ProtoWriter().varint(300).toByteArray())
        // field 10, length-delimited => key (10 << 3) | 2 = 82 = 0x52
        val m = ProtoWriter().message(10, ProtoWriter().string(1, "hi"))
        assertArrayEquals(byteArrayOf(0x52, 0x04, 0x0A, 0x02, 'h'.code.toByte(), 'i'.code.toByte()), m.toByteArray())
    }

    @Test fun framingRoundTripAndEof() {
        val out = ByteArrayOutputStream()
        val first = ByteArray(300) { (it and 0xFF).toByte() }
        val second = "second".toByteArray()
        Framing.writeDelimited(out, first)
        Framing.writeDelimited(out, second)
        val input = ByteArrayInputStream(out.toByteArray())
        assertArrayEquals(first, Framing.readDelimited(input))
        assertArrayEquals(second, Framing.readDelimited(input))
        assertNull(Framing.readDelimited(input))
    }

    // ---- pairing (polo OuterMessage) ----

    @Test fun pairingMessagesParseBack() {
        val req = Pairing.request("Veil Remote")
        assertEquals(2L, varintField(req, 1))
        assertEquals(200L, varintField(req, 2))
        val inner = lenField(req, 10)
        assertNotNull(inner)
        assertEquals("atvremote", lenField(inner!!, 1)?.let { String(it) })
        assertEquals("Veil Remote", lenField(inner, 2)?.let { String(it) })

        val opt = Pairing.options()
        val optBody = lenField(opt, 20)!!
        val enc = lenField(optBody, 1)!!
        assertEquals(3L, varintField(enc, 1)) // HEXADECIMAL
        assertEquals(6L, varintField(enc, 2)) // symbol length
        assertEquals(1L, varintField(optBody, 3)) // ROLE_INPUT

        val cfg = Pairing.configuration()
        val cfgBody = lenField(cfg, 30)!!
        val cfgEnc = lenField(cfgBody, 1)!!
        assertEquals(3L, varintField(cfgEnc, 1))
        assertEquals(6L, varintField(cfgEnc, 2))
        assertEquals(1L, varintField(cfgBody, 2))

        val digest = ByteArray(32) { it.toByte() }
        val sec = Pairing.secret(digest)
        val secBody = lenField(sec, 40)!!
        assertArrayEquals(digest, lenField(secBody, 1))
    }

    @Test fun pairingIncomingFlags() {
        // pairing_request_ack is field 11 (field 10 is the client's pairing_request).
        val ack = Pairing.parse(ProtoWriter().intAlways(1, 2).intAlways(2, 200).message(11, ProtoWriter().string(1, "Mi Box S")).toByteArray())
        assertEquals(2, ack.protocolVersion)
        assertEquals(200, ack.status)
        assertTrue(ack.requestAck)
        assertTrue(!ack.options && !ack.configurationAck && !ack.secretAck)

        val incoming = ProtoWriter().intAlways(1, 2).intAlways(2, 200)
            .message(20, ProtoWriter().intAlways(3, 1))
            .message(31, ProtoWriter())
            .toByteArray()
        val parsed = Pairing.parse(incoming)
        assertEquals(200, parsed.status)
        assertTrue(parsed.options)
        assertTrue(parsed.configurationAck)
        assertTrue(!parsed.requestAck && !parsed.secretAck)

        val secretAck = Pairing.parse(
            ProtoWriter().intAlways(1, 2).intAlways(2, 200).message(41, ProtoWriter().bytes(1, ByteArray(32))).toByteArray(),
        )
        assertTrue(secretAck.secretAck)
        assertTrue(!secretAck.requestAck && !secretAck.options && !secretAck.configurationAck)

        val bad = Pairing.parse(ProtoWriter().intAlways(1, 2).intAlways(2, 402).toByteArray())
        assertEquals(402, bad.status)
    }

    // ---- pairing proof ----

    private fun unsigned(v: BigInteger): ByteArray {
        val raw = v.toByteArray()
        return if (raw.size > 1 && raw[0] == 0.toByte()) raw.copyOfRange(1, raw.size) else raw
    }

    @Test fun pairingSecretMatchesIndependentDigest() {
        val gen = KeyPairGenerator.getInstance("RSA").apply { initialize(1024) }
        val client = gen.generateKeyPair().public as RSAPublicKey
        val server = gen.generateKeyPair().public as RSAPublicKey
        val nonce = byteArrayOf(0x12, 0x34)
        val digest = MessageDigest.getInstance("SHA-256").apply {
            update(unsigned(client.modulus))
            update(unsigned(client.publicExponent))
            update(unsigned(server.modulus))
            update(unsigned(server.publicExponent))
            update(nonce)
        }.digest()
        val code = String.format("%02X%02X%02X", digest[0].toInt() and 0xFF, nonce[0].toInt() and 0xFF, nonce[1].toInt() and 0xFF)
        assertArrayEquals(digest, PairingSecret.compute(client, server, code))
        assertTrue(PairingSecret.valid(code))
        // Lower case is accepted too.
        assertArrayEquals(digest, PairingSecret.compute(client, server, code.lowercase()))
    }

    @Test fun pairingSecretRejectsWrongOrMalformedCodes() {
        val gen = KeyPairGenerator.getInstance("RSA").apply { initialize(1024) }
        val client = gen.generateKeyPair().public as RSAPublicKey
        val server = gen.generateKeyPair().public as RSAPublicKey
        val nonce = byteArrayOf(0x56, 0x78)
        val digest = MessageDigest.getInstance("SHA-256").apply {
            update(unsigned(client.modulus))
            update(unsigned(client.publicExponent))
            update(unsigned(server.modulus))
            update(unsigned(server.publicExponent))
            update(nonce)
        }.digest()
        val code = String.format("%02X%02X%02X", digest[0].toInt() and 0xFF, nonce[0].toInt() and 0xFF, nonce[1].toInt() and 0xFF)
        // Changing the checksum character always fails the first-byte check.
        val flipped = (if (code[0] == '0') '1' else '0') + code.substring(1)
        for (bad in listOf(flipped, "12345", "GGGGGG", "")) {
            try {
                PairingSecret.compute(client, server, bad)
                fail("expected BadCode for '$bad'")
            } catch (expected: PairingSecret.BadCode) {
                // expected
            }
        }
    }

    // ---- remote messages ----

    @Test fun configureAndHandshakeMessages() {
        val cfg = RemoteMsg.configure(RemoteMsg.FEATURES, RemoteMsg.DeviceInfo("Veil Remote", "Veil", "dev.veil.installer", "1.2.0"))
        val body = lenField(cfg, 1)!!
        assertEquals(RemoteMsg.FEATURES.toLong(), varintField(body, 1))
        val info = lenField(body, 2)!!
        assertEquals("Veil Remote", lenField(info, 1)?.let { String(it) })
        assertEquals("Veil", lenField(info, 2)?.let { String(it) })
        assertEquals(1L, varintField(info, 3))
        assertEquals("1", lenField(info, 4)?.let { String(it) })
        assertEquals("dev.veil.installer", lenField(info, 5)?.let { String(it) })
        assertEquals("1.2.0", lenField(info, 6)?.let { String(it) })

        val active = RemoteMsg.setActive(RemoteMsg.FEATURES)
        assertEquals(RemoteMsg.FEATURES.toLong(), varintField(lenField(active, 2)!!, 1))
        assertEquals(623, RemoteMsg.FEATURES)

        val pong = RemoteMsg.pingResponse(42)
        assertEquals(42L, varintField(lenField(pong, 9)!!, 1))
    }

    @Test fun keyInjectAndAppLink() {
        val key = RemoteMsg.key(Keys.DPAD_CENTER)
        val inner = lenField(key, 10)!!
        assertEquals(23L, varintField(inner, 1))
        assertEquals(Directions.SHORT.toLong(), varintField(inner, 2))

        val link = RemoteMsg.appLink("https://www.youtube.com/tv")
        assertEquals("https://www.youtube.com/tv", lenField(lenField(link, 90)!!, 1)?.let { String(it) })
    }

    @Test fun imeBatchEditShape() {
        val msg = RemoteMsg.imeBatchEdit(imeCounter = 5, fieldCounter = 9, text = "hello")
        val batch = lenField(msg, 21)!!
        assertEquals(5L, varintField(batch, 1))
        assertEquals(9L, varintField(batch, 2))
        val edit = lenField(batch, 3)!!
        assertEquals(1L, varintField(edit, 1)) // insert
        val obj = lenField(edit, 2)!!
        assertEquals(5L, varintField(obj, 1)) // start = text length
        assertEquals(5L, varintField(obj, 2)) // end = text length
        assertEquals("hello", lenField(obj, 3)?.let { String(it) })
    }

    @Test fun voiceMessagesShape() {
        val begin = RemoteMsg.voiceBegin(77)
        assertEquals(77L, varintField(lenField(begin, 30)!!, 1))
        val samples = ByteArray(16) { (it * 3).toByte() }
        val payload = RemoteMsg.voicePayload(77, samples)
        val inner = lenField(payload, 31)!!
        assertEquals(77L, varintField(inner, 1))
        assertArrayEquals(samples, lenField(inner, 2))
        val end = RemoteMsg.voiceEnd(77)
        assertEquals(77L, varintField(lenField(end, 32)!!, 1))
    }

    @Test fun parsesIncomingRemoteEvents() {
        // The TV's remote_configure (field 1) and remote_set_active (field 2).
        val cfg = ProtoWriter().message(1, ProtoWriter().intAlways(1, 1919)).toByteArray()
        val events = RemoteMsg.parse(cfg)
        assertEquals(1, events.size)
        assertTrue(events[0] is RemoteMsg.Incoming.Configure)
        assertTrue(RemoteMsg.parse(ProtoWriter().message(2, ProtoWriter().intAlways(1, 622)).toByteArray()).single() is RemoteMsg.Incoming.SetActive)

        // Ping request (field 8): val1 = 42, val2 = 7.
        val ping = RemoteMsg.parse(ProtoWriter().message(8, ProtoWriter().intAlways(1, 42).intAlways(2, 7)).toByteArray())
        assertEquals(RemoteMsg.Incoming.Ping(42), ping.single())

        // Volume (field 50): max = 100, level = 30, muted = true.
        val vol = RemoteMsg.parse(
            ProtoWriter().message(50, ProtoWriter().intAlways(6, 100).intAlways(7, 30).intAlways(8, 1)).toByteArray(),
        ).single() as RemoteMsg.Incoming.Volume
        assertEquals(100, vol.max)
        assertEquals(30, vol.level)
        assertTrue(vol.muted)

        // IME key inject (field 20): app_info.counter = 5, text_field_status{counter 9, value "hi", label "Search"}.
        val appInfo = ProtoWriter().intAlways(1, 5).string(12, "com.google.android.youtube.tv")
        val status = ProtoWriter().intAlways(1, 9).string(2, "hi").intAlways(3, 1).intAlways(4, 2).string(6, "Search")
        val inject = ProtoWriter().message(20, ProtoWriter().message(1, appInfo).message(2, status)).toByteArray()
        val keyInject = RemoteMsg.parse(inject).single() as RemoteMsg.Incoming.ImeKeyInject
        assertEquals(5, keyInject.imeCounter)
        assertEquals(9, keyInject.fieldCounter)
        assertEquals("hi", keyInject.text)
        assertEquals("Search", keyInject.label)

        // IME batch edit (field 21) as a fallback source of counters.
        val batch = RemoteMsg.parse(ProtoWriter().message(21, ProtoWriter().intAlways(1, 11).intAlways(2, 12)).toByteArray())
        assertEquals(RemoteMsg.Incoming.ImeBatchEdit(11, 12), batch.single())

        // IME show request (field 22): remote_text_field_status = field 2.
        val showStatus = ProtoWriter().intAlways(1, 3).string(2, "abc").string(6, "Buscar")
        val show = ProtoWriter().message(22, ProtoWriter().string(1, "ignored").message(2, showStatus)).toByteArray()
        val imeShow = RemoteMsg.parse(show).single() as RemoteMsg.Incoming.ImeShow
        assertEquals(3, imeShow.counterField)
        assertEquals("abc", imeShow.text)
        assertEquals("Buscar", imeShow.label)

        // Voice begin (field 30): session id 77, package name ignored.
        val vb = ProtoWriter().message(30, ProtoWriter().intAlways(1, 77).string(2, "com.google.android.katniss")).toByteArray()
        assertEquals(RemoteMsg.Incoming.VoiceBegin(77), RemoteMsg.parse(vb).single())

        // remote_start (field 40): started = true.
        val start = ProtoWriter().message(40, ProtoWriter().intAlways(1, 1)).toByteArray()
        assertEquals(RemoteMsg.Incoming.Start(true), RemoteMsg.parse(start).single())

        // Unknown fields (e.g. remote_key_inject field 10, remote_error field 3) don't break parsing.
        val keyInjectIn = ProtoWriter().message(10, ProtoWriter().intAlways(1, 3).intAlways(2, 3)).toByteArray()
        assertTrue(RemoteMsg.parse(keyInjectIn).isEmpty())
        val err = ProtoWriter().message(3, ProtoWriter().intAlways(1, 1).message(2, ProtoWriter().intAlways(10, 3))).toByteArray()
        assertEquals(RemoteMsg.Incoming.Error(true), RemoteMsg.parse(err).single())
    }
}
