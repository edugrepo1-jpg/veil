package dev.veil.installer

import dev.veil.installer.remote.readVoiceChunks
import dev.veil.installer.remote.normalizedPcmLevel
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceRecorderTest {
    @Test fun microphoneLevelTreatsQuietAndSignedSamplesCorrectly() {
        assertEquals(0f, normalizedPcmLevel(byteArrayOf(0, 0, 0, 0), 4), 0.001f)
        assertEquals(0.125f, normalizedPcmLevel(byteArrayOf(0, 4, 0, -4), 4), 0.001f)
        assertEquals(1f, normalizedPcmLevel(byteArrayOf(0, -128, -1, 127), 4), 0.001f)
    }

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
