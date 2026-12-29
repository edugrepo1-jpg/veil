package dev.veil.installer.remote

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Minimal protobuf (proto2 / proto3) wire-format writer and reader: only the features the Android TV
 * Remote v2 protocol uses (varint, length-delimited and skipping fixed-width fields).
 *
 * Written by hand so the phone app carries no protobuf runtime or generated code; the message shapes
 * follow the public Google TV pairing protocol (Apache-2.0) and tronikos/androidtvremote2's
 * remotemessage.proto / polo.proto (Apache-2.0). Plain JVM, so it is unit-tested on the PC.
 */
class ProtoWriter {
    private val out = ByteArrayOutputStream(64)

    fun varint(value: Long): ProtoWriter {
        var v = value
        while (true) {
            if ((v and 0x7FL.inv()) == 0L) {
                out.write(v.toInt())
                return this
            }
            out.write(((v and 0x7FL) or 0x80L).toInt())
            v = v ushr 7
        }
    }

    fun tag(field: Int, wire: Int): ProtoWriter = varint(((field shl 3) or wire).toLong())

    /** int32 / int64 / enum / bool; like proto3, the default value 0 is left out. */
    fun int(field: Int, value: Int): ProtoWriter = if (value == 0) this else intAlways(field, value)

    /** Always writes the field, even when 0 (required fields, proto2 semantics). */
    fun intAlways(field: Int, value: Int): ProtoWriter = tag(field, 0).varint(value.toLong())

    fun bool(field: Int, value: Boolean): ProtoWriter = if (!value) this else tag(field, 0).varint(1)

    fun string(field: Int, value: String): ProtoWriter = if (value.isEmpty()) this else bytes(field, value.toByteArray(Charsets.UTF_8))

    fun bytes(field: Int, value: ByteArray): ProtoWriter {
        tag(field, 2)
        varint(value.size.toLong())
        out.write(value, 0, value.size)
        return this
    }

    /** Writes an embedded message. [always] keeps empty messages too (an empty message is still "present"). */
    fun message(field: Int, body: ProtoWriter, always: Boolean = true): ProtoWriter {
        val b = body.toByteArray()
        if (!always && b.isEmpty()) return this
        tag(field, 2)
        varint(b.size.toLong())
        out.write(b, 0, b.size)
        return this
    }

    fun toByteArray(): ByteArray = out.toByteArray()
}

/** Reads one protobuf message (or embedded message) from a byte array. */
class ProtoReader(private val buf: ByteArray, private var pos: Int = 0, private val end: Int = buf.size) {
    fun hasMore(): Boolean = pos < end

    /** Next tag, or 0 when the message is finished. Field = tag ushr 3, wire type = tag and 7. */
    fun nextTag(): Int {
        if (!hasMore()) return 0
        val t = readVarint()
        if (t < 0 || t > Int.MAX_VALUE) throw IOException("protobuf: tag inválido")
        return t.toInt()
    }

    fun readVarint(): Long {
        var result = 0L
        var shift = 0
        while (shift < 64) {
            if (pos >= end) throw IOException("protobuf: varint cortado")
            val b = buf[pos++].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return result
            shift += 7
        }
        throw IOException("protobuf: varint inválido")
    }

    fun readBytes(): ByteArray {
        val len = readVarint()
        if (len < 0 || len > (end - pos)) throw IOException("protobuf: campo longo demais")
        val n = len.toInt()
        val copy = buf.copyOfRange(pos, pos + n)
        pos += n
        return copy
    }

    fun readString(): String = String(readBytes(), Charsets.UTF_8)

    fun readSub(): ProtoReader {
        val len = readVarint()
        if (len < 0 || len > (end - pos)) throw IOException("protobuf: mensagem longa demais")
        val n = len.toInt()
        val sub = ProtoReader(buf, pos, pos + n)
        pos += n
        return sub
    }

    /** Skips a field this app doesn't know about, so newer TV firmwares don't break us. */
    fun skip(wire: Int) {
        when (wire) {
            0 -> readVarint()
            1 -> skipBytes(8)
            2 -> {
                val len = readVarint()
                if (len < 0 || len > (end - pos)) throw IOException("protobuf: campo longo demais")
                pos += len.toInt()
            }
            5 -> skipBytes(4)
            else -> throw IOException("protobuf: tipo de campo $wire não suportado")
        }
    }

    private fun skipBytes(n: Int) {
        if (end - pos < n) throw IOException("protobuf: fim inesperado")
        pos += n
    }
}

/**
 * Messages on the Remote v2 sockets are a varint length followed by the protobuf bytes (the same
 * "delimited" framing protobuf's parseDelimitedFrom / writeDelimitedTo use).
 */
object Framing {
    /** Larger than any real message (voice chunks are <= 20 KB); guards against a broken stream. */
    const val MAX_FRAME = 1 shl 20

    fun writeDelimited(out: OutputStream, message: ByteArray) {
        out.write(lengthVarint(message.size))
        out.write(message, 0, message.size)
        out.flush()
    }

    /** Reads one message; null when the stream ended cleanly between messages. */
    fun readDelimited(input: InputStream): ByteArray? {
        var len = 0L
        var shift = 0
        while (true) {
            val b = input.read()
            if (b < 0) {
                if (shift == 0) return null
                throw IOException("A TV fechou a conexão no meio de uma mensagem")
            }
            len = len or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) break
            shift += 7
            if (shift > 35) throw IOException("Mensagem inválida da TV")
        }
        if (len < 0 || len > MAX_FRAME) throw IOException("Mensagem grande demais da TV ($len bytes)")
        val out = ByteArray(len.toInt())
        var got = 0
        while (got < out.size) {
            val n = input.read(out, got, out.size - got)
            if (n < 0) throw IOException("A TV fechou a conexão no meio de uma mensagem")
            got += n
        }
        return out
    }

    fun lengthVarint(size: Int): ByteArray {
        val out = ByteArrayOutputStream(5)
        var v = size.toLong()
        while (true) {
            if ((v and 0x7FL.inv()) == 0L) {
                out.write(v.toInt())
                return out.toByteArray()
            }
            out.write(((v and 0x7FL) or 0x80L).toInt())
            v = v ushr 7
        }
    }
}
