package dev.veil.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Matching a YouTube session title against search results: only a confident match gets a video id. */
class YouTubeWatcherMatchTest {
    @Test fun exactTitleScores100() {
        assertEquals(100.0, titleScore("Futurama", "Futurama"), 0.0)
        assertEquals(100.0, titleScore("futurama", "FUTURAMA"), 0.0)
    }

    @Test fun wordPrefixScores70InBothDirections() {
        assertEquals(70.0, titleScore("Futurama Trailer Oficial", "Futurama"), 0.0)
        assertEquals(70.0, titleScore("Futurama", "Futurama Trailer Oficial"), 0.0)
    }

    @Test fun emojiCurlyQuotesAndSymbolsAreNormalized() {
        assertEquals(100.0, titleScore("\u201CFuturama\u201D \u2014 Oficial! \uD83D\uDD25", "Futurama - Oficial"), 0.0)
        assertEquals(70.0, titleScore("Futurama \uD83D\uDE80 \u201COficial\u201D", "Futurama"), 0.0)
    }

    @Test fun wholeWordsOnlySoCarDoesNotMatchCarefree() {
        assertEquals(0.0, titleScore("Carefree", "Car"), 0.0)
        assertEquals(0.0, titleScore("Car", "Carefree"), 0.0)
        assertNull(pickVideoId("Car", listOf("vid00000001" to "Carefree")))
        assertNull(pickVideoId("Car", listOf("vid00000001" to "Carefree (Official Video)")))
    }

    @Test fun pickVideoIdPrefersExactMatchOverEarlierPrefixes() {
        val results = listOf(
            "pref0000001" to "Futurama Trailer Oficial",
            "exac0000002" to "Futurama",
            "weak0000003" to "Futurama Unboxing",
        )
        assertEquals("exac0000002", pickVideoId("Futurama", results))
    }

    @Test fun pickVideoIdAcceptsWordPrefix() {
        assertEquals(70.0, titleScore("Futurama Trailer Oficial", "Futurama"), 0.0)
        assertTrue(MIN_VIDEO_TITLE_SCORE <= 70.0)
        assertEquals("trai0000001", pickVideoId("Futurama", listOf("trai0000001" to "Futurama Trailer Oficial")))
        // Word order in the result does not matter as long as the whole phrase is there.
        assertEquals("novo0000001", pickVideoId("Futurama", listOf("novo0000001" to "Novo Futurama")))
    }

    @Test fun pickVideoIdRejectsScoresBelowTheThreshold() {
        // Same show, different season: 45 (one of two meaningful words shared), below MIN_VIDEO_TITLE_SCORE.
        val score = titleScore("Futurama Season 2", "Futurama Season 4")
        assertEquals(45.0, score, 0.0)
        assertTrue(score < MIN_VIDEO_TITLE_SCORE)
        assertNull(pickVideoId("Futurama Season 4", listOf("wrong000001" to "Futurama Season 2")))
    }

    @Test fun weakOrUnrelatedResultsGiveNull() {
        assertNull(pickVideoId("Song", listOf("aaaa0000001" to "Random Vlog", "aaaa0000002" to "Cooking Recipe")))
        assertNull(pickVideoId("Song", listOf("aaaa0000001" to "Songbook Live")))
        assertNull(pickVideoId("Futurama", emptyList()))
    }

    @Test fun emptyOrMeaninglessTitleGivesNull() {
        assertNull(pickVideoId("", listOf("vid00000001" to "Futurama")))
        assertNull(pickVideoId("   ", listOf("vid00000001" to "Futurama")))
        assertNull(pickVideoId("\uD83D\uDD25 \u201C\u2026\u201D", listOf("vid00000001" to "Futurama")))
    }

    @Test fun emptyIdsAreIgnored() {
        assertEquals(
            "good0000001",
            pickVideoId("Futurama", listOf("" to "Futurama", "good0000001" to "Futurama Trailer")),
        )
        assertNull(pickVideoId("Futurama", listOf("" to "Futurama")))
    }

    @Test fun tieKeepsTheFirstResult() {
        val results = listOf("first000001" to "Futurama Trailer", "secon000002" to "Futurama Teaser")
        assertEquals("first000001", pickVideoId("Futurama", results))
    }
}
