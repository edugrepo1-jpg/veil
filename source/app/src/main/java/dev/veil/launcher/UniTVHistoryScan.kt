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

internal fun episodeAtMarker(marker: Int, numberedCenters: List<Pair<Int, Int>>): Int? {
    val ordered = numberedCenters.distinct().sortedBy { it.first }
    val steps = ordered.zipWithNext().mapNotNull { (left, right) ->
        val spacing = (right.second - left.second).toDouble() / (right.first - left.first)
        spacing.takeIf { it >= 4.0 && it.isFinite() }
    }.sorted()
    if (steps.isEmpty()) return null
    val step = steps[steps.size / 2]
    val possible = ordered.map { (number, center) ->
        val distance = (marker - center) / step
        val slots = kotlin.math.round(distance).toInt()
        if (kotlin.math.abs(distance - slots) >= 0.22) return null
        number + slots
    }.distinct()
    return possible.singleOrNull()?.takeIf { it > 0 }
}
