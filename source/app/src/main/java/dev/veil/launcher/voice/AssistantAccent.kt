package dev.veil.launcher.voice

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** A decorative accent over Katniss' listening window. The system assistant retains input and microphone. */
internal class AssistantAccent(private val service: AccessibilityService) {
    private val handler = Handler(Looper.getMainLooper())
    private var overlay: View? = null
    private var assistantWindow = -1
    private var lastWindowEvent = 0L
    private val refresh = Runnable(::refreshPosition)

    fun onWindow(packageName: String, className: String?, windowId: Int) {
        if (packageName == service.packageName) return
        if (packageName == GOOGLE_ASSISTANT && className?.contains("SearchResultActivity", ignoreCase = true) != true) {
            assistantWindow = windowId
            lastWindowEvent = SystemClock.uptimeMillis()
            handler.removeCallbacks(refresh)
            handler.post(refresh)
        } else hide()
    }

    fun onWindowRemoved(windowId: Int) {
        if (windowId == assistantWindow) hide()
    }

    private fun refreshPosition() {
        val bottom = panelBottom()
        if (bottom != null) {
            showAt(bottom)
        } else {
            removeOverlay()
            if (SystemClock.uptimeMillis() - lastWindowEvent >= 750) {
                hide()
                return
            }
        }
        handler.postDelayed(refresh, 120)
    }

    private fun panelBottom(): Int? {
        val root = service.rootInActiveWindow ?: return null
        return try {
            if (root.packageName != GOOGLE_ASSISTANT) return null
            val query = bottomOf(root, "search_bar_query_scrim") ?: return null
            val suggestions = bottomOf(root, "search_bar_suggestions_scrim")
            maxOf(query, suggestions ?: query)
        } finally {
            recycle(root)
        }
    }

    private fun bottomOf(root: AccessibilityNodeInfo, id: String): Int? {
        val nodes = root.findAccessibilityNodeInfosByViewId("$GOOGLE_ASSISTANT:id/$id")
        return try {
            val bounds = Rect()
            nodes.mapNotNull { node ->
                node.getBoundsInScreen(bounds)
                bounds.bottom.takeIf { node.isVisibleToUser && bounds.width() > 0 && bounds.height() > 0 }
            }.maxOrNull()
        } finally {
            nodes.forEach(::recycle)
        }
    }

    @Suppress("DEPRECATION") // Frame-level accessibility nodes still benefit from the pool on Android 9.
    private fun recycle(node: AccessibilityNodeInfo) = node.recycle()

    private fun showAt(bottom: Int) {
        val manager = service.getSystemService(WindowManager::class.java) ?: return
        val existing = overlay
        if (existing != null) {
            val params = existing.layoutParams as WindowManager.LayoutParams
            val y = bottom - params.height / 2
            if (params.y != y) {
                params.y = y
                runCatching { manager.updateViewLayout(existing, params) }.onFailure { removeOverlay() }
            }
            return
        }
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
            y = bottom - height / 2
            title = "Efeito de voz do Veil"
        }
        runCatching { manager.addView(wave, params) }.onSuccess { overlay = wave }
    }

    private fun removeOverlay() {
        val wave = overlay ?: return
        overlay = null
        runCatching { service.getSystemService(WindowManager::class.java)?.removeViewImmediate(wave) }
    }

    fun hide() {
        assistantWindow = -1
        handler.removeCallbacks(refresh)
        removeOverlay()
    }

    private companion object {
        const val GOOGLE_ASSISTANT = "com.google.android.katniss"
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
