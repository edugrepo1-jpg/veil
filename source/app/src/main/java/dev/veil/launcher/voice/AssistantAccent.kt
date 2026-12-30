package dev.veil.launcher.voice

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Shader
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** A decorative accent over Katniss' listening window. The system assistant retains input and microphone. */
internal class AssistantAccent(private val service: AccessibilityService) {
    private var overlay: View? = null
    private var assistantWindow = -1
    private val dismiss = Runnable(::hide)

    fun onWindow(packageName: String, className: String?, windowId: Int) {
        if (packageName == service.packageName) return
        if (packageName == "com.google.android.katniss" &&
            className?.contains("SearchResultActivity", ignoreCase = true) != true
        ) {
            assistantWindow = windowId
            show()
        } else hide()
    }

    private fun show() {
        if (overlay != null) return
        val manager = service.getSystemService(WindowManager::class.java) ?: return
        val density = service.resources.displayMetrics.density
        val wave = AssistantWave(service).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, (56 * density).toInt(),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            y = (150 * density).toInt()
            title = "Efeito de voz do Veil"
        }
        runCatching { manager.addView(wave, params) }.onSuccess {
            overlay = wave
            wave.postDelayed(dismiss, 9_000)
        }
    }

    fun onWindowRemoved(windowId: Int) {
        if (windowId == assistantWindow) hide()
    }

    fun hide() {
        assistantWindow = -1
        val wave = overlay ?: return
        overlay = null
        wave.removeCallbacks(dismiss)
        runCatching { service.getSystemService(WindowManager::class.java)?.removeViewImmediate(wave) }
    }
}

private class AssistantWave(context: Context) : View(context) {
    private val outline = Path()
    private val ribbon = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val start = SystemClock.uptimeMillis()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        paint.shader = LinearGradient(0f, 0f, w.toFloat(), 0f,
            intArrayOf(0x0066DBCA, 0xFF66DBCA.toInt(), 0xFF83AAFF.toInt(), 0xFFCB92FF.toInt(),
                0xFFF8B17A.toInt(), 0x00F8B17A),
            floatArrayOf(0f, 0.26f, 0.40f, 0.53f, 0.72f, 1f), Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        val phase = ((SystemClock.uptimeMillis() - start) / 2100.0 * 2 * PI).toFloat()
        val center = height * 0.5f
        for (band in 0..1) {
            outline.rewind()
            for (step in 0..72) {
                val u = step / 72f
                val envelope = exp(-23f * (u - 0.5f) * (u - 0.5f))
                val motion = sin(u * 24f - phase + band * 1.7f)
                val displacement = motion * envelope * (if (band == 0) 0.24f else 0.15f)
                val y = center + height * displacement
                if (step == 0) outline.moveTo(0f, y) else outline.lineTo(u * width, y)
            }
            val density = resources.displayMetrics.density
            ribbon.set(outline)
            ribbon.lineTo(width.toFloat(), center)
            ribbon.lineTo(0f, center)
            ribbon.close()
            paint.style = Paint.Style.FILL
            paint.alpha = if (band == 0) 73 else 46
            canvas.drawPath(ribbon, paint)

            paint.style = Paint.Style.STROKE
            paint.alpha = 49
            paint.strokeWidth = density * (if (band == 0) 7f else 4f)
            canvas.drawPath(outline, paint)
            paint.alpha = if (band == 0) 235 else 150
            paint.strokeWidth = density * 1.35f
            canvas.drawPath(outline, paint)
        }
        if (isAttachedToWindow) postInvalidateOnAnimation()
    }
}
