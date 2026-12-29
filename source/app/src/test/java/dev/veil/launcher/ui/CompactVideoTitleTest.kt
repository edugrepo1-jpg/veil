package dev.veil.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class CompactVideoTitleTest {
    @Test
    fun removesMatchingArtistAndTrailingVideoTags() {
        assertEquals(
            "Cry for Help",
            compactVideoTitle("Rick Astley - Cry for Help (Official Video) (4K Remaster)", "Rick Astley"),
        )
    }

    @Test
    fun preservesMeaningfulTitleParts() {
        assertEquals("Quest – Part Two (Live)", compactVideoTitle("Quest – Part Two (Live) [HD]", "Another Artist"))
    }
}
