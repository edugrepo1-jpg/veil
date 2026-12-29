package dev.veil.launcher.data

import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

internal object NetflixHistory {
    const val MAX_BYTES = 2 * 1024 * 1024
    private const val MAX_ITEMS = 80
    private val seasonPattern = Regex(
        """:\s*(?:(?:Season|Temporada)\s+(\d+)|Limited Series|Minissérie)\s*:\s*""",
        RegexOption.IGNORE_CASE,
    )
    private val episodePattern = Regex("""^(?:Episode|Episódio)\s+(\d+)\b""", RegexOption.IGNORE_CASE)

    fun parse(csv: String): List<LocalItem>? {
        val text = csv.removePrefix("\uFEFF")
        val delimiter = listOf(',', ';').firstOrNull { candidate ->
            val header = readRows(text, candidate, headerOnly = true)?.firstOrNull()?.let(::columnNames)
                ?: return@firstOrNull false
            header.any { it == "title" || it == "título" } && header.any { it == "date" || it == "data" }
        } ?: return null
        val rows = readRows(text, delimiter)?.iterator() ?: return null
        val columns = columnNames(rows.next())
        val titleColumn = columns.indexOfFirst { it == "title" || it == "título" }
        val dateColumn = columns.indexOfFirst { it == "date" || it == "data" }
        val datePatterns = if (columns[dateColumn] == "data") listOf("d/M/uuuu", "d/M/uu")
            else listOf("M/d/uuuu", "M/d/uu")
        val dateFormats = datePatterns.map {
            DateTimeFormatter.ofPattern(it, Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)
        } + DateTimeFormatter.ISO_LOCAL_DATE
        val newest = LinkedHashMap<String, LocalItem>()
        var rowIndex = 0
        for (row in rows) {
            val rawTitle = row.getOrNull(titleColumn)?.trim()?.takeIf { it.length in 1..500 } ?: continue
            val rawDate = row.getOrNull(dateColumn)?.trim() ?: continue
            val date = dateFormats.firstNotNullOfOrNull { format ->
                runCatching { LocalDate.parse(rawDate, format) }.getOrNull()
            } ?: continue
            val season = seasonPattern.find(rawTitle)
            val title = season?.let { rawTitle.take(it.range.first).trim() } ?: rawTitle
            if (title.isBlank()) continue
            val episodeTitle = season?.let { rawTitle.substring(it.range.last + 1).trim().ifEmpty { null } }
            val episode = episodeTitle?.let { episodePattern.find(it)?.groupValues?.get(1)?.toIntOrNull() } ?: 0
            val id = (if (season == null) "movie:" else "series:") + title.lowercase(Locale.ROOT)
            // The export lists newest views first. Keep that order when dates have no time of day.
            val watched = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli() - rowIndex++
            val previous = newest[id]
            if (previous != null && previous.sortTime >= watched) continue
            newest[id] = LocalItem(
                source = Sources.NETFLIX, id = id, title = title, isMovie = season == null,
                season = season?.groupValues?.get(1)?.toIntOrNull() ?: 0,
                episode = episode, episodeTitle = episodeTitle, sortTime = watched, updatedAt = watched,
            )
        }
        return newest.values.sortedByDescending { it.sortTime }.take(MAX_ITEMS)
            .takeIf { it.isNotEmpty() }?.map(LocalWatch::netflixLine)
    }

    private fun columnNames(row: List<String>): List<String> =
        row.map { it.trim().lowercase(Locale.ROOT) }

    private fun readRows(text: String, delimiter: Char, headerOnly: Boolean = false): List<List<String>>? {
        val rows = mutableListOf<List<String>>()
        val row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var closedQuote = false
        var index = 0
        while (index < text.length) {
            val ch = text[index++]
            when {
                quoted && ch == '"' && text.getOrNull(index) == '"' -> {
                    field.append('"')
                    index++
                }
                quoted && ch == '"' -> {
                    quoted = false
                    closedQuote = true
                }
                quoted -> field.append(ch)
                ch == delimiter || ch == '\n' || ch == '\r' -> {
                    if (row.size >= 8) return null
                    row.add(field.toString())
                    field.clear()
                    closedQuote = false
                    if (ch != delimiter) {
                        if (ch == '\r' && text.getOrNull(index) == '\n') index++
                        if (rows.size >= 100_000) return null
                        if (row.any { it.isNotBlank() }) {
                            rows.add(row.toList())
                            if (headerOnly) return rows
                        }
                        row.clear()
                    }
                }
                closedQuote -> return null
                ch == '"' && field.isEmpty() -> quoted = true
                ch == '"' -> return null
                else -> field.append(ch)
            }
        }
        if (quoted) return null
        if (closedQuote || field.isNotEmpty() || row.isNotEmpty()) rows.add(row + field.toString())
        return rows
    }
}
