package dev.veil.installer

import dev.veil.installer.remote.readVoiceChunks
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceRecorderTest {
    @Test fun microphoneErrorEndsCaptureAndFlushesSampleTail() {
        val reads = ArrayDeque(listOf(0, 3, -6, 2))
        var calls = 0
        val chunks = mutableListOf<ByteArray>()
        readVoiceChunks(
            active = { reads.isNotEmpty() },
            read = { buffer ->
                calls++
                byteArrayOf(1, 2, 3).copyInto(buffer)
                reads.removeFirst()
            },
            onChunk = { chunks.add(it) },
        )
        assertEquals(3, calls)
        assertArrayEquals(byteArrayOf(1, 2, 3), chunks.single())
    }
}
