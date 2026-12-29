package dev.veil.launcher.ui

import dev.veil.launcher.data.WatchNow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure helpers behind the provider pills of "Onde assistir": pill order (installed first, then the rest,
 * each store once) and the official wordmark slug per store. No Android needed.
 */
class ProviderPillsTest {
    private fun provider(id: Int, name: String, installed: Boolean = false) =
        WatchNow.Provider(id = id, name = name, installed = installed)

    // ---- providerPillOrder -------------------------------------------------------------------------

    @Test fun installedPillsComeFirstThenTheRest() {
        val ordered = providerPillOrder(
            listOf(
                provider(337, "Disney+"),
                provider(8, "Netflix", installed = true),
                provider(9, "Prime Video"),
                provider(1899, "Max", installed = true),
                provider(307, "Globoplay"),
            ),
        )
        assertEquals(listOf(8, 1899, 337, 9, 307), ordered.map { it.id })
        assertEquals(listOf(true, true, false, false, false), ordered.map { it.installed })
    }

    @Test fun withoutInstalledAppsTheDataOrderIsKept() {
        val ordered = providerPillOrder(listOf(provider(9, "Prime Video"), provider(2, "Apple TV"), provider(307, "Globoplay")))
        assertEquals(listOf(9, 2, 307), ordered.map { it.id })
    }

    @Test fun eachStoreGetsOnePillAndTheInstalledEntryWins() {
        // The data layer already merges repeated ids, but the row enforces it on its own: one pill per store,
        // and an installed copy anywhere in the list still puts that store first and in colour.
        val ordered = providerPillOrder(
            listOf(
                provider(8, "Netflix"),
                provider(337, "Disney+", installed = true),
                provider(8, "Netflix", installed = true),
                provider(337, "Disney+"),
            ),
        )
        assertEquals(listOf(337, 8), ordered.map { it.id })
        assertEquals(listOf(true, true), ordered.map { it.installed })
    }

    @Test fun emptyListStaysEmpty() {
        assertTrue(providerPillOrder(emptyList()).isEmpty())
    }

    // ---- providerWordmarkSlug: canonical TMDB ids ---------------------------------------------------

    @Test fun knownStoresMapById() {
        assertEquals("netflix", providerWordmarkSlug(8, "Netflix"))
        assertEquals("primevideo", providerWordmarkSlug(9, "Prime Video"))
        assertEquals("disneyplus", providerWordmarkSlug(337, "Disney+"))
        assertEquals("max", providerWordmarkSlug(1899, "Max"))
        assertEquals("globoplay", providerWordmarkSlug(307, "Globoplay"))
        assertEquals("appletv", providerWordmarkSlug(2, "Apple TV"))
        assertEquals("paramountplus", providerWordmarkSlug(531, "Paramount+"))
        assertEquals("crunchyroll", providerWordmarkSlug(283, "Crunchyroll"))
        assertEquals("youtube", providerWordmarkSlug(192, "YouTube"))
    }

    @Test fun knownPlanAliasesShareTheSameWordmark() {
        assertEquals("primevideo", providerWordmarkSlug(119, "Prime Video com Anúncios"))
        assertEquals("max", providerWordmarkSlug(384, "Max (legado)"))
        assertEquals("appletv", providerWordmarkSlug(350, "Apple TV+"))
        assertEquals("youtube", providerWordmarkSlug(235, "YouTube"))
    }

    @Test fun theIdWinsOverTheNameForKnownStores() {
        // TMDB's pt-BR names vary; a known id is always the same store.
        assertEquals("netflix", providerWordmarkSlug(8, "Disney+"))
        assertEquals("globoplay", providerWordmarkSlug(307, "Globo Play"))
    }

    // ---- providerWordmarkSlug: extras matched by normalized name -------------------------------------

    @Test fun extraStoresMapByNormalizedName() {
        assertEquals("clarotv", providerWordmarkSlug(484, "Claro tv+"))
        assertEquals("mercadoplay", providerWordmarkSlug(999, "Mercado Play"))
        assertEquals("looke", providerWordmarkSlug(998, "Looke"))
        assertEquals("telecine", providerWordmarkSlug(997, "Telecine"))
        assertEquals("plutotv", providerWordmarkSlug(996, "Pluto TV"))
        assertEquals("plex", providerWordmarkSlug(995, "Plex"))
    }

    @Test fun namesAreMatchedWithoutCaseAccentsOrPunctuation() {
        assertEquals("clarotv", providerWordmarkSlug(1001, "CLARO TV+"))
        assertEquals("mercadoplay", providerWordmarkSlug(1002, "mercado play"))
        assertEquals("globoplay", providerWordmarkSlug(1003, "Globo Play"))
        assertEquals("disneyplus", providerWordmarkSlug(1004, "Disney Plus"))
        assertEquals("max", providerWordmarkSlug(1005, "HBO Max"))
        assertEquals("max", providerWordmarkSlug(1006, "Max"))
        assertEquals("appletv", providerWordmarkSlug(1007, "Apple TV+"))
        assertEquals("primevideo", providerWordmarkSlug(1008, "Prime Video com Anúncios"))
        assertEquals("primevideo", providerWordmarkSlug(1009, "Amazon Video"))
        assertEquals("netflix", providerWordmarkSlug(1010, "Netflix Standard with Ads"))
        assertEquals("paramountplus", providerWordmarkSlug(1011, "Paramount Plus"))
        assertEquals("plutotv", providerWordmarkSlug(1012, "Pluto TV Grátis"))
    }

    @Test fun resoldChannelsKeepTmdbArtInsteadOfTheStoreWordmark() {
        // "… Amazon Channel" / "… canal" are separate offers resold inside another app: they fall back to TMDB's
        // logo for the pill instead of borrowing the main store's wordmark.
        assertNull(providerWordmarkSlug(2001, "Max Amazon Channel"))
        assertNull(providerWordmarkSlug(2002, "Paramount+ Amazon Channel"))
        assertNull(providerWordmarkSlug(2003, "Disney+ Amazon Channel"))
        assertNull(providerWordmarkSlug(2004, "Telecine Amazon Channel"))
        assertNull(providerWordmarkSlug(2005, "Looke pelo canal"))
    }

    @Test fun unknownStoresAndBlankNamesHaveNoBundledWordmark() {
        assertNull(providerWordmarkSlug(3, "Google Play Movies"))
        assertNull(providerWordmarkSlug(2000, "Mubi"))
        assertNull(providerWordmarkSlug(0, ""))
        assertNull(providerWordmarkSlug(0, "   "))
        // "Max" only as a whole word: a store called "Maximus" is not Max.
        assertNull(providerWordmarkSlug(0, "Maximus Filmes"))
    }
}
