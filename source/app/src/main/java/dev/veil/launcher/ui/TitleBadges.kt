@file:OptIn(ExperimentalTextApi::class, ExperimentalTvMaterial3Api::class)

package dev.veil.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/** Diameter of the TMDB rating badge on the "Onde assistir" metadata line. */
private val TmdbBadgeSize = 22.dp

// Badge geometry as fractions of its diameter (from the approved 22 dp reference).
private const val DiscRadius = 0.4975f       // 0.995 R: the dark disc, everything else stays inside it
private const val BandIn = 0.403f            // 0.806 R: inner edge of the progress band
private const val BandOut = 0.448f           // 0.896 R: outer edge of the progress band
private const val BandMid = (BandIn + BandOut) / 2f
private const val BandWidth = BandOut - BandIn
private const val BorderFraction = 0.0045f   // hairline around the disc; at least 1 px
private const val DigitsSizeFraction = 0.295f  // "84" font size / diameter (ink ≈ 22% of the diameter)
private const val PercentSizeFraction = 0.44f  // "%" font size / digits font size
private const val TextGapFraction = 0.014f   // gap between the digits and "%"
private const val PercentTopNudgeFraction = 0.003f
private const val DigitCapHeight = 0.759f    // Manrope ExtraBold digit ink height / font size
private const val DiscAlpha = 0.90f
private const val BorderAlpha = 0.20f

/** Fixed disc colour of the badge (#121922 at 90%), the same for every title. */
private val TmdbDisc = Color(0xFF121922)

/**
 * TMDB rating badge for the "Onde assistir" metadata line (22 dp): a dark disc with a thin white hairline, a
 * muted track and a round-capped progress arc (starts at 12 o'clock, clockwise) in [accent]'s hue with a soft
 * glow clipped to the disc, plus the percentage inside ("84" ExtraBold and a smaller, raised "%"). [accent] is
 * the title's colour (read from its backdrop, or the theme accent), so the arc, glow and track follow the
 * film; the disc and hairline stay fixed. Reads as "Avaliação TMDB 84 por cento" for accessibility.
 */
@Composable
internal fun TmdbBadge(
    percent: Int,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val pct = percent.coerceIn(0, 100)
    val arc = remember(accent) { ringArc(accent) }
    val track = remember(accent) { ringTrack(accent) }

    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val digitsStyle = remember(density) {
        TextStyle(
            fontFamily = Manrope,
            fontWeight = FontWeight.ExtraBold,
            fontSize = with(density) { (TmdbBadgeSize * DigitsSizeFraction).toSp() },
            letterSpacing = 0.sp,
        )
    }
    val percentStyle = remember(digitsStyle, density) {
        digitsStyle.copy(
            fontSize = with(density) {
                (TmdbBadgeSize * DigitsSizeFraction * PercentSizeFraction).toSp()
            },
        )
    }
    val digitsLayout = remember(measurer, digitsStyle, pct) {
        measurer.measure(pct.toString(), digitsStyle, maxLines = 1, softWrap = false)
    }
    val percentLayout = remember(measurer, percentStyle) {
        measurer.measure("%", percentStyle, maxLines = 1, softWrap = false)
    }

    Canvas(
        modifier = modifier.size(TmdbBadgeSize).clearAndSetSemantics {
            contentDescription = "Avaliação TMDB $pct por cento"
        },
    ) {
        val d = size.minDimension
        if (d <= 0f) return@Canvas
        val r = d / 2f
        val c = center
        val arcWidth = BandWidth * d
        val arcRadius = BandMid * d
        val sweep = 360f * pct / 100f
        val full = pct >= 100

        // Dark translucent disc; the glow is clipped to it so nothing leaks past the hairline.
        drawCircle(color = TmdbDisc.copy(alpha = DiscAlpha), radius = DiscRadius * d, center = c)

        // Track: the accent's hue, dark and muted (96% over the dark disc, as in the reference).
        drawCircle(color = track, radius = arcRadius, center = c, alpha = 0.96f, style = Stroke(width = arcWidth))

        if (pct > 0) {
            val discPath = Path().apply {
                addOval(Rect(c.x - DiscRadius * d, c.y - DiscRadius * d, c.x + DiscRadius * d, c.y + DiscRadius * d))
            }
            clipPath(discPath) {
                // Soft glow in two layers (wide → tight), approximated by wider, fainter strokes of the arc and
                // clipped to the disc so nothing leaks past the hairline.
                drawRingArc(arc, c, arcRadius, arcWidth + 0.165f * d, sweep, full, 0.035f)
                drawRingArc(arc, c, arcRadius, arcWidth + 0.080f * d, sweep, full, 0.140f)
            }
            drawRingArc(arc, c, arcRadius, arcWidth, sweep, full, 1f)
        }

        // Thin white hairline on the outer edge.
        val borderWidth = max(1f, BorderFraction * d)
        drawCircle(
            color = Color.White,
            radius = r - borderWidth / 2f,
            center = c,
            alpha = BorderAlpha,
            style = Stroke(width = borderWidth),
        )

        // Percentage: bold digits centred on the disc, "%" smaller with its top aligned to the digits' top.
        val digitsCap = DigitCapHeight * digitsStyle.fontSize.toPx()
        val percentCap = DigitCapHeight * percentStyle.fontSize.toPx()
        val gap = TextGapFraction * d
        val digitsWidth = digitsLayout.size.width.toFloat()
        val percentWidth = percentLayout.size.width.toFloat()
        val startX = c.x - (digitsWidth + gap + percentWidth) / 2f
        val inkTop = c.y - digitsCap / 2f
        drawText(
            textLayoutResult = digitsLayout,
            color = Color.White,
            topLeft = Offset(startX, inkTop - (digitsLayout.firstBaseline - digitsCap)),
        )
        drawText(
            textLayoutResult = percentLayout,
            color = Color.White,
            topLeft = Offset(
                startX + digitsWidth + gap,
                (inkTop - PercentTopNudgeFraction * d) - (percentLayout.firstBaseline - percentCap),
            ),
        )
    }
}

/** One arc layer of the badge: a full ring at 100% (round caps would pile up at 12 o'clock), else a round-capped arc. */
private fun DrawScope.drawRingArc(
    color: Color,
    center: Offset,
    radius: Float,
    width: Float,
    sweep: Float,
    full: Boolean,
    alpha: Float,
) {
    if (full) {
        drawCircle(color = color, radius = radius, center = center, alpha = alpha, style = Stroke(width = width))
    } else {
        drawArc(
            color = color,
            startAngle = -90f,
            sweepAngle = sweep,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2f, radius * 2f),
            alpha = alpha,
            style = Stroke(width = width, cap = StrokeCap.Round),
        )
    }
}

/** HSV (hue 0..360, saturation 0..1, value 0..1) of a Compose colour, quantized like [ArtColor]. */
private fun accentHsv(accent: Color): FloatArray {
    val hsv = FloatArray(3)
    val rgb = android.graphics.Color.rgb(
        (accent.red * 255f).roundToInt().coerceIn(0, 255),
        (accent.green * 255f).roundToInt().coerceIn(0, 255),
        (accent.blue * 255f).roundToInt().coerceIn(0, 255),
    )
    android.graphics.Color.colorToHSV(rgb, hsv)
    return hsv
}

/** Arc and glow colour: the accent's hue, vivid and bright (S 0.64–0.82, V 0.92). */
private fun ringArc(accent: Color): Color {
    val hsv = accentHsv(accent)
    hsv[1] = (hsv[1] + 0.14f).coerceIn(0.64f, 0.82f)
    hsv[2] = 0.92f
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/** Track colour: the accent's hue, dark and muted (S 0.34, V 0.25). */
private fun ringTrack(accent: Color): Color {
    val hsv = accentHsv(accent)
    hsv[1] = 0.34f
    hsv[2] = 0.25f
    return Color(android.graphics.Color.HSVToColor(hsv))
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
