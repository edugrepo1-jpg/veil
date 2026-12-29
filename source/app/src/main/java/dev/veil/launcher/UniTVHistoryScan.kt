package dev.veil.launcher

internal enum class HistoryReadResult { READ_NEXT, PARTIAL, COMPLETE }

internal fun historyReadResult(
    reportedTotal: Int,
    uniqueTitles: Int,
    repeatedPages: Int,
    scrollAttempts: Int,
): HistoryReadResult = when {
    reportedTotal > 0 && uniqueTitles == reportedTotal -> HistoryReadResult.COMPLETE
    // A repeated page can also mean that the scroll failed. Only a matching total authorizes deletion.
    repeatedPages >= 2 || scrollAttempts >= 40 -> HistoryReadResult.PARTIAL
    else -> HistoryReadResult.READ_NEXT
}
