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
    private val motion = Matrix()
    private var backdrop: LinearGradient? = null
    private var sweep: LinearGradient? = null
    private var titleLayout: StaticLayout? = null
    private var scale = 1f
    private var left = 0f
    private var top = 0f
    private var shimmerWidth = 0f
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

        titlePaint.textSize = 37f
        titleLayout = StaticLayout.Builder.obtain(title, 0, title.length, titlePaint, 408)
            .setEllipsize(TextUtils.TruncateAt.END).setMaxLines(2)
            .setIncludePad(false).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
        val afterTitle = 252f + (titleLayout?.height ?: 46)
        shapes.rewind()
        shapes.addRoundRect(518f, 118f, 912f, 340f, 18f, 18f, Path.Direction.CW)
        shapes.addRoundRect(50f, afterTitle + 38f, 342f, afterTitle + 45f, 4f, 4f, Path.Direction.CW)
        shapes.addRoundRect(50f, afterTitle + 54f, 260f, afterTitle + 61f, 4f, 4f, Path.Direction.CW)
        repeat(4) { index ->
            val x = 50f + index * 194f
            shapes.addRoundRect(x, 442f, x + 174f, 480f, 18f, 18f, Path.Direction.CW)
        }
        shimmerWidth = 285f
        sweep = LinearGradient(0f, 0f, shimmerWidth, 0f,
            intArrayOf(0x0085A3D0, 0x4185A3D0, 0x0085A3D0), null, Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint.shader = backdrop
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null

        canvas.save()
        canvas.translate(left, top)
        canvas.scale(scale, scale)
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
        canvas.drawText("ABRINDO NO UNITV", 50f, 232f, captionPaint)
        titleLayout?.let { layout ->
            canvas.save()
            canvas.translate(48f, 252f)
            layout.draw(canvas)
            canvas.restore()
            episode?.let {
                captionPaint.textSize = 15f
                captionPaint.color = 0xFFB4BCC9.toInt()
                canvas.drawText(it, 50f, 252f + layout.height + 23f, captionPaint)
            }
        }
        canvas.restore()
        if (animate && isAttachedToWindow) postInvalidateDelayed(42)
    }
}
