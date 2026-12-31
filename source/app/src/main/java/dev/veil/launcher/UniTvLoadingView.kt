package dev.veil.launcher

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.min

/** Draws the supplied 1280 × 720 skeleton without the design export's browser runtime. */
internal class UniTvLoadingView(
    context: Context,
    title: String,
    episode: String?,
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shimmerMask = Path()
    private val matrix = Matrix()
    private val shimmer = LinearGradient(
        0f, 0f, 300f, 0f,
        intArrayOf(0x007F789C, 0x457F789C, 0x007F789C),
        null, Shader.TileMode.CLAMP,
    )
    private val animate = ValueAnimator.areAnimatorsEnabled()
    private val shapes = mutableListOf<Shape>()
    private var startedAt = 0L

    private data class Shape(val path: Path, val color: Int)

    init {
        contentDescription = listOfNotNull("Abrindo no UniTV", title, episode).joinToString(". ")
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        configureArtboard()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startedAt = SystemClock.uptimeMillis()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(BACKGROUND)
        val scale = min(width / ARTBOARD_WIDTH, height / ARTBOARD_HEIGHT)
        canvas.save()
        canvas.translate((width - ARTBOARD_WIDTH * scale) / 2f, (height - ARTBOARD_HEIGHT * scale) / 2f)
        canvas.scale(scale, scale)
        for (shape in shapes) {
            paint.color = shape.color
            canvas.drawPath(shape.path, paint)
        }
        if (animate) {
            val progress = ((SystemClock.uptimeMillis() - startedAt) % 2_150L) / 2_150f
            matrix.setTranslate(-300f + 1_580f * progress, 0f)
            shimmer.setLocalMatrix(matrix)
            paint.color = android.graphics.Color.WHITE
            paint.shader = shimmer
            canvas.drawPath(shimmerMask, paint)
            paint.shader = null
        }
        canvas.restore()
        if (animate && isAttachedToWindow && isShown) postInvalidateDelayed(42L)
    }

    private fun configureArtboard() {
        val placeholderColor = PLACEHOLDER
        val subtleColor = SUBTLE
        val accentColor = ACCENT
        // Title and details
        block(56, 42, 446, 25, 4, placeholderColor)
        block(56, 81, 62, 25, 4, placeholderColor)
        block(553, 91, 32, 17, 4, placeholderColor)
        block(56, 130, 504, 15, 4, subtleColor)
        block(56, 163, 58, 14, 4, subtleColor)
        block(56, 194, 74, 14, 4, subtleColor)
        block(132, 191, 68, 26, 13, null, placeholderColor, 2)
        block(206, 191, 92, 26, 13, null, placeholderColor, 2)
        block(56, 232, 72, 14, 4, placeholderColor)
        block(143, 232, 265, 14, 4, subtleColor)
        block(56, 265, 66, 14, 4, placeholderColor)
        block(135, 265, 440, 14, 4, subtleColor)
        block(56, 299, 74, 14, 4, placeholderColor)
        block(151, 299, 406, 14, 4, subtleColor)
        block(56, 321, 463, 14, 4, subtleColor)
        block(545, 321, 39, 14, 4, placeholderColor)

        // Player preview
        block(712, 34, 511, 283, 2, subtleColor, accentColor, 2)
        triangle(955, 160, 981, 177, 955, 194)

        // Player actions
        block(57, 356, 185, 46, 3, placeholderColor)
        block(91, 366, 30, 28, 4, accentColor)
        block(131, 372, 79, 15, 4, accentColor)
        block(262, 356, 182, 46, 3, placeholderColor)
        block(292, 366, 34, 28, 4, accentColor)
        block(340, 372, 53, 15, 4, accentColor)
        block(464, 356, 181, 46, 3, placeholderColor)
        block(495, 366, 30, 28, 14, accentColor)
        block(538, 372, 80, 15, 4, accentColor)
        block(665, 357, 182, 46, 3, placeholderColor)
        block(697, 366, 30, 28, 14, accentColor)
        block(733, 372, 63, 15, 4, accentColor)

        // Episode selector
        block(57, 429, 188, 39, 2, null, placeholderColor, 2)
        block(72, 441, 111, 15, 4, placeholderColor)
        triangle(218, 444, 232, 444, 225, 454)
        block(307, 443, 27, 14, 4, placeholderColor)
        block(57, 501, 102, 48, 3, placeholderColor)
        block(165, 501, 101, 48, 3, placeholderColor)
        block(208, 515, 15, 21, 3, accentColor)
        block(272, 501, 101, 48, 3, placeholderColor)
        block(315, 515, 15, 21, 3, accentColor)
        block(378, 501, 101, 48, 3, placeholderColor)
        block(421, 515, 15, 21, 3, accentColor)
        block(483, 501, 101, 48, 3, placeholderColor)
        block(526, 515, 15, 21, 3, accentColor)
        block(589, 501, 101, 48, 3, placeholderColor)
        block(632, 515, 15, 21, 3, accentColor)
        triangle(99, 515, 117, 526, 99, 537)

        // Related titles
        block(64, 596, 283, 18, 4, placeholderColor)
        block(58, 635, 139, 85, 3, subtleColor)
        block(227, 635, 136, 85, 3, subtleColor)
        block(393, 635, 136, 85, 3, subtleColor)
        block(558, 635, 136, 85, 3, subtleColor)
        block(723, 635, 136, 85, 3, subtleColor)
        block(889, 635, 137, 85, 3, subtleColor)
        block(1055, 635, 138, 85, 3, subtleColor)
        block(1222, 635, 58, 85, 3, subtleColor)
    }

    private fun block(
        x: Int, y: Int, width: Int, height: Int, radius: Int,
        fill: Int?, border: Int? = null, thickness: Int = 0,
    ) {
        val outer = rounded(x, y, width, height, radius)
        if (border == null) {
            addShape(outer, checkNotNull(fill))
            return
        }
        val inner = rounded(
            x + thickness, y + thickness, width - thickness * 2, height - thickness * 2,
            (radius - thickness).coerceAtLeast(0),
        )
        outer.fillType = Path.FillType.EVEN_ODD
        outer.addPath(inner)
        addShape(outer, border)
        if (fill != null) addShape(inner, fill)
    }

    private fun rounded(x: Int, y: Int, width: Int, height: Int, radius: Int) = Path().apply {
        val r = min(radius.toFloat(), min(width, height) / 2f)
        addRoundRect(x.toFloat(), y.toFloat(), (x + width).toFloat(), (y + height).toFloat(), r, r, Path.Direction.CW)
    }

    private fun triangle(x1: Int, y1: Int, x2: Int, y2: Int, x3: Int, y3: Int) {
        val path = Path().apply {
            moveTo(x1.toFloat(), y1.toFloat())
            lineTo(x2.toFloat(), y2.toFloat())
            lineTo(x3.toFloat(), y3.toFloat())
            close()
        }
        addShape(path, ACCENT)
    }

    private fun addShape(path: Path, color: Int) {
        shapes.add(Shape(path, color))
        shimmerMask.op(path, Path.Op.UNION)
    }

    private companion object {
        const val ARTBOARD_WIDTH = 1_280f
        const val ARTBOARD_HEIGHT = 720f
        val BACKGROUND = 0xFF1B1923.toInt()
        val PLACEHOLDER = 0xFF454254.toInt()
        val SUBTLE = 0xFF302E3B.toInt()
        val ACCENT = 0xFF5C586C.toInt()
    }
}
