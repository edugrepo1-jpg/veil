package dev.veil.launcher.ui

import dev.veil.launcher.data.WatchItem
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeWatchItemsTest {
    @Test
    fun `only two titles per app while preserving rail order`() {
        fun item(title: String, source: String = "", category: String? = null) =
            WatchItem(true, title, null, null, null, source = source, category = category)

        val full = listOf(
            item("Recent YouTube", "youtube"),
            item("Recent Netflix", "netflix"),
            item("Recent UniTV", "unitv"),
            item("Live channel", "unitv", "Canal"),
            item("Other YouTube", "youtube"),
            item("Other Netflix", "netflix"),
            item("Older YouTube", "youtube"),
            item("Other UniTV", "unitv"),
            item("Older UniTV", "unitv"),
            item("Tracker A"), item("Tracker B"), item("Tracker C"),
        )
        val result = homeWatchItems(full)
        assertEquals(listOf(0, 1, 2, 4, 5, 7, 9, 10, 11).map(full::get), result)
        assertEquals(12, full.size)
    }
}
