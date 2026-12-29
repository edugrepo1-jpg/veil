package dev.veil.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NetflixHistoryTest {
    @Test
    fun detectsSemicolonExportAfterLeadingEmptyLines() {
        val csv = "\uFEFF\r\n\r\nTítulo;Data\r\nCidade Invisível;25/12/2025"
        assertEquals("Cidade Invisível", NetflixHistory.parse(csv)?.single()?.title)
    }

    @Test
    fun ignoresSeparatorsInsideQuotedHeaderFields() {
        val csv = "Title,Date,\"Extra;\nInformation\"\r\nDark,12/25/2025,\"Profile; TV\""
        assertEquals("Dark", NetflixHistory.parse(csv)?.single()?.title)
    }


    @Test fun portugueseCsvKeepsTheLatestEpisodeAndQuotedTitles() {
        val csv = "\uFEFF\"Título\";\"Data\"\r\n" +
            "\"Uma Série: Temporada 2: O \"\"novo\"\" começo\";\"18/12/26\"\r\n" +
            "\"Filme, parte 2\";\"01/12/26\"\r\n" +
            "\"Uma Série: Temporada 1: Final\";\"17/12/26\""
        val rows = NetflixHistory.parse(csv)!!
        assertEquals(listOf("Uma Série", "Filme, parte 2"), rows.map { it.title })
        assertEquals(2, rows.first().season)
        assertEquals("O \"novo\" começo", rows.first().episodeTitle)
        assertEquals(0f, rows.first().progress)
    }

    @Test fun englishCsvUsesMonthFirstAndPreservesMovieSubtitles() {
        val csv = "Title,Date\nA Movie: The Sequel,12/2/26\nAnother Movie,1/10/26"
        assertEquals("A Movie: The Sequel", NetflixHistory.parse(csv)!!.first().title)
    }

    @Test fun rejectsOtherFilesAndTruncatedQuotedRows() {
        assertNull(NetflixHistory.parse("Name,Score\nSample,1"))
        assertNull(NetflixHistory.parse("Title,Date\n\"Unfinished,12/2/26"))
        assertNull(NetflixHistory.parse("Title,Date\nInvalid,2/30/26"))
    }
}
