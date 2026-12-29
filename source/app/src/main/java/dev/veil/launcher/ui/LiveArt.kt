package dev.veil.launcher.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import dev.veil.launcher.R

/**
 * Artwork of a live channel: a dark three-stop vertical gradient tinted with the brand colour plus a soft
 * glow in the top-right corner. Pure colours — no bitmaps, no blur, so every tile costs one cheap draw pass
 * on the Mi Box (and nothing animates in `lite` mode).
 */
data class LiveLook(val top: Color, val mid: Color, val bottom: Color, val spot: Color)

private fun look(top: Long, mid: Long, bottom: Long, spot: Long) =
    LiveLook(Color(top), Color(mid), Color(bottom), Color(spot))

// Dark palettes per brand id (from LiveCatalog's brand rules). Unknown brands fall back to their category hue.
private val BRAND_LOOKS: Map<String, LiveLook> = mapOf(
    // Abertos / emissoras
    "globo" to look(0xFF1B4FA8, 0xFF12357A, 0xFF0A1B3F, 0xFF4D8DFF),
    "globonews" to look(0xFF2B4C9B, 0xFF16295A, 0xFF0A1226, 0xFF6FA0FF),
    "globoplay" to look(0xFFC2412D, 0xFF7A1F1B, 0xFF2B0B0A, 0xFFFF7A59),
    "ge" to look(0xFF1F7A3A, 0xFF124A26, 0xFF081F11, 0xFF3DDC84),
    "sbt" to look(0xFF7A1FA2, 0xFF4B1568, 0xFF1E0A2E, 0xFFE040FB),
    "sbtnews" to look(0xFF9C1F3C, 0xFF5E1224, 0xFF260810, 0xFFFF4D6D),
    "record" to look(0xFFA3261B, 0xFF5C1510, 0xFF240907, 0xFFFF5A47),
    "recordnews" to look(0xFF8E1E2E, 0xFF4D1019, 0xFF1E070A, 0xFFFF4D5E),
    "band" to look(0xFF234B9E, 0xFF132B63, 0xFF081534, 0xFF4F8CFF),
    "bandnews" to look(0xFF1B3D7A, 0xFF0F2449, 0xFF071226, 0xFF4FA3FF),
    "bandsports" to look(0xFF1D3F8C, 0xFF102455, 0xFF07112B, 0xFF5C8DFF),
    "redetv" to look(0xFF8A2B6B, 0xFF4E163C, 0xFF1F0818, 0xFFFF5CA8),
    "cultura" to look(0xFF5B2E91, 0xFF341A57, 0xFF160A28, 0xFFA97BFF),
    "tvbrasil" to look(0xFF1F5E8E, 0xFF123A5A, 0xFF081B2C, 0xFF4FB3FF),
    // Esportes
    "sportv" to look(0xFF143A8C, 0xFF0C2357, 0xFF060F2B, 0xFF3F7BFF),
    "premiere" to look(0xFF0F4C5C, 0xFF0A2C36, 0xFF04141B, 0xFF29C7D6),
    "combate" to look(0xFF9C2B1B, 0xFF54160D, 0xFF220805, 0xFFFF6B3D),
    "ufc" to look(0xFF8C1B1B, 0xFF4D0E0E, 0xFF1F0505, 0xFFFF3B3B),
    "f1" to look(0xFFB3122B, 0xFF640A18, 0xFF28040A, 0xFFFF2D55),
    "cazetv" to look(0xFFC25A1A, 0xFF6B2F0C, 0xFF2B1204, 0xFFFF9A3D),
    "dazn" to look(0xFF5A4A12, 0xFF322909, 0xFF141004, 0xFFF5D442),
    "sporttv" to look(0xFF0F5E4A, 0xFF093528, 0xFF041712, 0xFF2ED3A3),
    "eurosport" to look(0xFF1C3F8F, 0xFF102557, 0xFF08122B, 0xFF4D7CFF),
    "foxfs" to look(0xFF243B6B, 0xFF142347, 0xFF080F21, 0xFF5C8DFF),
    "cbs" to look(0xFF1F4E8C, 0xFF10294D, 0xFF071324, 0xFF66A9FF),
    "nba" to look(0xFF8F1D2E, 0xFF4F0F1A, 0xFF1F0509, 0xFFFF3D5A),
    "nfl" to look(0xFF1F3D7A, 0xFF10214A, 0xFF070F24, 0xFF4D7CFF),
    "golfchannel" to look(0xFF1F5E3A, 0xFF103422, 0xFF061710, 0xFF34D399),
    "redbull" to look(0xFF1B3F8F, 0xFF0F2357, 0xFF07102B, 0xFF4D8DFF),
    "sporting" to look(0xFF0E6B3A, 0xFF083B20, 0xFF03170D, 0xFF2EE07A),
    "benfica" to look(0xFFA3241B, 0xFF5C120E, 0xFF240706, 0xFFFF4D3D),
    "lnf" to look(0xFF5C3A1A, 0xFF331F0E, 0xFF150C05, 0xFFE0A15C),
    "xsports" to look(0xFF8C1F2E, 0xFF4D1019, 0xFF1E070A, 0xFFFF4D6D),
    "esports" to look(0xFF3A2A8C, 0xFF1F1552, 0xFF0C0824, 0xFF8C7BFF),
    "copinha" to look(0xFF1F6B3A, 0xFF103A20, 0xFF06170D, 0xFF3DDC84),
    "terceirona" to look(0xFF5C4A1A, 0xFF33290E, 0xFF150F05, 0xFFE0C15C),
    "goat" to look(0xFF3A2E1F, 0xFF1F180F, 0xFF0C0A06, 0xFFE0B15C),
    // Documentários
    "discovery" to look(0xFF0F5E5E, 0xFF083434, 0xFF041616, 0xFF2ED3C3),
    "discoverykids" to look(0xFF1B7A5E, 0xFF0F4434, 0xFF061C15, 0xFF3DE0A8),
    "history" to look(0xFF5C431F, 0xFF33240F, 0xFF150E06, 0xFFE0B15C),
    "h2" to look(0xFF3F3A5C, 0xFF231F33, 0xFF0E0C15, 0xFFA99BE0),
    "natgeo" to look(0xFF5C4A12, 0xFF332807, 0xFF151003, 0xFFF5D442),
    "animalplanet" to look(0xFF1F5E2E, 0xFF10341A, 0xFF06170B, 0xFF4DE07A),
    "tlc" to look(0xFF8C1F4A, 0xFF4D1029, 0xFF1E0710, 0xFFFF5C9B),
    "id" to look(0xFF3A1F4A, 0xFF1F1030, 0xFF0C0714, 0xFFC77BFF),
    "foodnetwork" to look(0xFF8C3A1F, 0xFF4D1F10, 0xFF1E0C07, 0xFFFF8A5C),
    "hgtv" to look(0xFF1F6B5E, 0xFF103A33, 0xFF061715, 0xFF3DE0C9),
    // Infantil
    "cartoon" to look(0xFFB83A1F, 0xFF66200F, 0xFF290C06, 0xFFFF7A3D),
    "cartoonito" to look(0xFFB33A7A, 0xFF641F43, 0xFF280C1B, 0xFFFF6BB5),
    "gloob" to look(0xFFC28012, 0xFF6B4708, 0xFF2B1D04, 0xFFFFC23D),
    "gloobinho" to look(0xFFC2A01F, 0xFF6B590F, 0xFF2B2406, 0xFFFFE04D),
    "nicktoons" to look(0xFFC2601F, 0xFF6B350F, 0xFF2B1506, 0xFFFF9A3D),
    "dreamworks" to look(0xFF2E3A8C, 0xFF191F52, 0xFF0A0D24, 0xFF6B7BFF),
    "tooncast" to look(0xFF5C2E8C, 0xFF331A52, 0xFF150A24, 0xFFA97BFF),
    "disney" to look(0xFF1F3F8C, 0xFF102352, 0xFF071024, 0xFF5C8DFF),
    "dragonball" to look(0xFFC26A1F, 0xFF6B3A0F, 0xFF2B1706, 0xFFFFB03D),
    "raritimbum" to look(0xFFA8401F, 0xFF5C220F, 0xFF260D06, 0xFFFF8A5C),
    // Filmes e séries
    "telecine" to look(0xFF5C1F8C, 0xFF33104D, 0xFF150721, 0xFFB67BFF),
    "hbomax" to look(0xFF2A1F8C, 0xFF171052, 0xFF090724, 0xFF7B6BFF),
    "hbo" to look(0xFF2E255C, 0xFF1A1436, 0xFF0A081A, 0xFF9C8CFF),
    "tnt" to look(0xFF8C1F1F, 0xFF4D1010, 0xFF1E0606, 0xFFFF5C5C),
    "megapix" to look(0xFF7A1F5C, 0xFF431032, 0xFF1B0714, 0xFFFF5CB5),
    "space" to look(0xFF1F3A5C, 0xFF102033, 0xFF070E17, 0xFF5C9BE0),
    "axn" to look(0xFF8C2E1F, 0xFF4D180F, 0xFF1E0A06, 0xFFFF7A4D),
    "warner" to look(0xFF1F3A8C, 0xFF102052, 0xFF070E24, 0xFF5C8DFF),
    "sony" to look(0xFF33363F, 0xFF1E2026, 0xFF0B0C10, 0xFFC7CEDA),
    "universal" to look(0xFF1F3A6B, 0xFF102043, 0xFF070F21, 0xFF5C9BFF),
    "studiouniversal" to look(0xFF2E2E6B, 0xFF191943, 0xFF0A0A21, 0xFF8C8CFF),
    "cinemax" to look(0xFF7A1F1F, 0xFF431010, 0xFF1B0606, 0xFFFF6B5C),
    "paramount" to look(0xFF1F4A9C, 0xFF102A5C, 0xFF07152B, 0xFF5C9BFF),
    "primevideo" to look(0xFF12608C, 0xFF0A3652, 0xFF041724, 0xFF3DB5FF),
    "netflix" to look(0xFF8C0F14, 0xFF4D080B, 0xFF1E0304, 0xFFFF2D3D),
    "appletv" to look(0xFF2E2E33, 0xFF19191C, 0xFF0A0A0C, 0xFFC7C7D1),
    "canalbrasil" to look(0xFF4A5E1F, 0xFF293310, 0xFF111506, 0xFFB8E05C),
    "amc" to look(0xFF5C1F2E, 0xFF33101A, 0xFF15070B, 0xFFFF5C7B),
    "tcm" to look(0xFF6B4A1F, 0xFF3A280F, 0xFF170F06, 0xFFE0B15C),
    "curta" to look(0xFF1F5E4A, 0xFF103429, 0xFF061711, 0xFF3DE0B5),
    "lifetime" to look(0xFF8C1F5C, 0xFF4D1033, 0xFF1E0714, 0xFFFF5CB5),
    "filmarts" to look(0xFF3A2E5C, 0xFF1F1933, 0xFF0C0A15, 0xFFA99BE0),
    "usa" to look(0xFF1F3A6B, 0xFF102043, 0xFF070F21, 0xFF5C9BFF),
    // Notícias
    "cnn" to look(0xFFB3121B, 0xFF640A0F, 0xFF280408, 0xFFFF2D3D),
    "jovempan" to look(0xFFB37A12, 0xFF64430A, 0xFF281B04, 0xFFFFC23D),
    "bbc" to look(0xFF6B1F1F, 0xFF3A1010, 0xFF170606, 0xFFFF4D6B),
    "bloomberg" to look(0xFF1F2E4A, 0xFF101829, 0xFF070B12, 0xFF5C8DFF),
    "cnbc" to look(0xFF1F3A6B, 0xFF102043, 0xFF070F21, 0xFF5C9BFF),
    "timesbrasil" to look(0xFF2E4A8C, 0xFF182852, 0xFF0A1024, 0xFF6B9BFF),
    "abc" to look(0xFF33363F, 0xFF1C1E26, 0xFF0B0C10, 0xFFC7CEDA),
    "tvt" to look(0xFF5C1F4A, 0xFF33102A, 0xFF150712, 0xFFFF5CB5),
    "veja" to look(0xFF8C1F1F, 0xFF4D1010, 0xFF1E0606, 0xFFFF5C5C),
    // Variedades
    "multishow" to look(0xFFB33A4A, 0xFF641F29, 0xFF280C10, 0xFFFF6B7B),
    "gnt" to look(0xFF8C1F6B, 0xFF4D103B, 0xFF1E0716, 0xFFFF5CB5),
    "bis" to look(0xFF1F5E8C, 0xFF103652, 0xFF071724, 0xFF4DB5FF),
    "off" to look(0xFF1F4A33, 0xFF10291C, 0xFF07120C, 0xFF4DE08C),
    "woohoo" to look(0xFF8C1F8C, 0xFF4D104D, 0xFF1E071E, 0xFFFF5CFF),
    "dumdum" to look(0xFFB34A6B, 0xFF64293B, 0xFF281018, 0xFFFF7BA3),
    "aande" to look(0xFF6B1F1F, 0xFF3A1010, 0xFF170606, 0xFFFF5C5C),
    "ee" to look(0xFFB31F2E, 0xFF640F19, 0xFF28060A, 0xFFFF4D6B),
    "arte1" to look(0xFF3A1F8C, 0xFF1F1052, 0xFF0C0724, 0xFF8C6BFF),
    "saborarte" to look(0xFFB35A1F, 0xFF642F0F, 0xFF281306, 0xFFFF9A4D),
    "canalrural" to look(0xFF1F5E2E, 0xFF10341A, 0xFF06170B, 0xFF4DE07A),
    "agromais" to look(0xFF5E6B1F, 0xFF343B0F, 0xFF151806, 0xFFB8E04D),
    "agro" to look(0xFF4A5E1F, 0xFF293310, 0xFF111506, 0xFF9BE05C),
    "canaldoboi" to look(0xFF5C431F, 0xFF33240F, 0xFF150C07, 0xFFE0B15C),
    "terraviva" to look(0xFF2E6B1F, 0xFF193B0F, 0xFF0A1806, 0xFF6BE05C),
    "climatempo" to look(0xFF1F5E8C, 0xFF103652, 0xFF071724, 0xFF4DC2FF),
    "fish" to look(0xFF1F5E6B, 0xFF10343B, 0xFF071618, 0xFF3DD0E0),
    "modoviagem" to look(0xFF1F4A8C, 0xFF102952, 0xFF071124, 0xFF4D9BFF),
    "travelbox" to look(0xFF1F6B6B, 0xFF103B3B, 0xFF071818, 0xFF3DE0E0),
    "primebox" to look(0xFF3A2E8C, 0xFF1F1952, 0xFF0C0A24, 0xFF7B6BFF),
    "musicbox" to look(0xFF8C1F6B, 0xFF4D103B, 0xFF1E0716, 0xFFFF5CB5),
    "kpop" to look(0xFFB31F8C, 0xFF640F4D, 0xFF28061F, 0xFFFF5CC9),
    "fashion" to look(0xFF5C4A1F, 0xFF33280F, 0xFF150F06, 0xFFE0C15C),
    "playtv" to look(0xFF5C2E8C, 0xFF331A52, 0xFF150A24, 0xFFB67BFF),
    "dog" to look(0xFF6B5E1F, 0xFF3A330F, 0xFF171506, 0xFFE0D05C),
    "destaque" to look(0xFF8C2E1F, 0xFF4D180F, 0xFF1E0A06, 0xFFFF7A4D),
    "markket" to look(0xFF1F5E4A, 0xFF103429, 0xFF061711, 0xFF3DE0B5),
    "rbi" to look(0xFF2E4A5C, 0xFF182833, 0xFF0A1015, 0xFF6BB5D0),
    // Regionais (não afiliadas Globo)
    "tve" to look(0xFF1F5E8C, 0xFF103652, 0xFF071724, 0xFF4DB5FF),
    "redeminas" to look(0xFF6B1F2E, 0xFF3A1019, 0xFF17060A, 0xFFFF5C7B),
    "redesuper" to look(0xFF1F5E4A, 0xFF103429, 0xFF061711, 0xFF3DE0B5),
    "redemassa" to look(0xFF1B4A8C, 0xFF0F2D5E, 0xFF081733, 0xFF5C9BFF),
    "rbatv" to look(0xFF1F3A8C, 0xFF102052, 0xFF070E24, 0xFF5C8DFF),
    "thband" to look(0xFF8C2E5C, 0xFF4D1833, 0xFF1E0A14, 0xFFFF5CB5),
    "thathi" to look(0xFF5C2E8C, 0xFF331A52, 0xFF150A24, 0xFFB67BFF),
    "tvcarioca" to look(0xFF1F5E6B, 0xFF10343B, 0xFF071618, 0xFF3DD0E0),
    // Internacionais
    "rtp" to look(0xFF1F5E4A, 0xFF103429, 0xFF061711, 0xFF3DE0B5),
    "tvi" to look(0xFF1F4A8C, 0xFF102952, 0xFF071124, 0xFF5C9BFF),
    "nhk" to look(0xFF1F3A6B, 0xFF102043, 0xFF070F21, 0xFF5C9BFF),
    "tv5" to look(0xFF2E4A8C, 0xFF182852, 0xFF0A1024, 0xFF6B9BFF),
    "canal11" to look(0xFFB3561F, 0xFF642F0F, 0xFF281306, 0xFFFF9A4D),
    "porto" to look(0xFF1F5E6B, 0xFF10343B, 0xFF071618, 0xFF3DD0E0),
    "rai" to look(0xFF1F3A8C, 0xFF102052, 0xFF070E24, 0xFF5C8DFF),
    "tvcine" to look(0xFF5C1F8C, 0xFF33104D, 0xFF150721, 0xFFB67BFF),
)

// Globo affiliates share the network's deep blue, with a slight per-station variation.
private val AFFILIATE_BRANDS: Set<String> = setOf(
    "eptv", "rpc", "nsc", "intertv", "amazonica", "tvtem", "tvmorena", "tvcentroamerica",
    "tvanhanguera", "tvliberal", "tvalterosa", "tvasabranca", "tvclube", "tvverdesmares", "rbs", "tvbahia",
)
private val AFFILIATE_LOOKS: List<LiveLook> = listOf(
    look(0xFF1D4E9E, 0xFF123268, 0xFF091838, 0xFF5A97FF),
    look(0xFF1B4A8C, 0xFF0F2D5E, 0xFF081733, 0xFF5C9BFF),
    look(0xFF234E96, 0xFF143063, 0xFF091A38, 0xFF6BA5FF),
)

// Hue of the fallback gradient per category (unbranded channels and brands without a palette).
private val CAT_HUE: Map<LiveCat, Float> = mapOf(
    LiveCat.ABERTOS to 210f,
    LiveCat.ESPORTES to 148f,
    LiveCat.FILMES to 268f,
    LiveCat.NOTICIAS to 204f,
    LiveCat.INFANTIL to 24f,
    LiveCat.DOCS to 172f,
    LiveCat.VARIEDADES to 322f,
    LiveCat.REGIONAIS to 218f,
    LiveCat.INTERNACIONAIS to 244f,
)

private fun fallbackLook(cat: LiveCat, seed: Int): LiveLook {
    val base = CAT_HUE[cat] ?: 220f
    val shift = (Math.floorMod(seed, 15) - 7) * 1.8f
    val hue = ((base + shift) % 360f + 360f) % 360f
    val light = 0.25f + Math.floorMod(seed / 17, 4) * 0.02f
    return LiveLook(
        top = Color.hsl(hue, 0.50f, light),
        mid = Color.hsl(hue, 0.52f, light * 0.62f),
        bottom = Color.hsl(hue, 0.55f, light * 0.32f),
        spot = Color.hsl(hue, 0.82f, 0.62f),
    )
}

/** Deterministic palette for a channel: brand palette, Globo-affiliate blue, or a category-tinted fallback. */
internal fun liveLook(channel: LiveChannel): LiveLook {
    val brand = channel.brand
    if (brand.isNotEmpty()) {
        if (brand in AFFILIATE_BRANDS) {
            return AFFILIATE_LOOKS[Math.floorMod(channel.id.hashCode(), AFFILIATE_LOOKS.size)]
        }
        BRAND_LOOKS[brand]?.let { return it }
    }
    return fallbackLook(channel.cat, channel.id.hashCode() * 31 xor channel.name.hashCode())
}

/** Draws the channel gradient (dark vertical base, brand glow top-right, soft bottom shade) behind the content. */
fun Modifier.liveBackdrop(look: LiveLook): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return@drawWithCache onDrawBehind {}
    val base = Brush.verticalGradient(listOf(look.top, look.mid, look.bottom))
    val glow = Brush.radialGradient(
        colors = listOf(look.spot.copy(alpha = 0.40f), look.spot.copy(alpha = 0f)),
        center = Offset(w * 0.88f, h * 0.02f),
        radius = maxOf(w, h) * 0.85f,
    )
    val shade = Brush.verticalGradient(
        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.30f)),
        startY = h * 0.48f,
        endY = h,
    )
    onDrawBehind {
        drawRect(base)
        drawRect(glow)
        drawRect(shade)
    }
}

/**
 * Real logo only for the network's own stations: Globo and SBT ship logos; their affiliates (EPTV, RPC, NSC,
 * InterTV…) use their own wordmark and gradient so a Globo logo never appears on another broadcaster.
 */
internal fun liveLogoRes(channel: LiveChannel): Int? = when {
    channel.brand == "globo" && channel.name.startsWith("Globo") -> R.drawable.channel_globo
    channel.brand == "sbt" && channel.name.startsWith("SBT") -> R.drawable.channel_sbt
    else -> null
}
