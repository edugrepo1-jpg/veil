package dev.veil.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure merge/trim rules behind LocalStore: keep what was learned, keep order, never drop live channels. */
class LocalStoreMergeTest {
    private fun history(
        id: String,
        title: String = id,
        episode: Int = 1,
        positionMs: Long = 0L,
        sortTime: Long,
        updatedAt: Long = sortTime,
        category: String = "Série",
        season: Int = 1,
    ) = LocalItem(
        source = Sources.UNITV, id = id, title = title, isMovie = false, season = season, episode = episode,
        positionMs = positionMs, category = category, sortTime = sortTime, updatedAt = updatedAt,
    )

    // ---- mergeLocalItems ----

    @Test fun mergeKeepsLearnedFieldsFromTheOldItem() {
        val old = LocalItem(
            source = Sources.YOUTUBE, id = "v1", title = "Old title", isMovie = true,
            season = 2, episode = 3, episodeTitle = "Ep title", progress = 0.4f, runtimeMin = 45,
            line = "old line", heroLine = "old hero", deepLink = "old://link", thumb = "thumb://old",
            backdrop = "backdrop://old", logo = "logo://old", poster = "poster://old", tmdb = 100, imdb = "tt1",
            category = "Série", sortTime = 1000L, channel = "Old Channel", videoId = "vidOld",
            positionMs = 120_000L, durationMs = 2_700_000L, watchMs = 5_000L, updatedAt = 1000L,
        )
        val new = LocalItem(
            source = Sources.YOUTUBE, id = "v1", title = "New title", isMovie = true,
            progress = 0.1f, sortTime = 500L, updatedAt = 400L, watchMs = 100L,
        )
        val merged = mergeLocalItems(old, new)
        assertEquals("New title", merged.title)
        assertEquals(0.1f, merged.progress)
        assertEquals(old.season, merged.season)
        assertEquals(old.episode, merged.episode)
        assertEquals("Ep title", merged.episodeTitle)
        assertEquals(45, merged.runtimeMin)
        assertEquals("old line", merged.line)
        assertEquals("old hero", merged.heroLine)
        assertEquals("old://link", merged.deepLink)
        assertEquals("thumb://old", merged.thumb)
        assertEquals("backdrop://old", merged.backdrop)
        assertEquals("logo://old", merged.logo)
        assertEquals("poster://old", merged.poster)
        assertEquals(100, merged.tmdb)
        assertEquals("tt1", merged.imdb)
        assertEquals("Série", merged.category)
        assertEquals("Old Channel", merged.channel)
        assertEquals("vidOld", merged.videoId)
        assertEquals(2_700_000L, merged.durationMs)
        // positionMs is playback state, not learned metadata: it always comes from the new copy.
        assertEquals(new.positionMs, merged.positionMs)
        assertEquals(5_000L, merged.watchMs)
        assertEquals(1000L, merged.sortTime)
        assertEquals(1000L, merged.updatedAt)
        assertEquals("youtube:v1", merged.key)
    }

    @Test fun mergeUsesNewValuesWhenPresentAndKeepProgressKeepsTheOldOne() {
        val old = LocalItem(
            source = Sources.UNITV, id = "tv:x:s1", title = "Old", isMovie = false, season = 1, episode = 2,
            episodeTitle = "Old ep", progress = 0.7f, runtimeMin = 50, line = "old", heroLine = "old hero",
            deepLink = "old://", thumb = "old-thumb", backdrop = "old-back", logo = "old-logo", poster = "old-poster",
            tmdb = 1, imdb = "tt0", category = "Série", sortTime = 2000L, channel = "old ch", videoId = "oldVid",
            positionMs = 1000L, durationMs = 3_000_000L, watchMs = 50_000L, updatedAt = 2000L,
        )
        val new = old.copy(
            title = "New", season = 2, episode = 5, episodeTitle = "New ep", progress = 0.2f, runtimeMin = 40,
            line = "new", heroLine = "new hero", deepLink = "new://", thumb = "new-thumb", backdrop = "new-back",
            logo = "new-logo", poster = "new-poster", tmdb = 2, imdb = "tt2", category = "Anime", sortTime = 3000L,
            channel = "new ch", videoId = "newVid", durationMs = 0L, watchMs = 10_000L, updatedAt = 2500L,
        )
        val merged = mergeLocalItems(old, new)
        assertEquals(new.copy(watchMs = 50_000L, durationMs = 3_000_000L), merged)

        val kept = mergeLocalItems(old, new, keepProgress = true)
        assertEquals(0.7f, kept.progress)
        assertEquals(merged.copy(progress = 0.7f), kept)
    }

    // ---- mergeUniTvHistory ----

    @Test fun mergeUniTvKeepsExistingTimesAndGivesNewItemsNowMinusIndex() {
        val oldA = history("tv:a:s1", sortTime = 1000L, updatedAt = 1100L, episode = 2)
        val oldB = history("tv:b:s1", sortTime = 900L, updatedAt = 950L)
        val scraped = listOf(
            oldA.copy(), // index 0, unchanged
            history("tv:c:s2", title = "C", sortTime = 0L, updatedAt = 0L, episode = 4, season = 2), // index 1, new
            oldB.copy(), // index 2, unchanged
            LocalItem(
                source = Sources.UNITV, id = "mv:d", title = "D", isMovie = true, category = "Filme",
            ), // index 3, new
        )
        val out = mergeUniTvHistory(listOf(oldA, oldB), scraped, complete = true, now = 5000L)

        assertEquals(listOf("tv:a:s1", "tv:b:s1", "tv:c:s2", "mv:d"), out.map { it.id })
        // Existing entries keep their original sortTime/updatedAt.
        assertEquals(1000L, out[0].sortTime)
        assertEquals(1100L, out[0].updatedAt)
        assertEquals(900L, out[1].sortTime)
        assertEquals(950L, out[1].updatedAt)
        // New entries get now - index (index in the scraped list) and updatedAt = now.
        assertEquals(4999L, out[2].sortTime)
        assertEquals(5000L, out[2].updatedAt)
        assertEquals(4997L, out[3].sortTime)
        assertEquals(5000L, out[3].updatedAt)
        assertEquals(Sources.UNITV, out[2].source)
        assertEquals(Sources.UNITV, out[3].source)
    }

    @Test fun incompleteSyncKeepsEntriesMissingFromTheScrape() {
        val oldA = history("tv:a:s1", sortTime = 1000L, updatedAt = 1100L)
        val oldB = history("tv:b:s1", sortTime = 900L, updatedAt = 950L)
        val scraped = listOf(history("tv:c:s1", sortTime = 0L, updatedAt = 0L))

        val out = mergeUniTvHistory(listOf(oldA, oldB), scraped, complete = false, now = 5000L)
        assertEquals(listOf("tv:a:s1", "tv:b:s1", "tv:c:s1"), out.map { it.id })
        assertEquals(1000L, out[0].sortTime)
        assertEquals(1100L, out[0].updatedAt)
        assertEquals(900L, out[1].sortTime)
        assertEquals(950L, out[1].updatedAt)
        assertEquals(5000L, out[2].sortTime)
        assertEquals(5000L, out[2].updatedAt)
    }

    @Test fun completeSyncRemovesOnlyIdsAbsentFromTheScrape() {
        val oldA = history("tv:a:s1", sortTime = 1000L, updatedAt = 1100L)
        val oldB = history("tv:b:s1", sortTime = 900L, updatedAt = 950L)
        val oldC = history("tv:c:s1", sortTime = 800L, updatedAt = 850L)
        val newD = LocalItem(source = Sources.UNITV, id = "mv:d", title = "D", isMovie = true, category = "Filme")
        val scraped = listOf(oldC.copy(), newD, oldA.copy())

        val out = mergeUniTvHistory(listOf(oldA, oldB, oldC), scraped, complete = true, now = 5000L)
        assertEquals(listOf("tv:a:s1", "tv:c:s1", "mv:d"), out.map { it.id })
        assertEquals(1000L, out[0].sortTime)
        assertEquals(800L, out[1].sortTime)
        assertEquals(5000L - 1, out[2].sortTime) // index 1 in the scraped list
        assertEquals(5000L, out[2].updatedAt)
    }

    @Test fun orderStaysStableEvenWhenScrapeComesInAnotherOrder() {
        val oldA = history("tv:a:s1", sortTime = 1000L)
        val oldB = history("tv:b:s1", sortTime = 900L)
        val oldC = history("tv:c:s1", sortTime = 800L)
        val scraped = listOf(oldC.copy(), oldA.copy(), oldB.copy())

        val out = mergeUniTvHistory(listOf(oldA, oldB, oldC), scraped, complete = true, now = 5000L)
        assertEquals(listOf("tv:a:s1", "tv:b:s1", "tv:c:s1"), out.map { it.id })
        assertEquals(listOf(1000L, 900L, 800L), out.map { it.sortTime })
        assertEquals(listOf(oldA, oldB, oldC), out)
    }

    @Test fun channelsAndOtherSourcesNeverTakePartInTheHistoryMerge() {
        val channel = LocalItem(
            source = Sources.UNITV, id = "ch:globo", title = "Globo", category = "Canal",
            watchMs = 600_000L, sortTime = 9999L, updatedAt = 9999L,
        )
        val netflix = LocalItem(
            source = Sources.NETFLIX, id = "n1", title = "N", category = "Netflix",
            sortTime = 9999L, updatedAt = 9999L,
        )
        val oldA = history("tv:a:s1", sortTime = 1000L, updatedAt = 1100L)

        val complete = mergeUniTvHistory(listOf(channel, oldA, netflix), listOf(oldA.copy()), complete = true, now = 5000L)
        assertEquals(listOf(oldA), complete)

        val partial = mergeUniTvHistory(listOf(channel, oldA, netflix), emptyList(), complete = false, now = 5000L)
        assertEquals(listOf(oldA), partial)
    }

    @Test fun changedSeriesEntryMovesUpWithNowMinusIndexAndGetsFreshLines() {
        val oldA = history("tv:a:s1", title = "A", sortTime = 1000L, updatedAt = 1100L, episode = 1)
        val oldU = history("tv:u:s1", title = "U", sortTime = 900L, updatedAt = 950L, episode = 2)
        val changedA = oldA.copy(episode = 3, progress = 0.9f, line = "stale", heroLine = "stale", sortTime = 7777L, updatedAt = 7777L)
        // The unchanged item is index 0; the changed one is index 1 in the scrape.
        val scraped = listOf(oldU.copy(), changedA)

        val out = mergeUniTvHistory(listOf(oldA, oldU), scraped, complete = true, now = 5000L)
        assertEquals(listOf("tv:a:s1", "tv:u:s1"), out.map { it.id })
        // Unchanged entry keeps its original times.
        assertEquals(oldU, out[1])
        // Changed entry is re-stamped with now - index / now, so it rises in Continue Watching.
        val a = out[0]
        assertEquals(3, a.episode)
        assertEquals(0f, a.progress)
        assertEquals(5000L - 1, a.sortTime)
        assertEquals(5000L, a.updatedAt)
        assertEquals("Série · Temp. 1 · Ep. 3", a.line)
        assertEquals("UniTV · Série · Temporada 1 · Assistiu até o episódio 3", a.heroLine)
        assertTrue(a.sortTime > oldU.sortTime)
    }

    @Test fun titleChangeAloneAlsoReStampsAndMovesEntry() {
        val old = history("tv:t:s1", title = "Old title", sortTime = 1000L, updatedAt = 1100L, episode = 1)
        val scraped = listOf(old.copy(title = "New title", sortTime = 0L, updatedAt = 0L))

        val only = mergeUniTvHistory(listOf(old), scraped, complete = true, now = 5000L).single()
        assertEquals("New title", only.title)
        assertEquals(5000L, only.sortTime)
        assertEquals(5000L, only.updatedAt)
        assertEquals("Série · Temp. 1 · Ep. 1", only.line)
    }

    @Test fun changedMovieEntryMovesUpAndComputesProgressAndLines() {
        val old = LocalItem(
            source = Sources.UNITV, id = "mv:x", title = "X", isMovie = true, category = "Filme",
            runtimeMin = 100, sortTime = 1000L, updatedAt = 1000L,
        )
        val scraped = old.copy(positionMs = 30 * 60_000L, sortTime = 0L, updatedAt = 0L)

        val only = mergeUniTvHistory(listOf(old), listOf(scraped), complete = true, now = 5000L).single()
        assertEquals(0.3f, only.progress, 0.0001f)
        assertEquals(5000L, only.sortTime)
        assertEquals(5000L, only.updatedAt)
        assertEquals("Filme · 30 min assistidos", only.line)
        assertEquals("UniTV · Filme · Assistiu até 30 min de 100 min", only.heroLine)
    }

    // ---- trimItems ----

    @Test fun trimUniTvKeepsChannelsAndTheNewestHistoryOnly() {
        val list = mutableListOf<LocalItem>()
        for (i in 1..100) list += history("tv:h$i:s1", title = "H$i", episode = i, sortTime = i.toLong())
        list += LocalItem(
            source = Sources.UNITV, id = "ch:globo", title = "Globo", category = "Canal",
            watchMs = 600_000L, sortTime = 1L, updatedAt = 1L,
        )
        list += LocalItem(
            source = Sources.UNITV, id = "ch:sbt", title = "SBT", category = "Canal",
            watchMs = 120_000L, sortTime = 0L, updatedAt = 0L,
        )
        list += LocalItem(source = Sources.YOUTUBE, id = "yt:1", title = "YT", sortTime = 0L)
        list += LocalItem(source = Sources.NETFLIX, id = "nx:1", title = "NX", sortTime = 0L)

        trimItems(list, Sources.UNITV, 90)

        val history = list.filter { it.source == Sources.UNITV && it.category != "Canal" }
        assertEquals(90, history.size)
        assertEquals((11L..100L).toList(), history.map { it.sortTime }.sorted())
        val channels = list.filter { it.category == "Canal" }
        assertEquals(listOf("ch:globo" to 600_000L, "ch:sbt" to 120_000L), channels.map { it.id to it.watchMs })
        assertEquals(listOf("yt:1", "nx:1"), list.filter { it.source != Sources.UNITV }.map { it.id })
    }

    @Test fun trimUniTvNeverDropsChannelsEvenWhenMaxIsTiny() {
        val list = mutableListOf<LocalItem>()
        for (i in 1..5) list += history("tv:h$i:s1", sortTime = i.toLong())
        val channels = (1..3).map { i ->
            LocalItem(
                source = Sources.UNITV, id = "ch:$i", title = "Canal $i", category = "Canal",
                watchMs = i * 60_000L, sortTime = i.toLong(),
            )
        }
        list += channels

        trimItems(list, Sources.UNITV, 2)

        // The surviving history entries keep their list positions; channels are untouched.
        assertEquals(
            listOf("tv:h4:s1", "tv:h5:s1", "ch:1", "ch:2", "ch:3"),
            list.map { it.id },
        )
        assertEquals(listOf(60_000L, 120_000L, 180_000L), list.filter { it.category == "Canal" }.map { it.watchMs })
    }

    @Test fun trimOtherSourcesKeepsTheNewestEntries() {
        val list = mutableListOf(
            LocalItem(source = Sources.NETFLIX, id = "old", title = "Old", sortTime = 10L),
            LocalItem(source = Sources.NETFLIX, id = "mid", title = "Mid", sortTime = 20L),
            LocalItem(source = Sources.NETFLIX, id = "new", title = "New", sortTime = 30L),
            LocalItem(source = Sources.YOUTUBE, id = "yt", title = "YT", sortTime = 5L),
        )

        trimItems(list, Sources.NETFLIX, 2)

        assertEquals(listOf("mid", "new", "yt"), list.map { it.id })
    }
}
