package dev.veil.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM tests for the "Ao vivo" catalog: label cleaning, quality merging, brand/category rules, curated
 * order, tabs, section rows, recent channels and the wordmark size tables. The sample labels mimic the real
 * UniTV list (mixed case, quality suffixes, aliases and duplicates).
 */
class LiveCatalogTest {

    private val sample = listOf(
        "GLOBO SP HD", "Globo SP", "GLOBO SP FHD", "GLOBO SP HD", "GLOBO RJ HD", "Globo",
        "SBT HD", "SBT", "Record TV SP HD", "RECORD SP",
        "SporTV HD", "SPORTV 2 HD", "UFC Fight Pass", "Copinha SP 2027 01", "Copinha SP 2027 02",
        "Telecine Premium HD", "TELECINE PREMIUM", "Netflix Eventos 2026",
        "Globo News HD", "Globo News", "CNN Brasil", "Record News",
        "Cartoon Network", "CN CARTOON", "Dragon Ball Z",
        "Discovery H&H", "EPTV Campinas HD", "TV Verdes Mares Fortaleza",
        "A&E", "E!", "Sabor & Arte", "   ", "HD 4K",
    )

    private val catalog: List<LiveChannel> by lazy { buildLiveCatalog(sample) }

    private fun ch(id: String): LiveChannel = catalog.firstOrNull { it.id == id } ?: error("canal ausente: $id")

    @Test
    fun preparesGroupedRowsAndUsesCached24hWhenPrimaryListIsInvalid() {
        val prepared = prepareLiveCatalog(listOf(" ", "HD 4K", "---"), listOf("Dragon Ball Z 24h", "SBT HD"))
        assertEquals(2, prepared.channels.size)
        assertEquals(prepared.channels, prepared.categories.values.flatten())
        assertEquals(prepared.channels, prepared.rows.filterIsInstance<LiveRow.Channel>().map { it.channel })
        assertEquals(prepared.rows.size, prepared.rows.map { it.key }.distinct().size)

        val primary = prepareLiveCatalog(listOf("Globo Nordeste HD"), listOf("SBT HD"))
        assertEquals(listOf("Globo Nordeste"), primary.channels.map { it.name })
    }

    @Test
    fun ignoresBlankAndQualityOnlyLabels() {
        assertTrue(buildLiveCatalog(emptyList()).isEmpty())
        assertTrue(buildLiveCatalog(listOf("", "   ", "HD", "4K", "SD")).isEmpty())
    }

    @Test
    fun cleansNamesAndSplitsBrandVariantLockup() {
        assertEquals(23, catalog.size)
        assertEquals(23, catalog.map { it.id }.distinct().size)
        assertTrue(catalog.all { it.name.isNotBlank() && it.mark.isNotBlank() && it.id.isNotBlank() })
        assertTrue(catalog.all { it.openAs in sample })

        val globoSp = ch("globo sp")
        assertEquals("Globo SP", globoSp.name)
        assertEquals("Globo", globoSp.mark)
        assertEquals("SP", globoSp.sub)
        assertEquals(LiveCat.ABERTOS, globoSp.cat)
        assertEquals("globo", globoSp.brand)
        assertEquals("HD", globoSp.quality)
        assertEquals("GLOBO SP HD", globoSp.openAs)

        // The plain network feed is its own channel (no variant, no quality tag).
        val globo = ch("globo")
        assertEquals("Globo", globo.name)
        assertEquals("Globo", globo.mark)
        assertEquals(null, globo.sub)
        assertEquals(null, globo.quality)
        assertEquals("Globo", globo.openAs)

        val sbt = ch("sbt")
        assertEquals("SBT", sbt.name)
        assertEquals("SBT", sbt.mark)
        assertEquals("HD", sbt.quality)
        assertEquals("SBT HD", sbt.openAs)

        val sportv2 = ch("sportv 2")
        assertEquals("SporTV 2", sportv2.name)
        assertEquals("SporTV", sportv2.mark)
        assertEquals("2", sportv2.sub)
        assertEquals(LiveCat.ESPORTES, sportv2.cat)
        assertEquals("SPORTV 2 HD", sportv2.openAs)

        val telecine = ch("telecine premium")
        assertEquals("Telecine Premium", telecine.name)
        assertEquals("Telecine", telecine.mark)
        assertEquals("Premium", telecine.sub)
        assertEquals(LiveCat.FILMES, telecine.cat)
        assertEquals("telecine", telecine.brand)
        assertEquals("HD", telecine.quality)
        assertEquals("Telecine Premium HD", telecine.openAs)

        val ufc = ch("ufc fight pass")
        assertEquals("UFC Fight Pass", ufc.name)
        assertEquals("UFC", ufc.mark)
        assertEquals("Fight Pass", ufc.sub)
        assertEquals("ufc", ufc.brand)
        assertEquals(null, ufc.quality)
    }

    @Test
    fun mergesVariantsAndKeepsBestQualityLabel() {
        val merged = buildLiveCatalog(listOf("Globo SP", "GLOBO SP HD", "GLOBO SP FHD", "globo sp hd", "GLOBO SP 4K"))
        assertEquals(1, merged.size)
        val c = merged.single()
        assertEquals("Globo SP", c.name)
        assertEquals("HD", c.quality)
        assertEquals("GLOBO SP HD", c.openAs)

        // HD+ normalises to HD and beats the label without quality; between equal qualities the
        // lexicographically first raw label wins.
        val sportv = buildLiveCatalog(listOf("SporTV", "SporTV HD+"))
        assertEquals(1, sportv.size)
        assertEquals("HD", sportv.single().quality)
        assertEquals("SporTV HD+", sportv.single().openAs)
        val sportvTie = buildLiveCatalog(listOf("SPORTV 3 HD", "SporTV 3 HD"))
        assertEquals(1, sportvTie.size)
        assertEquals("SPORTV 3 HD", sportvTie.single().openAs)
        assertEquals("SporTV 3", sportvTie.single().name)

        // Alias and canonical name collapse into one channel, keeping the canonical display name.
        val cartoon = buildLiveCatalog(listOf("Cartoon Network", "CN CARTOON"))
        assertEquals(1, cartoon.size)
        assertEquals("Cartoon Network", cartoon.single().name)
        assertEquals("CN CARTOON", cartoon.single().openAs)
    }

    @Test
    fun classifiesByRawLabelBeforeFallback() {
        val recordNews = ch("record news")
        assertEquals(LiveCat.NOTICIAS, recordNews.cat)
        assertEquals("recordnews", recordNews.brand)
        assertEquals("Record News", recordNews.mark)

        val recordSp = ch("record sp")
        assertEquals(LiveCat.REGIONAIS, recordSp.cat)
        assertEquals("record", recordSp.brand)
        assertEquals("Record", recordSp.mark)
        assertEquals("SP", recordSp.sub)

        val globoNews = ch("globo news")
        assertEquals(LiveCat.NOTICIAS, globoNews.cat)
        assertEquals("globonews", globoNews.brand)
        assertEquals("Globo News", globoNews.name)
        assertEquals("Globo News", globoNews.mark)
        assertEquals(null, globoNews.sub)
        assertEquals("HD", globoNews.quality)
        assertEquals("Globo News HD", globoNews.openAs)

        val cnn = ch("cnn brasil")
        assertEquals(LiveCat.NOTICIAS, cnn.cat)
        assertEquals("CNN", cnn.mark)
        assertEquals("Brasil", cnn.sub)

        val eptv = ch("eptv campinas")
        assertEquals(LiveCat.REGIONAIS, eptv.cat)
        assertEquals("eptv", eptv.brand)
        assertEquals("EPTV", eptv.mark)
        assertEquals("Campinas", eptv.sub)

        val verdesMares = ch("tv verdes mares fortaleza")
        assertEquals("TV Verdes Mares Fortaleza", verdesMares.name)
        assertEquals("TV Verdes Mares", verdesMares.mark)
        assertEquals("Fortaleza", verdesMares.sub)
        assertEquals(LiveCat.REGIONAIS, verdesMares.cat)
        assertEquals("tvverdesmares", verdesMares.brand)

        val discovery = ch("discovery h h")
        assertEquals("Discovery H&H", discovery.name)
        assertEquals("Discovery", discovery.mark)
        assertEquals("H&H", discovery.sub)
        assertEquals(LiveCat.DOCS, discovery.cat)
        assertEquals("discovery", discovery.brand)

        val cartoon = ch("cartoon network")
        assertEquals(LiveCat.INFANTIL, cartoon.cat)
        assertEquals("cartoon", cartoon.brand)
        assertEquals("Cartoon Network", cartoon.mark)
        assertEquals(null, cartoon.sub)

        val dragon = ch("dragon ball z")
        assertEquals(LiveCat.INFANTIL, dragon.cat)
        assertEquals("Dragon Ball", dragon.mark)
        assertEquals("Z", dragon.sub)

        val netflix = ch("netflix eventos 2026")
        assertEquals("Netflix Eventos 2026", netflix.name)
        assertEquals("Netflix", netflix.mark)
        assertEquals("Eventos 2026", netflix.sub)
        assertEquals(LiveCat.FILMES, netflix.cat)
        assertEquals("netflix", netflix.brand)

        val e = ch("e")
        assertEquals("E!", e.name)
        assertEquals(LiveCat.VARIEDADES, e.cat)
        assertEquals("ee", e.brand)
        assertEquals("A&E", ch("a e").name)
        assertEquals("aande", ch("a e").brand)
        assertEquals("Sabor & Arte", ch("sabor arte").name)
        assertEquals("saborarte", ch("sabor arte").brand)

        val copinha1 = ch("copinha sp 2027 01")
        val copinha2 = ch("copinha sp 2027 02")
        assertEquals("Copinha", copinha1.mark)
        assertEquals("SP 2027 01", copinha1.sub)
        assertEquals("SP 2027 02", copinha2.sub)
        assertEquals(LiveCat.ESPORTES, copinha1.cat)
        assertEquals("copinha", copinha1.brand)
        assertTrue(copinha1.id != copinha2.id)
    }

    @Test
    fun ordersByCategoryThenCuratedBrandRank() {
        assertEquals(
            listOf(
                "globo", "globo sp", "globo rj", "sbt",
                "sportv", "sportv 2", "ufc fight pass", "copinha sp 2027 01", "copinha sp 2027 02",
                "telecine premium", "netflix eventos 2026",
                "globo news", "cnn brasil", "record news",
                "cartoon network", "dragon ball z",
                "discovery h h",
                "e", "a e", "sabor arte",
                "eptv campinas", "tv verdes mares fortaleza", "record sp",
            ),
            catalog.map { it.id },
        )
        // Categories never interleave: the catalog is a sequence of category blocks in enum order.
        assertEquals(catalog.map { it.cat.ordinal }.sorted(), catalog.map { it.cat.ordinal })
    }

    @Test
    fun tabsCountAndSliceTheCatalog() {
        val recents = resolveRecent(listOf("sportv", "missing", "globo sp", "sportv"), catalog)
        assertEquals(listOf("SporTV", "Globo SP"), recents.map { it.name })

        assertEquals(23, liveTabCount(LiveTab.All, catalog, recents))
        assertEquals(2, liveTabCount(LiveTab.Recent, catalog, recents))
        assertEquals(5, liveTabCount(LiveTab.Category(LiveCat.ESPORTES), catalog, recents))
        assertEquals(0, liveTabCount(LiveTab.Category(LiveCat.INTERNACIONAIS), catalog, recents))
        assertEquals(
            liveTabCount(LiveTab.All, catalog, recents),
            LiveCat.values().sumOf { liveTabCount(LiveTab.Category(it), catalog, recents) },
        )

        assertEquals(catalog, liveTabChannels(LiveTab.All, catalog, recents))
        assertEquals(recents, liveTabChannels(LiveTab.Recent, catalog, recents))
        assertEquals(
            listOf("SporTV", "SporTV 2", "UFC Fight Pass", "Copinha SP 2027 01", "Copinha SP 2027 02"),
            liveTabChannels(LiveTab.Category(LiveCat.ESPORTES), catalog, recents).map { it.name },
        )
        assertTrue(liveTabChannels(LiveTab.Category(LiveCat.INTERNACIONAIS), catalog, recents).isEmpty())
    }

    @Test
    fun allRowsAddOneHeaderPerCategoryBlock() {
        val rows = liveAllRows(catalog)
        assertEquals(31, rows.size)
        val headers = rows.filterIsInstance<LiveRow.Header>()
        assertEquals(
            listOf(
                LiveCat.ABERTOS, LiveCat.ESPORTES, LiveCat.FILMES, LiveCat.NOTICIAS,
                LiveCat.INFANTIL, LiveCat.DOCS, LiveCat.VARIEDADES, LiveCat.REGIONAIS,
            ),
            headers.map { it.cat },
        )
        assertEquals(listOf(4, 5, 2, 3, 2, 1, 3, 3), headers.map { it.count })
        assertEquals(catalog.size, headers.sumOf { it.count })
        assertEquals(catalog, rows.filterIsInstance<LiveRow.Channel>().map { it.channel })
        // Keys of headers and channels never collide, so the lazy grid can use them as item keys.
        assertEquals(rows.size, rows.map { it.key }.distinct().size)
        assertTrue(liveAllRows(emptyList()).isEmpty())
    }

    @Test
    fun recentsAreDeduplicatedMovedToFrontAndCapped() {
        assertEquals(listOf("c", "a", "b"), touchRecent(listOf("a", "b", "a"), "c"))
        assertEquals(listOf("b", "a"), touchRecent(listOf("a", "b"), "b"))
        assertEquals(listOf("x"), touchRecent(emptyList(), "x"))
        assertEquals(listOf("a", "b"), touchRecent(listOf("a", "b"), "   "))
        assertTrue(touchRecent(listOf("a"), "b", max = 0).isEmpty())
        assertEquals(listOf("z", "a"), touchRecent(listOf("a", "b"), "z", max = 2))

        val many = (1..30).map { "id$it" }
        val capped = touchRecent(many, "new")
        assertEquals(MAX_RECENTS, capped.size)
        assertEquals("new", capped.first())
        assertEquals("id23", capped.last())
        assertTrue("id24" !in capped)
    }

    @Test
    fun resolveRecentKeepsOrderAndDropsUnknownIds() {
        val recents = resolveRecent(listOf("sportv", "missing", "globo sp", "sportv", "sbt"), catalog)
        assertEquals(listOf("sportv", "globo sp", "sbt"), recents.map { it.id })
        assertTrue(resolveRecent(emptyList(), catalog).isEmpty())
        assertTrue(resolveRecent(listOf("sportv"), emptyList()).isEmpty())
    }

    @Test
    fun recentsEncodingRoundTripsAndToleratesDirtyInput() {
        assertEquals("c,a,b", encodeRecents(listOf("c", "a", "b")))
        assertEquals("a,b", encodeRecents(listOf(" a ", "b", "", "a")))
        assertEquals(listOf("a", "b"), decodeRecents(" a , b,, a ,"))
        assertTrue(decodeRecents(null).isEmpty())
        assertTrue(decodeRecents("   ").isEmpty())

        val ids = (1..40).map { "id$it" }
        assertEquals(ids.take(MAX_RECENTS), decodeRecents(encodeRecents(ids)))

        // Channel ids are lowercase ASCII words, so the comma separator is safe for the whole catalog.
        assertTrue(catalog.none { ',' in it.id })
        assertEquals(catalog.take(MAX_RECENTS).map { it.id }, decodeRecents(encodeRecents(catalog.map { it.id })))
    }

    @Test
    fun wordmarkSizesFitEachSurface() {
        assertEquals(20f, liveTileMarkSp(""), 0f)
        assertEquals(29f, liveTileMarkSp("SBT"), 0f)
        assertEquals(23f, liveTileMarkSp("Globo"), 0f)
        assertEquals(18f, liveTileMarkSp("Telecine"), 0f)
        assertEquals(15.5f, liveTileMarkSp("Discovery"), 0f)
        assertEquals(12.5f, liveTileMarkSp("TV Verdes Mares"), 0f)
        assertEquals(11.5f, liveTileMarkSp("x".repeat(20)), 0f)

        assertEquals(56f, liveSpotlightMarkSp("SBT"), 0f)
        assertEquals(44f, liveSpotlightMarkSp("Globo"), 0f)
        assertEquals(32f, liveSpotlightMarkSp("Telecine"), 0f)
        assertEquals(19.5f, liveSpotlightMarkSp("Amazon Prime Video"), 0f)
        assertEquals(17f, liveSpotlightMarkSp("x".repeat(20)), 0f)

        // Beyond the short display sizes, longer marks never get bigger, never go below the readable floor
        // and the spotlight is always at least as large as the tile.
        var prevTile = Float.MAX_VALUE
        var prevSpot = Float.MAX_VALUE
        for (len in 1..40) {
            val mark = "x".repeat(len)
            val tile = liveTileMarkSp(mark)
            val spot = liveSpotlightMarkSp(mark)
            assertTrue("tile grew at length $len", tile <= prevTile)
            assertTrue("spotlight grew at length $len", spot <= prevSpot)
            assertTrue("spotlight smaller than tile at length $len", spot >= tile)
            assertTrue("tile below readable floor at length $len", tile >= 11.5f)
            assertTrue("spotlight below readable floor at length $len", spot >= 17f)
            prevTile = tile
            prevSpot = spot
        }
    }

    @Test
    fun tabTitlesKickersAndCategoryOrderArePortugueseLabels() {
        assertEquals("Todos", LiveTab.All.title)
        assertEquals("Recentes", LiveTab.Recent.title)
        assertEquals("Filmes e s\u00e9ries", LiveTab.Category(LiveCat.FILMES).title)

        assertEquals(
            listOf(
                "Abertos", "Esportes", "Filmes e s\u00e9ries", "Not\u00edcias", "Infantil",
                "Document\u00e1rios", "Variedades", "Regionais", "Internacionais",
            ),
            LiveCat.values().map { it.title },
        )
        assertEquals(
            listOf(
                "Abertos", "Esportes", "Filmes", "Not\u00edcias", "Infantil",
                "Docs", "Variedades", "Regionais", "Internacional",
            ),
            LiveCat.values().map { liveCatKicker(it) },
        )
        assertTrue(LiveCat.values().map { liveCatKicker(it) }.all { it.isNotBlank() && it.length <= 13 })
    }

    @Test
    fun textHelpersNormaliseNamesAndQuality() {
        assertEquals("noticias series", asciiFold("Not\u00edcias S\u00e9ries"))
        assertEquals("Globo SP", displayName("TV GLOBO SP"))
        assertEquals("Record SP", displayName("tv record sp"))
        assertEquals("InterTV", displayName("inter tv"))
        assertEquals("SporTV" to listOf("HD"), splitQuality("SporTV HD+"))
        assertEquals("" to listOf("HD", "4K"), splitQuality("HD 4K"))
    }
}
