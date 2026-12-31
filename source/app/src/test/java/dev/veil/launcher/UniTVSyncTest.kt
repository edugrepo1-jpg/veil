package dev.veil.launcher

import dev.veil.launcher.data.WatchItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Matching a channel name requested by a remote/phone against the labels UniTV shows.
 * Ranking of partial matches: fewer extra words, then no news word, then shorter normalized key,
 * then list order.
 */
class UniTVSyncTest {
    @org.junit.Test fun confirmsOnlyTheRequestedTitleOnAnOpenedDetailScreen() {
        org.junit.Assert.assertTrue(matchesUniTvTitle("Mistério: Noite de Verão", "MISTERIO – NOITE DE VERAO "))
        org.junit.Assert.assertFalse(matchesUniTvTitle("Mistério: Noite de Verão", "Mistério: O Retorno"))
        org.junit.Assert.assertFalse(matchesUniTvTitle("Mistério: Noite de Verão", ""))
        org.junit.Assert.assertFalse(matchesUniTvTitle("Mistério: Noite de Verão", null))
    }

    @Test fun usesCachedChannelAcrossPagesAndLetsOnlyExactVisibleNameOverrideIt() {
        val cached = "Globo Nordeste HD"
        assertEquals(cached, chooseChannelLabel("Globo", cached, listOf("Globo News", "Globo SP")))
        assertEquals("GLÓBO", chooseChannelLabel("Globo", cached, listOf("Globo News", "GLÓBO")))
        assertEquals("SBT HD", chooseChannelLabel("SBT", null, listOf("SBT News", "SBT HD")))
    }

    @Test fun catalogSelectionNeverSubstitutesAnAffiliateOrNewsChannel() {
        assertNull(chooseCatalogChannelLabel("Globo Recife HD", "globo recife", listOf("Globo Nordeste", "Globo News HD")))
        assertEquals("GLOBO RECIFE SD", chooseCatalogChannelLabel("Globo Recife HD", "globo recife",
            listOf("Globo Nordeste", "GLOBO RECIFE SD")))
        assertEquals("Globo Recife HD", chooseCatalogChannelLabel("Globo Recife HD", "globo recife",
            listOf("Globo Recife SD", "Globo Recife HD")))
    }

    @Test fun passiveChannelReadsKeepTheSavedCatalogAndIgnoreDuplicateLabels() {
        val saved = listOf("Globo Nordeste HD", "SBT HD")
        assertEquals(saved, mergeObservedChannels(saved, emptyList()))
        assertEquals(saved + "Chaves 24 Horas", mergeObservedChannels(saved, listOf("GLÓBO Nordeste HD", "Chaves 24 Horas")))
        assertTrue(is24hChannel("Chaves 24 Horas"))
        assertFalse(is24hChannel("Canal 124H"))
    }

    @Test fun directLinksRequireTheSameTitleAndEpisode() {
        val movie = WatchItem(isMovie = true, title = "Ação", traktId = null, imdb = null, tmdb = null)
        assertTrue(matchesUniTvProgram(movie, "Acao", null, null))
        assertFalse(matchesUniTvProgram(movie, "Ação 2", null, null))
        assertFalse(matchesUniTvProgram(movie, "Ação", "1", "3"))

        val series = movie.copy(isMovie = false, season = 2, episode = 5)
        assertTrue(matchesUniTvProgram(series, "Ação", "2", "5"))
        assertFalse(matchesUniTvProgram(series, "Ação", "1", "5"))
        assertFalse(matchesUniTvProgram(series, "Ação", "2", null))
    }

    @Test fun searchResultsDistinguishMoviesAndSeasonsWithTheSameTitle() {
        val movie = WatchItem(isMovie = true, title = "Mistério", traktId = null, imdb = null, tmdb = null)
        val season = movie.copy(isMovie = false, season = 2, episode = 5)

        assertTrue(matchesUniTvSearchSeason(movie, null))
        assertFalse(matchesUniTvSearchSeason(movie, "Temp.2"))
        assertTrue(matchesUniTvSearchSeason(season, "Temp.2"))
        assertTrue(matchesUniTvSearchSeason(season, "S2 - E8"))
        assertFalse(matchesUniTvSearchSeason(season, "S1 - E5"))
        assertFalse(matchesUniTvSearchSeason(season, null))
    }

    @Test fun keyOfAndAsciiStripAccentsAndPunctuation() {
        assertEquals("solo leveling", keyOf("Solo Leveling"))
        assertEquals("globo news hd", keyOf("GL\u00d3B\u00d4 NEWS HD"))
        assertEquals("globo-news", ascii("Globo-News"))
    }

    @Test fun exactMatchWinsEvenWhenPartialMatchesComeFirst() {
        assertEquals("Globo", matchChannelName("Globo", listOf("GLOBO Nordeste", "Globo", "Globo News")))
        assertEquals("Globo", matchChannelName("Globo", listOf("GLOBO Nordeste", "Globo News", "Globo")))
        assertEquals("Globo", matchChannelName("Globo", listOf("Globo DF", "Globo")))
        assertEquals("Globo HD", matchChannelName("globo hd", listOf("Globo", "Globo HD")))
        assertTrue(channelNameMatches("Globo", "Globo"))
    }

    @Test fun requestedNameMatchesChannelContainingItAsWholeWords() {
        assertEquals("GLOBO Nordeste", matchChannelName("Globo", listOf("GLOBO Nordeste")))
        assertEquals("SBT HD", matchChannelName("SBT", listOf("SBT HD")))
        // Fewest extra words wins.
        assertEquals(
            "Globo Nordeste",
            matchChannelName("Globo", listOf("Globo News Am\u00e9rica", "Globo Nordeste", "Globo Bras\u00edlia")),
        )
        // Fewer extra words beats a news-free candidate with more extras.
        assertEquals("Globo News", matchChannelName("Globo", listOf("Globo News", "Globo Nordeste HD")))
    }

    @Test fun partialMatchesWithoutANewsWordBeatNewsChannelsInAnyOrder() {
        assertEquals("GLOBO Nordeste", matchChannelName("Globo", listOf("Globo News", "GLOBO Nordeste")))
        assertEquals("GLOBO Nordeste", matchChannelName("Globo", listOf("GLOBO Nordeste", "Globo News")))
        assertEquals("Globo DF", matchChannelName("Globo", listOf("Globo Jornal", "Globo DF")))
        assertEquals("Record RJ", matchChannelName("Record", listOf("Record 24h", "Record RJ")))
        assertEquals("Globo SP", matchChannelName("Globo", listOf("Globo Not\u00edcias", "Globo SP")))
    }

    @Test fun thenTheShortestNormalizedNameWins() {
        assertEquals("Globo DF", matchChannelName("Globo", listOf("Globo Nordeste", "Globo DF")))
        assertEquals("Globo DF", matchChannelName("Globo", listOf("Globo DF", "Globo Nordeste")))
        assertEquals("SBT HD", matchChannelName("SBT", listOf("SBT Bras\u00edlia", "SBT HD")))
    }

    @Test fun realTiesKeepTheListOrder() {
        // Same extra count (1), no news word, same normalized key length: only list order decides.
        assertEquals("Globo DF", matchChannelName("Globo", listOf("Globo DF", "Globo RJ")))
        assertEquals("Globo RJ", matchChannelName("Globo", listOf("Globo RJ", "Globo DF")))
        assertEquals("Globo Bras\u00edlia", matchChannelName("Globo", listOf("Globo Bras\u00edlia", "Globo Nordeste")))
        assertEquals("Globo Nordeste", matchChannelName("Globo", listOf("Globo Nordeste", "Globo Bras\u00edlia")))
        assertEquals("SBT HD", matchChannelName("SBT", listOf("SBT HD", "SBT SP")))
        assertEquals("SBT SP", matchChannelName("SBT", listOf("SBT SP", "SBT HD")))
    }

    @Test fun multiWordRequestNeedsTheAdjacentWholePhrase() {
        assertEquals("Globo News HD", matchChannelName("globo news", listOf("Globo News HD", "Globo")))
        assertEquals("Globo News", matchChannelName("Globo News", listOf("Globo News")))
        assertNull(matchChannelName("Globo News", listOf("Globo e News", "Globo")))
        assertNull(matchChannelName("Globo News", listOf("News Globo")))
        assertNull(matchChannelName("Globo News HD", listOf("Globo News")))
        assertTrue(channelNameMatches("Globo News", "Globo News HD"))
        assertFalse(channelNameMatches("Globo News HD", "Globo News"))
    }

    @Test fun noCandidateOrNoMatchGivesNullAndFalse() {
        assertNull(matchChannelName("Record", listOf("Globo", "SBT HD", "Band")))
        assertNull(matchChannelName("Globo", emptyList()))
        assertNull(matchChannelName("", listOf("Globo")))
        assertNull(matchChannelName("  ...  ", listOf("Globo")))
        assertNull(matchChannelName("Globo", listOf("", "   ", "!!!")))
        assertFalse(channelNameMatches("Record", "Globo"))
        assertFalse(channelNameMatches("", "Globo"))
    }

    @Test fun wholeWordsOnlySoSubstringsDoNotMatch() {
        assertNull(matchChannelName("SBT", listOf("SBTHD", "SBTransmiss\u00e3o")))
        assertNull(matchChannelName("Globo", listOf("Globosat", "GloboNews")))
        assertNull(matchChannelName("Band", listOf("Bandeirantes", "Banda")))
        assertNull(matchChannelName("car", listOf("Carefree")))
        assertFalse(channelNameMatches("SBT", "SBTHD"))
        assertFalse(channelNameMatches("Globo", "Globosat"))
        assertFalse(channelNameMatches("Band", "Bandeirantes"))
        assertTrue(channelNameMatches("SBT", "SBT HD"))
        assertTrue(channelNameMatches("Globo", "GLOBO Nordeste"))
    }

    @Test fun accentsCaseAndPunctuationAreIgnored() {
        assertEquals("GL\u00d3B\u00d4 NEWS HD", matchChannelName("globo news", listOf("GL\u00d3B\u00d4 NEWS HD")))
        assertEquals("Globo-News", matchChannelName("GLOBO NEWS", listOf("Globo-News")))
        assertTrue(channelNameMatches("Globo News", "GL\u00d3B\u00d4 NEWS HD"))
        assertTrue(channelNameMatches("Orfa", "\u00d3rf\u00e3"))
        assertTrue(channelNameMatches("  Globo   News  ", "Globo News"))
    }

    @Test fun shortcutFailureUsesVeilToastWhenStateIsAliveAndSystemToastOnlyAsFallback() {
        // Veil alive: its own capsule toast (VeilApp), whether or not a service context is at hand.
        assertEquals(ShortcutFailureToast.VEIL, shortcutFailureToast(hasActiveState = true, hasContext = true))
        assertEquals(ShortcutFailureToast.VEIL, shortcutFailureToast(hasActiveState = true, hasContext = false))
        // Veil not alive (no LauncherState): system Toast fallback.
        assertEquals(ShortcutFailureToast.SYSTEM, shortcutFailureToast(hasActiveState = false, hasContext = true))
        // Neither: nothing to show.
        assertEquals(ShortcutFailureToast.NONE, shortcutFailureToast(hasActiveState = false, hasContext = false))
    }
}
