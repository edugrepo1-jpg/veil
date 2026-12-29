package dev.veil.launcher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random

/**
 * Ready-made pictures for "Onde assistir" (Watch Now). The dark fades and the little poster collage on Home are
 * painted into bitmaps once, off the main thread: this TV's GPU can draw a picture cheaply, but not work out
 * full-screen gradients or blurs.
 */
object WatchNowArt {
    /** The card on Home: 67 x 42 dp at the TV's 2x density. */
    private const val CARD_W = 134
    private const val CARD_H = 84

    private val cards = LruCache<String, ImageBitmap>(4)

    private suspend fun load(context: Context, url: String, w: Int, h: Int, software: Boolean): Bitmap? {
        val req = ImageRequest.Builder(context).data(url).size(w, h).allowHardware(!software)
            .memoryCachePolicy(if (software) CachePolicy.DISABLED else CachePolicy.ENABLED).build()
        return ((context.imageLoader.execute(req) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
    }

    /**
     * The card at the end of Continue Watching: the first three posters of the catalog, the middle one in front.
     * [posters] are ready image URLs (w185); null until there are three of them loaded.
     */
    suspend fun card(context: Context, posters: List<String>): ImageBitmap? {
        val urls = posters.take(3)
        if (urls.size < 3) return null
        val key = urls.joinToString("|")
        cards.get(key)?.let { return it }
        // Big enough for the 56 x 84 px poster in front at 2x; the two behind are darkened and smaller.
        val loaded = urls.map { load(context, it, 168, 252, software = true) ?: return null }
        val made = withContext(Dispatchers.Default) {
            val out = Bitmap.createBitmap(CARD_W, CARD_H, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            fun put(b: Bitmap, x: Float, y: Float, w: Float, h: Float, dark: Int) {
                val r = RectF(x, y, x + w, y + h)
                c.save()
                c.clipPath(Path().apply { addRoundRect(r, 4f, 4f, Path.Direction.CW) })
                c.drawBitmap(b, null, r, p)
                if (dark > 0) c.drawColor(Color.argb(dark, 0, 0, 0))
                c.restore()
            }
            put(loaded[1], 6f, 8f, 45f, 68f, 70)
            put(loaded[2], 83f, 8f, 45f, 68f, 70)
            put(loaded[0], 39f, 0f, 56f, 84f, 0)
            out.asImageBitmap()
        }
        cards.put(key, made)
        return made
    }

    /**
     * The fades over the backdrop: dark on the left for the text, a light touch at the top behind the bar and
     * almost solid at the bottom for the row of posters. Dithered while baking, so it never shows bands.
     * 960 x 540, drawn stretched over the screen at low filter quality (cheap on the TV's GPU).
     */
    val shade: ImageBitmap by lazy {
        val w = 960
        val h = 540
        fun ramp(x: Float, vararg s: Pair<Float, Float>): Float {
            if (x <= s[0].first) return s[0].second
            for (i in 1 until s.size) if (x <= s[i].first) {
                val (x0, a0) = s[i - 1]
                val (x1, a1) = s[i]
                val t = (x - x0) / (x1 - x0)
                return a0 + (a1 - a0) * (t * t * (3 - 2 * t))
            }
            return s.last().second
        }
        // Left: covers the title, meta line, synopsis and the provider pills; the artwork stays clear on the right.
        val across = FloatArray(w) {
            ramp(it / (w - 1f), 0f to 0.93f, 0.40f to 0.82f, 0.66f to 0.44f, 0.88f to 0.06f, 1f to 0f)
        }
        // Top: just enough for the clock and the bar. Bottom: solid from the row of posters down (footer too).
        val down = FloatArray(h) {
            ramp(
                it / (h - 1f),
                0f to 0.5f, 0.10f to 0.2f, 0.2f to 0.02f,
                0.46f to 0.08f, 0.62f to 0.62f, 0.78f to 0.94f, 0.86f to 0.985f, 0.94f to 1f,
            )
        }
        val rnd = Random(7)
        val px = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val a = 1f - (1f - across[x]) * (1f - down[y])
            px[y * w + x] = Color.argb((a * 255f + rnd.nextFloat() * 2f - 1f).toInt().coerceIn(0, 255), 8, 9, 12)
        }
        Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
}
