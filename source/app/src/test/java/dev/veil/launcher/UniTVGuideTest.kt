package dev.veil.launcher

import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UniTVGuideTest {
    @Test fun usesTheGuideEndTimeAndOnlyTheAdjacentNextProgramme() {
        val now = ZonedDateTime.parse("2026-12-31T01:22:00-03:00[America/Recife]")
        val current = parseUniTvProgramme("Jornal", "00:45-01:35", now)!!
        val next = parseUniTvProgramme("Novela", "01:35-02:15", now)!!
        val later = parseUniTvProgramme("Mais tarde", "03:00-04:00", now)!!
        val point = now.toInstant().toEpochMilli()
        assertEquals(UniTvGuideEntry(current, next), uniTvGuideEntry(listOf(current, later, next), point))
        assertEquals(UniTvGuideEntry(current, null), uniTvGuideEntry(listOf(current, later), point))
        assertEquals("Jornal · até 1h35", guideCurrentLine(UniTvNow("Jornal", current.endsAt), now.zone))
        assertEquals(UniTvGuideEntry(next, null), uniTvGuideEntry(listOf(current, next), current.endsAt))
    }

    @Test fun midnightAndMissingSchedules() {
        val now = ZonedDateTime.parse("2026-12-31T00:10:00-03:00[America/Recife]")
        val current = parseUniTvProgramme("Filme", "23:30–00:55", now)!!
        assertEquals(UniTvGuideEntry(current, null), uniTvGuideEntry(listOf(current), now.toInstant().toEpochMilli()))
        assertNull(parseUniTvProgramme("Sem dados", "00:55", now))
        assertNull(parseUniTvProgramme("Inválido", "28:99-00:55", now))
    }

    @Test fun selectedEpisodeNeedsConsistentNumbersAroundItsPlaybackMarker() {
        assertEquals(1 to 11, readUniTvEpisode("S1\u00a0-\u00a0E11"))
        assertNull(readUniTvEpisode("Episódio desconhecido"))
        assertEquals(11, episodeAtMarker(1755, listOf(9 to 1435, 10 to 1595)))
        assertNull(episodeAtMarker(1755, listOf(9 to 1435, 10 to 1595, 11 to 1700)))
    }
}
