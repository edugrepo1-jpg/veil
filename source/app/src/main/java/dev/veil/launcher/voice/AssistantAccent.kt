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
    private val dismiss = Runnable(::hide)

    fun onWindow(packageName: String, className: String?) {
        if (packageName == service.packageName) return
        if (packageName == "com.google.android.katniss" &&
            className?.contains("SearchResultActivity", ignoreCase = true) != true
        ) show()
        else hide()
    }

    private fun show() {
        if (overlay != null) return
        val manager = service.getSystemService(WindowManager::class.java) ?: return
        val density = service.resources.displayMetrics.density
        val wave = AssistantWave(service).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, (38 * density).toInt(),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            y = (156 * density).toInt()
            title = "Efeito de voz do Veil"
        }
        runCatching { manager.addView(wave, params) }.onSuccess {
            overlay = wave
            wave.postDelayed(dismiss, 9_000)
        }
    }

    fun hide() {
        val wave = overlay ?: return
        overlay = null
        wave.removeCallbacks(dismiss)
        runCatching { service.getSystemService(WindowManager::class.java)?.removeViewImmediate(wave) }
    }
}

private class AssistantWave(context: Context) : View(context) {
    private val path = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val start = SystemClock.uptimeMillis()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        paint.shader = LinearGradient(0f, 0f, w.toFloat(), 0f,
            intArrayOf(0x0066DBCA, 0xFF66DBCA.toInt(), 0xFFB98CFF.toInt(), 0xFFF8B17A.toInt(), 0x00F8B17A),
            null, Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        val phase = ((SystemClock.uptimeMillis() - start) / 2100.0 * 2 * PI).toFloat()
        for (band in 0..1) {
            path.rewind()
            for (step in 0..64) {
                val u = step / 64f
                val envelope = exp(-22f * (u - 0.5f) * (u - 0.5f))
                val contour = sin(u * 22f - phase + band) * envelope
                val y = height * (0.5f + contour * if (band == 0) 0.22f else 0.11f)
                if (step == 0) path.moveTo(0f, y) else path.lineTo(u * width, y)
            }
            paint.alpha = if (band == 0) 225 else 96
            paint.strokeWidth = resources.displayMetrics.density * if (band == 0) 1.5f else 3f
            canvas.drawPath(path, paint)
        }
        if (isAttachedToWindow) postInvalidateOnAnimation()
    }
}
