package dev.veil.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class UniTVHistoryScanTest {
    @Test fun repeatedPageWithMissingTitlesDoesNotReplaceHistory() {
        assertEquals(HistoryReadResult.PARTIAL, historyReadResult(64, 12, 2, 2))
        assertEquals(HistoryReadResult.PARTIAL, historyReadResult(-1, 12, 2, 3))
    }

    @Test fun allReportedTitlesAreRequiredToReplaceHistory() {
        assertEquals(HistoryReadResult.COMPLETE, historyReadResult(64, 64, 0, 10))
        assertEquals(HistoryReadResult.PARTIAL, historyReadResult(64, 62, 2, 10))
        assertEquals(HistoryReadResult.PARTIAL, historyReadResult(64, 62, 0, 40))
        assertEquals(HistoryReadResult.READ_NEXT, historyReadResult(64, 62, 1, 10))
    }
}
