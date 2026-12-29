@file:OptIn(ExperimentalTvMaterial3Api::class)

package dev.veil.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import java.util.Locale

/** TMDB's rating colours: dark green track, bright green arc. */
private val TmdbTrack = Color(0xFF193A2D)
private val TmdbArc = Color(0xFF54DB9C)

/**
 * TMDB-style percentage ring: dark green disc, bright green arc proportional to [percent] (0..100) and the
 * percentage in the middle. Plain Canvas (one disc + one arc), no animation; reads as "Avaliação TMDB 79 por
 * cento" for accessibility.
 */
@Composable
internal fun RatingRing(
    percent: Int,
    size: Dp,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    trackColor: Color = TmdbTrack,
    arcColor: Color = TmdbArc,
    textColor: Color = Veil.Text,
) {
    val pct = percent.coerceIn(0, 100)
    Box(
        modifier.size(size).clearAndSetSemantics { contentDescription = "Avaliação TMDB $pct por cento" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val side = this.size.minDimension
            val stroke = 2.dp.toPx().coerceAtMost(side * 0.15f)
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val radius = (side - stroke) / 2f
            if (radius <= 0f) return@Canvas
            drawCircle(color = trackColor, radius = radius, center = center, style = Stroke(width = stroke))
            if (pct > 0) {
                drawArc(
                    color = arcColor,
                    startAngle = -90f,
                    sweepAngle = 360f * (pct / 100f),
                    useCenter = false,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = Size(radius * 2f, radius * 2f),
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        Text(
            "$pct%",
            fontSize = fontSize,
            lineHeight = fontSize,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.2).sp,
            color = textColor,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.clearAndSetSemantics { },
        )
    }
}

/**
 * [RatingRing] with the required textual "TMDB" credit beside it. Compact (24 dp ring) in every screen that
 * uses it today: the Home hero and the "Onde assistir" detail panel. The larger 36 dp ring (non-compact) is
 * kept for a larger header layout that no screen uses at the moment.
 */
@Composable
internal fun TmdbScore(
    percent: Int,
    modifier: Modifier = Modifier,
    compact: Boolean = true,
) {
    val pct = percent.coerceIn(0, 100)
    val shape = RoundedCornerShape(50)
    Row(
        modifier.clearAndSetSemantics { contentDescription = "Avaliação TMDB $pct por cento" }
            .clip(shape)
            .background(Veil.GlassStrong)
            .border(1.dp, Veil.Line, shape)
            .padding(start = 3.dp, end = 6.dp, top = 1.dp, bottom = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        RatingRing(
            percent = pct,
            size = if (compact) 24.dp else 36.dp,
            fontSize = if (!compact) 11.sp else if (pct == 100) 8.sp else 9.5.sp,
        )
        Text(
            "TMDB",
            fontSize = if (compact) 8.5.sp else 11.sp,
            lineHeight = if (compact) 10.5.sp else 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = Veil.Text.copy(alpha = 0.78f),
            maxLines = 1,
        )
    }
}

/**
 * TMDB's age rating in a small light-bordered square ("[10]", "[L]", "[PG-13]" widens naturally) followed by
 * the genres joined with " · ". Emits nothing when both are missing. Reads as "Classificação 10, gêneros …".
 */
@Composable
internal fun CertificationGenresRow(
    certification: String?,
    genres: List<String>,
    modifier: Modifier = Modifier,
) {
    val cert = certification?.trim()?.takeIf { it.isNotEmpty() }?.uppercase(Locale.ROOT)
    val names = genres.map { it.trim() }.filter { it.isNotEmpty() }
    if (cert == null && names.isEmpty()) return
    val description = when {
        cert != null && names.isNotEmpty() -> "Classificação $cert, gêneros ${names.joinToString(", ")}"
        cert != null -> "Classificação $cert"
        else -> "Gêneros: ${names.joinToString(", ")}"
    }
    Row(
        modifier.clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (cert != null) {
            Box(
                Modifier
                    .border(1.dp, Veil.Text.copy(alpha = 0.5f), RoundedCornerShape(3.dp))
                    .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
                    .padding(horizontal = 4.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    cert,
                    fontSize = 9.5.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Veil.Text.copy(alpha = 0.9f),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        if (names.isNotEmpty()) {
            Text(
                names.joinToString(" · "),
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Medium,
                color = Veil.Text.copy(alpha = 0.86f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

/**
 * The "Onde assistir" metadata line: year followed by the age-rating square and the genres, e.g.
 * "2023 · [10] Sci-Fi & Fantasy · Action & Adventure". Emits nothing when all three are missing; reads as one
 * sentence for accessibility.
 */
@Composable
internal fun MetaLine(
    year: String?,
    certification: String?,
    genres: List<String>,
    modifier: Modifier = Modifier,
) {
    val yr = year?.trim()?.takeIf { it.isNotEmpty() }
    val cert = certification?.trim()?.takeIf { it.isNotEmpty() }?.uppercase(Locale.ROOT)
    val names = genres.map { it.trim() }.filter { it.isNotEmpty() }
    if (yr == null && cert == null && names.isEmpty()) return
    val description = buildList {
        if (yr != null) add(yr)
        if (cert != null) add("Classificação $cert")
        if (names.isNotEmpty()) add("gêneros ${names.joinToString(", ")}")
    }.joinToString(", ")
    Row(
        modifier.clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (yr != null) {
            Text(
                yr,
                fontSize = 12.5.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = Veil.Text.copy(alpha = 0.92f),
                maxLines = 1,
            )
        }
        if (yr != null && (cert != null || names.isNotEmpty())) {
            Text("·", fontSize = 12.5.sp, lineHeight = 15.sp, color = Veil.Text.copy(alpha = 0.55f))
        }
        CertificationGenresRow(certification = cert, genres = names)
    }
}
