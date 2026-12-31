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

private val episodeStatus = Regex("""^S\s*(\d+)\s*[-–]\s*E\s*(\d+)$""", RegexOption.IGNORE_CASE)

internal fun readUniTvEpisode(status: String?): Pair<Int, Int>? {
    val match = episodeStatus.matchEntire(status.orEmpty().replace('\u00a0', ' ').trim()) ?: return null
    val season = match.groupValues[1].toIntOrNull() ?: return null
    val episode = match.groupValues[2].toIntOrNull() ?: return null
    return (season to episode).takeIf { season > 0 && episode > 0 }
}

internal fun episodeAt(activeIndex: Int, numbers: List<Pair<Int, Int>>): Int? =
    numbers.map { (index, number) -> number + activeIndex - index }.distinct()
        .singleOrNull()?.takeIf { it > 0 }
