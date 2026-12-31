package dev.veil.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import kotlin.math.min

/** Covers only the handoff to UniTV, while the accessibility service finds the requested content. */
internal class UniTvLoadingView(
    context: Context,
    private val title: String,
    private val episode: String?,
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF4F5F8.toInt()
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
    }
    private val captionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFB4BCC9.toInt()
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val shapes = Path()
    private val player = Path()
    private val motion = Matrix()
    private var backdrop: LinearGradient? = null
    private var sweep: LinearGradient? = null
    private var titleLayout: StaticLayout? = null
    private var scale = 1f
    private var left = 0f
    private var top = 0f
    private val shimmerWidth = 285f
    private var startedAt = 0L
    private val animate = android.animation.ValueAnimator.areAnimatorsEnabled()

    init {
        contentDescription = listOfNotNull("Abrindo no UniTV", title, episode).joinToString(". ")
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startedAt = SystemClock.uptimeMillis()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w == 0 || h == 0) return
        scale = min(w / 960f, h / 540f)
        left = (w - 960f * scale) / 2f
        top = (h - 540f * scale) / 2f
        backdrop = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(),
            intArrayOf(0xFF1D2839.toInt(), 0xFF171E2B.toInt(), 0xFF11151C.toInt()),
            floatArrayOf(0f, 0.48f, 1f), Shader.TileMode.CLAMP)

        titlePaint.textSize = 36f
        titleLayout = StaticLayout.Builder.obtain(title, 0, title.length, titlePaint, 424)
            .setEllipsize(TextUtils.TruncateAt.END).setMaxLines(2)
            .setIncludePad(false).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()

        player.rewind()
        player.addRoundRect(528f, 52f, 912f, 268f, 20f, 20f, Path.Direction.CW)
        shapes.rewind()
        val metadata = 102f + (titleLayout?.height ?: 44) + if (episode != null) 38f else 18f
        skeleton(48f, metadata, 104f, 14f, 7f)
        skeleton(162f, metadata, 75f, 14f, 7f)
        skeleton(48f, metadata + 34f, 411f, 7f, 4f)
        skeleton(48f, metadata + 52f, 376f, 7f, 4f)
        skeleton(48f, metadata + 70f, 277f, 7f, 4f)

        shapes.addCircle(720f, 160f, 30f, Path.Direction.CW)
        skeleton(552f, 242f, 336f, 4f, 2f)
        repeat(5) { index ->
            skeleton(48f + index * 150f, 305f, 130f, 35f, 17.5f)
        }
        skeleton(48f, 379f, 104f, 11f, 5.5f)
        if (episode != null) {
            repeat(9) { index -> skeleton(48f + index * 85f, 410f, 68f, 34f, 12f) }
        } else {
            repeat(5) { index -> skeleton(48f + index * 156f, 410f, 138f, 77f, 13f) }
        }
        sweep = LinearGradient(0f, 0f, shimmerWidth, 0f,
            intArrayOf(0x0085A3D0, 0x4185A3D0, 0x0085A3D0), null, Shader.TileMode.CLAMP)
    }

    private fun skeleton(x: Float, y: Float, width: Float, height: Float, radius: Float) {
        shapes.addRoundRect(x, y, x + width, y + height, radius, radius, Path.Direction.CW)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint.shader = backdrop
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null

        canvas.save()
        canvas.translate(left, top)
        canvas.scale(scale, scale)
        paint.color = 0xFF232D3C.toInt()
        canvas.drawPath(player, paint)
        paint.color = 0xFF303A4B.toInt()
        canvas.drawPath(shapes, paint)
        val gradient = sweep
        if (animate && gradient != null) {
            val elapsed = (SystemClock.uptimeMillis() - startedAt) % 1_900L
            motion.setTranslate((960f + shimmerWidth) * elapsed / 1_900f - shimmerWidth, 0f)
            gradient.setLocalMatrix(motion)
            paint.shader = gradient
            canvas.drawPath(shapes, paint)
            paint.shader = null
        }

        captionPaint.textSize = 13f
        captionPaint.color = 0xFFD9FF6B.toInt()
        canvas.drawText("ABRINDO NO UNITV", 48f, 78f, captionPaint)
        titleLayout?.let { layout ->
            canvas.save()
            canvas.translate(46f, 102f)
            layout.draw(canvas)
            canvas.restore()
            episode?.let {
                captionPaint.textSize = 15f
                captionPaint.color = 0xFFB4BCC9.toInt()
                canvas.drawText(it, 48f, 102f + layout.height + 23f, captionPaint)
            }
        }
        canvas.restore()
        if (animate && isAttachedToWindow) postInvalidateDelayed(42)
    }
}
