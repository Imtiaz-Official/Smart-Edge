package com.imi.smartedge.sidebar.panel

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.MaterialColors
import kotlin.math.sin

/**
 * Interactive M3 canvas demo inside HowToUseActivity illustrating
 * edge swipe, All Apps drawer, freeform windows, and edge slide controls.
 */
class HowToUseDemoView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class DemoMode { SWIPE, DRAWER, FREEFORM, SLIDE }

    private var currentMode = DemoMode.SWIPE
    private var animProgress = 0f
    private var animator: ValueAnimator? = null

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    private val phoneRect = RectF()
    private val tempRect = RectF()

    private val screenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bezelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val surfacePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fingerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    fun setMode(mode: DemoMode) {
        if (currentMode != mode) {
            currentMode = mode
            animator?.cancel()
            animator?.start()
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startDemoAnimator()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    private fun startDemoAnimator() {
        animator?.cancel()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2800L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                animProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val colorSurface = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurfaceContainerHigh, Color.DKGRAY)
        val colorCard = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurfaceContainerHighest, Color.GRAY)
        val colorOutline = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutlineVariant, Color.LTGRAY)
        val colorPrimary = MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimary, Color.parseColor("#60A5FA"))
        val colorOnPrimary = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnPrimary, Color.WHITE)
        val colorTertiary = MaterialColors.getColor(this, com.google.android.material.R.attr.colorTertiary, Color.parseColor("#34D399"))
        val colorOnSurface = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface, Color.WHITE)

        // Centered phone frame mockup
        val phoneW = (h * 0.56f).coerceAtMost(w - dp(24f))
        val phoneH = h - dp(12f)
        val left = (w - phoneW) / 2f
        val top = dp(6f)
        phoneRect.set(left, top, left + phoneW, top + phoneH)

        screenPaint.color = colorSurface
        canvas.drawRoundRect(phoneRect, dp(22f), dp(22f), screenPaint)

        // Wallpaper subtle backdrop dots/cards inside mockup
        surfacePaint.color = ColorUtils.setAlphaComponent(colorOnSurface, 12)
        tempRect.set(left + dp(12f), top + dp(24f), left + phoneW * 0.62f, top + dp(40f))
        canvas.drawRoundRect(tempRect, dp(6f), dp(6f), surfacePaint)
        tempRect.set(left + dp(12f), top + dp(48f), left + phoneW * 0.45f, top + dp(58f))
        canvas.drawRoundRect(tempRect, dp(5f), dp(5f), surfacePaint)

        // Camera dot & home gesture bar
        canvas.drawCircle(phoneRect.centerX(), top + dp(10f), dp(2.8f), surfacePaint)
        tempRect.set(phoneRect.centerX() - dp(18f), phoneRect.bottom - dp(9f), phoneRect.centerX() + dp(18f), phoneRect.bottom - dp(6.5f))
        canvas.drawRoundRect(tempRect, dp(2f), dp(2f), surfacePaint)

        canvas.save()
        val clipPath = android.graphics.Path().apply {
            addRoundRect(phoneRect, dp(22f), dp(22f), android.graphics.Path.Direction.CW)
        }
        canvas.clipPath(clipPath)

        // Smooth ease pulse helper [0..1]
        val ease = smoothPhase(animProgress)

        when (currentMode) {
            DemoMode.SWIPE -> drawSwipeDemo(canvas, phoneRect, ease, colorCard, colorPrimary, colorOnSurface)
            DemoMode.DRAWER -> drawDrawerDemo(canvas, phoneRect, ease, colorCard, colorPrimary, colorOnPrimary, colorOnSurface)
            DemoMode.FREEFORM -> drawFreeformDemo(canvas, phoneRect, ease, colorCard, colorPrimary, colorTertiary, colorOnSurface)
            DemoMode.SLIDE -> drawSlideDemo(canvas, phoneRect, animProgress, colorCard, colorPrimary, colorTertiary, colorOnSurface)
        }

        canvas.restore()

        bezelPaint.color = colorOutline
        bezelPaint.strokeWidth = dp(1.5f)
        canvas.drawRoundRect(phoneRect, dp(22f), dp(22f), bezelPaint)
    }

    private fun drawSwipeDemo(
        canvas: Canvas,
        bounds: RectF,
        ease: Float,
        colorCard: Int,
        colorPrimary: Int,
        colorOnSurface: Int
    ) {
        // Right edge pill
        val pillH = dp(42f)
        val pillW = dp(5f)
        pillPaint.color = colorPrimary
        tempRect.set(
            bounds.right - pillW - dp(2f),
            bounds.centerY() - pillH / 2f,
            bounds.right - dp(2f),
            bounds.centerY() + pillH / 2f
        )
        canvas.drawRoundRect(tempRect, dp(3f), dp(3f), pillPaint)

        // Sidebar card sliding out from right edge
        val panelW = dp(38f)
        val panelH = dp(112f)
        val slideOffset = (1f - ease) * (panelW + dp(12f))
        cardPaint.color = Color.parseColor("#1F1F1F")
        tempRect.set(
            bounds.right - panelW - dp(8f) + slideOffset,
            bounds.centerY() - panelH / 2f,
            bounds.right - dp(8f) + slideOffset,
            bounds.centerY() + panelH / 2f
        )
        canvas.drawRoundRect(tempRect, dp(14f), dp(14f), cardPaint)

        // 4 app icon placeholders inside sidebar
        for (i in 0 until 4) {
            val iconSize = dp(18f)
            val ix = tempRect.centerX() - iconSize / 2f
            val iy = tempRect.top + dp(12f) + i * dp(24f)
            accentPaint.color = when (i) {
                0 -> Color.parseColor("#EF4444")
                1 -> Color.parseColor("#22C55E")
                2 -> colorPrimary
                else -> Color.parseColor("#F59E0B")
            }
            accentPaint.alpha = (230 * ease).toInt().coerceIn(40, 255)
            canvas.drawRoundRect(RectF(ix, iy, ix + iconSize, iy + iconSize), dp(6f), dp(6f), accentPaint)
        }

        // Animated finger indicator swiping inward
        val touchX = bounds.right - dp(6f) - ease * dp(44f)
        val touchY = bounds.centerY()
        drawTouchDot(canvas, touchX, touchY, colorPrimary, colorOnSurface)
    }

    private fun drawDrawerDemo(
        canvas: Canvas,
        bounds: RectF,
        ease: Float,
        colorCard: Int,
        colorPrimary: Int,
        colorOnPrimary: Int,
        colorOnSurface: Int
    ) {
        // Slim sidebar on right
        val sideW = dp(28f)
        cardPaint.color = Color.parseColor("#1F1F1F")
        tempRect.set(bounds.right - sideW - dp(6f), bounds.centerY() - dp(54f), bounds.right - dp(6f), bounds.centerY() + dp(54f))
        canvas.drawRoundRect(tempRect, dp(12f), dp(12f), cardPaint)

        // Expand arrow badge
        accentPaint.color = colorPrimary
        canvas.drawCircle(tempRect.centerX(), tempRect.bottom - dp(12f), dp(6f), accentPaint)

        // All Apps Drawer popping out next to sidebar
        val drawerW = bounds.width() - sideW - dp(20f)
        val drawerH = dp(116f)
        val scale = 0.85f + 0.15f * ease
        val cx = bounds.left + dp(8f) + drawerW / 2f
        val cy = bounds.centerY()
        tempRect.set(
            cx - (drawerW / 2f) * scale,
            cy - (drawerH / 2f) * scale,
            cx + (drawerW / 2f) * scale,
            cy + (drawerH / 2f) * scale
        )
        cardPaint.color = ColorUtils.setAlphaComponent(Color.parseColor("#1F1F1F"), (255 * ease).toInt().coerceIn(80, 255))
        canvas.drawRoundRect(tempRect, dp(14f), dp(14f), cardPaint)

        // Search pill inside drawer
        surfacePaint.color = ColorUtils.setAlphaComponent(colorOnSurface, (40 * ease).toInt())
        val searchRect = RectF(tempRect.left + dp(8f), tempRect.top + dp(9f), tempRect.right - dp(8f), tempRect.top + dp(23f))
        canvas.drawRoundRect(searchRect, dp(7f), dp(7f), surfacePaint)

        // App grid (3x2) inside drawer
        val cellW = (tempRect.width() - dp(24f)) / 3f
        for (row in 0 until 2) {
            for (col in 0 until 3) {
                val ix = tempRect.left + dp(8f) + col * (cellW + dp(4f)) + (cellW - dp(16f)) / 2f
                val iy = tempRect.top + dp(34f) + row * dp(32f)
                accentPaint.color = if ((row + col) % 2 == 0) colorPrimary else colorOnPrimary
                accentPaint.alpha = (210 * ease).toInt().coerceIn(40, 255)
                canvas.drawRoundRect(RectF(ix, iy, ix + dp(16f), iy + dp(16f)), dp(5f), dp(5f), accentPaint)
            }
        }
    }

    private fun drawFreeformDemo(
        canvas: Canvas,
        bounds: RectF,
        ease: Float,
        colorCard: Int,
        colorPrimary: Int,
        colorTertiary: Int,
        colorOnSurface: Int
    ) {
        // Floating freeform window expanding cleanly
        val winW = dp(64f) + dp(18f) * ease
        val winH = dp(76f) + dp(22f) * ease
        val cx = bounds.centerX() - dp(4f)
        val cy = bounds.centerY()
        tempRect.set(cx - winW / 2f, cy - winH / 2f, cx + winW / 2f, cy + winH / 2f)

        cardPaint.color = colorCard
        canvas.drawRoundRect(tempRect, dp(12f), dp(12f), cardPaint)

        bezelPaint.color = colorPrimary
        bezelPaint.strokeWidth = dp(1.5f)
        canvas.drawRoundRect(tempRect, dp(12f), dp(12f), bezelPaint)

        // Window header handle bar
        accentPaint.color = colorPrimary
        accentPaint.alpha = 230
        canvas.drawRoundRect(RectF(tempRect.centerX() - dp(10f), tempRect.top + dp(6f), tempRect.centerX() + dp(10f), tempRect.top + dp(9f)), dp(2f), dp(2f), accentPaint)

        // Mock window lines
        surfacePaint.color = ColorUtils.setAlphaComponent(colorOnSurface, 45)
        canvas.drawRoundRect(RectF(tempRect.left + dp(8f), tempRect.top + dp(20f), tempRect.right - dp(8f), tempRect.top + dp(32f)), dp(4f), dp(4f), surfacePaint)
        canvas.drawRoundRect(RectF(tempRect.left + dp(8f), tempRect.top + dp(38f), tempRect.right - dp(16f), tempRect.top + dp(48f)), dp(4f), dp(4f), surfacePaint)

        // Corner resize handle indicator
        accentPaint.color = colorTertiary
        canvas.drawCircle(tempRect.right - dp(6f), tempRect.bottom - dp(6f), dp(3.5f), accentPaint)
    }

    private fun drawSlideDemo(
        canvas: Canvas,
        bounds: RectF,
        rawProgress: Float,
        colorCard: Int,
        colorPrimary: Int,
        colorTertiary: Int,
        colorOnSurface: Int
    ) {
        val wave = (sin(rawProgress * Math.PI * 2.0 - Math.PI / 2.0).toFloat() + 1f) / 2f

        // Edge pill track on right
        pillPaint.color = ColorUtils.setAlphaComponent(colorPrimary, 140)
        tempRect.set(bounds.right - dp(6f), bounds.centerY() - dp(44f), bounds.right - dp(2f), bounds.centerY() + dp(44f))
        canvas.drawRoundRect(tempRect, dp(3f), dp(3f), pillPaint)

        // Brightness / Volume level HUD card on screen
        val hudW = dp(52f)
        val hudH = dp(76f)
        tempRect.set(bounds.centerX() - hudW / 2f, bounds.centerY() - hudH / 2f, bounds.centerX() + hudW / 2f, bounds.centerY() + hudH / 2f)
        cardPaint.color = colorCard
        canvas.drawRoundRect(tempRect, dp(14f), dp(14f), cardPaint)

        // Vertical meter fill
        val trackRect = RectF(tempRect.centerX() - dp(7f), tempRect.top + dp(12f), tempRect.centerX() + dp(7f), tempRect.bottom - dp(12f))
        surfacePaint.color = ColorUtils.setAlphaComponent(colorOnSurface, 30)
        canvas.drawRoundRect(trackRect, dp(7f), dp(7f), surfacePaint)

        val fillTop = trackRect.bottom - trackRect.height() * (0.2f + 0.7f * wave)
        accentPaint.color = colorTertiary
        accentPaint.alpha = 240
        canvas.drawRoundRect(RectF(trackRect.left, fillTop, trackRect.right, trackRect.bottom), dp(7f), dp(7f), accentPaint)

        // Sliding finger dot vertically along edge
        val touchY = bounds.centerY() + dp(34f) - wave * dp(68f)
        drawTouchDot(canvas, bounds.right - dp(5f), touchY, colorTertiary, colorOnSurface)
    }

    private fun drawTouchDot(canvas: Canvas, x: Float, y: Float, accent: Int, onSurface: Int) {
        ringPaint.color = ColorUtils.setAlphaComponent(accent, 110)
        ringPaint.strokeWidth = dp(2f)
        canvas.drawCircle(x, y, dp(10f), ringPaint)
        fingerPaint.color = ColorUtils.setAlphaComponent(onSurface, 220)
        canvas.drawCircle(x, y, dp(5.5f), fingerPaint)
    }

    private fun smoothPhase(t: Float): Float {
        return when {
            t < 0.35f -> (t / 0.35f) * (t / 0.35f) * (3f - 2f * (t / 0.35f))
            t < 0.78f -> 1f
            else -> {
                val u = (t - 0.78f) / 0.22f
                1f - u * u * (3f - 2f * u)
            }
        }
    }
}
