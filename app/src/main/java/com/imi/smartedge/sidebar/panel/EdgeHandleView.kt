package com.imi.smartedge.sidebar.panel

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.Gravity

class EdgeHandleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var onTrigger: (() -> Unit)? = null
    var onAdjustBrightness: ((delta: Int) -> Unit)? = null
    var onAdjustVolume: ((delta: Int) -> Unit)? = null
    var onSideChanged: ((newSide: String) -> Unit)? = null
    
    var isRightSide: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                updatePill()
            }
        }
    var showPill: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                updatePill()
            }
        }
    var isImmersiveMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updatePill()
            }
        }
    var isGameActive: Boolean = false

    private val panelPrefs = PanelPreferences(context)
    private val handler = Handler(Looper.getMainLooper())

    private var startX = 0f
    private var startY = 0f
    private var lastSlideY = 0f
    private var accumulatedDy = 0f
    private var isSlidingSeek = false
    private var isSlidingVolume = false
    private var isScrollingApp = false
    private var isTopHalf = false
    private var hasPassedThreshold = false
    private var isTriggered = false

    private var isTempHighAlpha = false
    private var lastPillState: String? = null

    private val density = resources.displayMetrics.density
    private val triggerThreshold = 16 * density
    private val holdDurationMs = 250L
    private var restoreTouchableRunnable: Runnable? = null

    init {
        AutomationManager.warmUpRootCache()
    }

    // ── Drag-to-reposition state ──────────────────────────────────────────────
    private var isDragMode = false
    private var dragStartRawY = 0f
    private var dragStartWindowY = 0f    // WindowManager params.y at drag start
    private var dragStartRawX = 0f
    private var lastMoveRawY = 0f
    private var lastMoveRawX = 0f
    private var isImeShifted = false
    private var imeAnimator: android.animation.ValueAnimator? = null

    fun hasAnyTapAction(): Boolean {
        return panelPrefs.tapAction != PanelPreferences.ACTION_NONE ||
               panelPrefs.doubleTapAction != PanelPreferences.ACTION_NONE ||
               panelPrefs.tripleTapAction != PanelPreferences.ACTION_NONE
    }

    fun hasAnySlideAction(): Boolean {
        return panelPrefs.slideBrightnessEnabled || panelPrefs.slideVolumeEnabled
    }

    fun hasAnyActiveTriggers(): Boolean {
        return panelPrefs.gesturesEnabled ||
               hasAnySlideAction() ||
               hasAnyTapAction() ||
               panelPrefs.longPressAction != PanelPreferences.ACTION_NONE
    }

    private fun restoreTouchableNow() {
        restoreTouchableRunnable?.let { handler.removeCallbacks(it) }
        restoreTouchableRunnable = null
        val currentParams = layoutParams as? WindowManager.LayoutParams ?: return
        if ((currentParams.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) != 0 && hasAnyActiveTriggers()) {
            currentParams.flags = currentParams.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            updateLayoutSafely(currentParams)
        }
    }

    private fun setTemporaryUntouchable(durationMs: Long) {
        val params = layoutParams as? WindowManager.LayoutParams ?: return
        if ((params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) == 0) {
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            updateLayoutSafely(params)
        }
        restoreTouchableRunnable?.let { handler.removeCallbacks(it) }
        val runnable = Runnable { restoreTouchableNow() }
        restoreTouchableRunnable = runnable
        handler.postDelayed(runnable, durationMs)
    }

    /**
     * Forwards a touch gesture that was not consumed by the sidebar handle to the app underneath.
     * Temporarily drops window touchability only while Accessibility or shell injection is active.
     */
    private fun passThroughGesture(
        accessibilityTimeoutMs: Long,
        shellTimeoutMs: Long,
        accessibilityDispatch: () -> Boolean,
        shellDispatch: (onComplete: () -> Unit) -> Boolean
    ) {
        if (PanelAccessibilityService.isRunning) {
            setTemporaryUntouchable(accessibilityTimeoutMs)
            if (accessibilityDispatch()) return
            restoreTouchableNow()
        }

        if (!AutomationManager.hasFastAutomation()) return

        setTemporaryUntouchable(shellTimeoutMs)
        val scheduled = shellDispatch {
            // Delay restoration slightly after `input` exits so InputFlinger finishes dispatching
            restoreTouchableRunnable?.let { handler.removeCallbacks(it) }
            val settleRestore = Runnable { restoreTouchableNow() }
            restoreTouchableRunnable = settleRestore
            handler.postDelayed(settleRestore, 50L)
        }
        if (!scheduled) {
            restoreTouchableNow()
        }
    }

    private var internalInsetsListenerProxy: Any? = null

    private fun setupInternalInsetsListener() {
        try {
            val listenerClass = Class.forName("android.view.ViewTreeObserver\$OnComputeInternalInsetsListener")
            val insetsInfoClass = Class.forName("android.view.ViewTreeObserver\$InternalInsetsInfo")
            val setTouchableInsetsMethod = insetsInfoClass.getMethod("setTouchableInsets", Int::class.javaPrimitiveType)
            val touchableRegionField = insetsInfoClass.getField("touchableRegion")
            val addMethod = android.view.ViewTreeObserver::class.java.getMethod("addOnComputeInternalInsetsListener", listenerClass)

            val proxy = java.lang.reflect.Proxy.newProxyInstance(
                javaClass.classLoader,
                arrayOf(listenerClass)
            ) { _, method, args ->
                if (method.name == "onComputeInternalInsets" && args != null && args.isNotEmpty()) {
                    val inoutInfo = args[0]
                    if (!hasAnyActiveTriggers()) {
                        setTouchableInsetsMethod.invoke(inoutInfo, 3) // 3 = TOUCHABLE_INSETS_REGION
                        val region = touchableRegionField.get(inoutInfo) as? android.graphics.Region
                        region?.setEmpty()
                    } else if (!hasAnyTapAction() && !hasAnySlideAction() && panelPrefs.longPressAction == PanelPreferences.ACTION_NONE) {
                        setTouchableInsetsMethod.invoke(inoutInfo, 3) // 3 = TOUCHABLE_INSETS_REGION
                        val region = touchableRegionField.get(inoutInfo) as? android.graphics.Region
                        val edgeStripWidth = (panelPrefs.pillWidth * density).toInt().coerceAtLeast((16 * density).toInt())
                        val loc = IntArray(2)
                        getLocationOnScreen(loc)
                        val left = if (isRightSide) loc[0] + width - edgeStripWidth else loc[0]
                        val right = if (isRightSide) loc[0] + width else loc[0] + edgeStripWidth
                        region?.set(left, loc[1], right, loc[1] + height)
                    }
                }
                null
            }
            internalInsetsListenerProxy = proxy
            addMethod.invoke(viewTreeObserver, proxy)
        } catch (e: Throwable) {
            // Silently fall back to standard touch interception
        }
    }

    /** Long-press runnable: performs action */
    private val longPressRunnable = Runnable {
        if (panelPrefs.longPressAction != PanelPreferences.ACTION_NONE) {
            performAction(panelPrefs.longPressAction)
            isTriggered = true
            // If we didn't enter drag mode, vibrate and reset scale
            if (!isDragMode) {
                vibrateHaptic(40)
                animate().scaleX(1f).scaleY(1f).setDuration(150).start()
            }
        }
    }

    private val holdRunnable = Runnable {
        if (!hasPassedThreshold) return@Runnable
        isTriggered = true
        vibrateHaptic()
        onTrigger?.invoke()
        if (showPill) {
            animate().scaleX(1f).scaleY(1f).setDuration(150).start()
        }
    }

    // ── Tap Detection ─────────────────────────────────────────────────────────
    private var tapCount = 0
    private val tapTimeoutMs = ViewConfiguration.getDoubleTapTimeout().toLong()
    private val tapRunnable = Runnable {
        when (tapCount) {
            1 -> performAction(panelPrefs.tapAction)
            2 -> performAction(panelPrefs.doubleTapAction)
            else -> if (tapCount >= 3) performAction(panelPrefs.tripleTapAction)
        }
        tapCount = 0
    }

    private val idleFadeRunnable = Runnable {
        if (panelPrefs.handleAutoFade && !isTouchDown && !isDragMode) {
            animate().alpha(0.20f).setDuration(400).start()
        }
    }

    fun resetIdleFadeTimer() {
        handler.removeCallbacks(idleFadeRunnable)
        if (panelPrefs.handleAutoFade) {
            val normalAlpha = panelPrefs.panelOpacity / 100f
            if (alpha < normalAlpha) {
                animate().alpha(normalAlpha).setDuration(150).start()
            }
            handler.postDelayed(idleFadeRunnable, 2500L)
        }
    }

    private val resetAlphaRunnable = Runnable {
        isTempHighAlpha = false
        alpha = panelPrefs.panelOpacity / 100f
        updatePill()
    }

    fun showTemporarily() {
        isTempHighAlpha = true
        alpha = 1.0f
        handler.removeCallbacks(resetAlphaRunnable)
        handler.postDelayed(resetAlphaRunnable, 3000)
    }

    private fun performAction(actionId: Int) {
        ActionDispatcher.performAction(
            context = context,
            actionId = actionId,
            panelPrefs = panelPrefs,
            onTriggerPanel = { triggerPanel() },
            onDragHandle = { enterDragMode() }
        )
    }

    var isTouchDown = false
        private set

    private fun enterDragMode() {
        if (!isTouchDown) return
        isDragMode = true
        vibrateHaptic(40)

        val params = layoutParams as? WindowManager.LayoutParams
        if (params != null) {
            dragStartWindowY = params.y.toFloat()
            dragStartRawY = lastMoveRawY
            dragStartRawX = lastMoveRawX
        }

        // Grow the pill slightly to signal drag mode
        animate().scaleX(1.2f).scaleY(1.2f).setDuration(150).start()
    }

    private fun triggerPanel() {
        vibrateHaptic()
        onTrigger?.invoke()
    }

    private fun handleTap() {
        tapCount++
        handler.removeCallbacks(tapRunnable)

        // Instant response on triple tap (no timeout wait required)
        if (tapCount >= 3) {
            if (panelPrefs.tripleTapAction != PanelPreferences.ACTION_NONE) {
                performAction(panelPrefs.tripleTapAction)
                tapCount = 0
                return
            }
        }
        
        handler.postDelayed(tapRunnable, tapTimeoutMs)
    }

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
        setWillNotDraw(false)
        post { 
            updatePill()
            setupImeListener()
            setupInternalInsetsListener()
        }
    }

    private fun setupImeListener() {
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            if (isDragMode) return@setOnApplyWindowInsetsListener insets

            val imeVisible = insets.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())
            val imeHeight = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime()).bottom

            val params = layoutParams as? WindowManager.LayoutParams
            if (params != null) {
                val screenHeight = resources.displayMetrics.heightPixels
                if (imeVisible && imeHeight > 0) {
                    val keyboardTop = screenHeight - imeHeight
                    val h = height
                    val baseTargetY = computeConfiguredTargetY(panelPrefs)
                    val baseCenterAbsY = (screenHeight / 2) + baseTargetY
                    val baseBottomAbsY = baseCenterAbsY + (h / 2)

                    if (baseBottomAbsY > keyboardTop) {
                        val overlap = baseBottomAbsY - keyboardTop
                        val margin = (32 * density).toInt()
                        val newY = (baseTargetY - overlap - margin).coerceAtLeast(-(screenHeight / 2) + (h / 2))
                        if (!isImeShifted || kotlin.math.abs(params.y - newY) > (2 * density).toInt()) {
                            isImeShifted = true
                            animateHandleY(params, newY)
                        }
                    }
                } else if (isImeShifted) {
                    isImeShifted = false
                    val targetY = computeConfiguredTargetY(panelPrefs)
                    if (params.y != targetY) {
                        animateHandleY(params, targetY)
                    }
                }
            }
            insets
        }
    }

    private fun animateHandleY(params: WindowManager.LayoutParams, targetY: Int) {
        imeAnimator?.cancel()
        imeAnimator = android.animation.ValueAnimator.ofInt(params.y, targetY).apply {
            duration = 200
            addUpdateListener { animation ->
                params.y = animation.animatedValue as Int
                updateLayoutSafely(params)
            }
            start()
        }
    }

    private fun computeConfiguredTargetY(prefs: PanelPreferences): Int {
        val screenH = resources.displayMetrics.heightPixels
        val h = if (showPill) (prefs.handleHeight * density).toInt()
                else (prefs.handleHeight * 1.5f * density).toInt()
        val safeMargin = (10 * density).toInt()
        val maxOffset = ((screenH / 2) - (h / 2) - safeMargin).coerceAtLeast(0)
        val isLandscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val yFraction = if (isLandscape) prefs.handleYFractionLandscape else prefs.handleYFraction
        val requestedOffset = if (prefs.handleVerticalOffset != PanelPreferences.DEFAULT_HANDLE_OFFSET) {
            val computed = ((yFraction - 0.5f) * screenH).toInt()
            if (Math.abs(computed) > 0 || yFraction != 0.5f) computed else (prefs.handleVerticalOffset * density).toInt()
        } else {
            ((yFraction - 0.5f) * screenH).toInt()
        }
        return requestedOffset.coerceIn(-maxOffset, maxOffset)
    }

    private fun updateLayoutSafely(params: WindowManager.LayoutParams) {
        if (isAttachedToWindow) {
            try {
                val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
                wm.updateViewLayout(this, params)
            } catch (e: Exception) {}
        }
    }

    fun updateState(isRight: Boolean, isPill: Boolean, immersive: Boolean, opacity: Int) {
        isRightSide = isRight
        showPill = isPill
        isImmersiveMode = immersive
        if (!isTempHighAlpha) {
            alpha = opacity / 100f
        }
        updatePill()
    }

    private val arcPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeCap = android.graphics.Paint.Cap.ROUND
    }
    private val arcRectF = android.graphics.RectF()
    private var arcStartAngle = 0f
    private var arcSweepAngle = 100f

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        if (showPill && panelPrefs.pillStyle == PanelPreferences.PILL_STYLE_ARC) {
            val strokePx = (panelPrefs.pillWidth * density * 0.8f).coerceIn(2f * density, 8f * density)
            arcPaint.strokeWidth = strokePx
            if (panelPrefs.pillGradientEnabled) {
                val colors = panelPrefs.getPillGradientColorInts()
                arcPaint.color = colors.first()
                arcPaint.shader = if (arcRectF.bottom > arcRectF.top) {
                    android.graphics.LinearGradient(
                        0f, arcRectF.top, 0f, arcRectF.bottom,
                        colors, null, android.graphics.Shader.TileMode.CLAMP
                    )
                } else null
            } else {
                arcPaint.shader = null
                try {
                    arcPaint.color = Color.parseColor(panelPrefs.pillColor)
                } catch (e: Exception) {
                    arcPaint.color = Color.WHITE
                }
            }
            canvas.drawArc(arcRectF, arcStartAngle, arcSweepAngle, false, arcPaint)
        }
    }

    private fun updateArcBounds() {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w == 0f || h == 0f) return

        val strokePx = (panelPrefs.pillWidth * density * 0.8f).coerceIn(2f * density, 8f * density)
        val halfStroke = strokePx / 2f
        val top = halfStroke
        val bottom = h - halfStroke
        val arcIndent = 40f
        arcSweepAngle = 180f - (2f * arcIndent)

        val visibleWidth = (panelPrefs.pillWidth * density * 2.5f).coerceAtLeast(10f * density)
        if (isRightSide) {
            val centerX = w
            val left = w - visibleWidth
            val right = 2f * centerX - left
            arcRectF.set(left, top, right, bottom)
            arcStartAngle = 90f + arcIndent
        } else {
            val centerX = 0f
            val right = visibleWidth
            val left = 2f * centerX - right
            arcRectF.set(left, top, right, bottom)
            arcStartAngle = 270f + arcIndent
        }
    }

    fun updatePill() {
        val currentPkg = panelPrefs.currentForegroundPackage
        val hidePillInCurrentApp = panelPrefs.autoHideInFullscreen && panelPrefs.isWhitelistedFromAutoHide(currentPkg)
        
        // Build a unique key for the current visual state to prevent redundant updates
        val stateKey = "${isRightSide}_${showPill}_${hidePillInCurrentApp}_${panelPrefs.pillColor}_${panelPrefs.pillGradientEnabled}_${panelPrefs.pillGradientColors}_${panelPrefs.pillStyle}_${panelPrefs.handleWidth}_${panelPrefs.pillWidth}_${panelPrefs.panelOpacity}_${isImmersiveMode}"
        if (stateKey == lastPillState) return
        lastPillState = stateKey

        if (showPill && !hidePillInCurrentApp) {
            if (panelPrefs.pillStyle == PanelPreferences.PILL_STYLE_ARC) {
                background = null
                updateArcBounds()
            } else {
                val cornerRadius = 12 * density
                val shape = (if (panelPrefs.pillGradientEnabled) {
                    android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                        panelPrefs.getPillGradientColorInts()
                    )
                } else {
                    android.graphics.drawable.GradientDrawable().apply {
                        try {
                            setColor(Color.parseColor(panelPrefs.pillColor))
                        } catch (e: Exception) {
                            setColor(Color.WHITE)
                        }
                    }
                }).apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    if (isRightSide) {
                        cornerRadii = floatArrayOf(cornerRadius, cornerRadius, 0f, 0f, 0f, 0f, cornerRadius, cornerRadius)
                    } else {
                        cornerRadii = floatArrayOf(0f, 0f, cornerRadius, cornerRadius, cornerRadius, cornerRadius, 0f, 0f)
                    }
                    setStroke((1 * density).toInt(), Color.parseColor("#4DFFFFFF"))
                }

                val triggerWidthDp = panelPrefs.handleWidth
                val pillWidthDp = panelPrefs.pillWidth
                val insetDp = (triggerWidthDp - pillWidthDp).coerceAtLeast(0)
                val insetPx = (insetDp * density).toInt()

                val newInset = if (isRightSide) {
                    android.graphics.drawable.InsetDrawable(shape, insetPx, 0, 0, 0)
                } else {
                    android.graphics.drawable.InsetDrawable(shape, 0, 0, insetPx, 0)
                }
                background = newInset
            }
            
            if (!isTempHighAlpha) {
                alpha = panelPrefs.panelOpacity / 100f
                resetIdleFadeTimer()
            }
            
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                post { systemGestureExclusionRects = listOf(Rect(0, 0, width, height)) }
            }
        } else {
            background = null
            alpha = 0f
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                systemGestureExclusionRects = listOf(Rect(0, 0, width, height))
            }
        }
        invalidate()
    }

    private var downTime = 0L

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (onTrigger == null) return false
        
        val hidePillInCurrentApp = panelPrefs.autoHideInFullscreen && panelPrefs.isWhitelistedFromAutoHide(panelPrefs.currentForegroundPackage)
        if (hidePillInCurrentApp && !isDragMode) return false

        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                isTouchDown = true
                resetIdleFadeTimer()
                startX = event.rawX
                startY = event.rawY
                lastMoveRawX = event.rawX
                lastMoveRawY = event.rawY
                lastSlideY = event.rawY
                accumulatedDy = 0f
                isSlidingSeek = false
                isSlidingVolume = false
                isScrollingApp = false
                isTopHalf = event.y < height / 2
                dragStartRawY = event.rawY
                downTime = System.currentTimeMillis()
                hasPassedThreshold = false
                isTriggered = false
                isDragMode = false

                // Schedule long-press ONLY if long-press action is configured
                if (panelPrefs.longPressAction != PanelPreferences.ACTION_NONE) {
                    handler.postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout().toLong())
                }

                // Animate scale on down ONLY if an active tap or long-press action exists!
                if (showPill && (hasAnyTapAction() || panelPrefs.longPressAction != PanelPreferences.ACTION_NONE)) {
                    animate().scaleX(0.85f).scaleY(0.95f).setDuration(100).start()
                }

                // Record current window Y for drag baseline (fallback)
                val params = layoutParams as? WindowManager.LayoutParams
                dragStartWindowY = params?.y?.toFloat() ?: 0f

                return true
            }

            MotionEvent.ACTION_MOVE -> {
                lastMoveRawX = event.rawX
                lastMoveRawY = event.rawY
                val totalDy = event.rawY - dragStartRawY
                val currentY = event.rawY
                val dySinceLast = currentY - lastSlideY
                lastSlideY = currentY

                // ── Drag-reposition mode ──────────────────────────────────────
                if (isDragMode) {
                    val params = layoutParams as? WindowManager.LayoutParams
                    if (params != null) {
                        val screenH = resources.displayMetrics.heightPixels
                        val safeMargin = (10 * density).toInt()
                        
                        // Relative movement: NewPos = StartPos + (CurrentFinger - StartFinger)
                        val dy = event.rawY - dragStartRawY
                        val maxOffset = ((screenH / 2f) - (height / 2f) - safeMargin).coerceAtLeast(0f)
                        
                        val newY = (dragStartWindowY + dy).toInt()
                            .coerceIn(-maxOffset.toInt(), maxOffset.toInt())
                        
                        if (params.y != newY) {
                            params.y = newY
                            updateLayoutSafely(params)
                        }
                    }

                    // Flip side based on absolute screen position
                    val screenW = resources.displayMetrics.widthPixels
                    val leftThreshold = screenW * 0.35f
                    val rightThreshold = screenW * 0.65f
                    
                    if (isRightSide && event.rawX < leftThreshold) {
                        flipSide(PanelPreferences.SIDE_LEFT)
                        // Reset drag start X when flipping to prevent immediate flip back
                        dragStartRawX = event.rawX 
                    } else if (!isRightSide && event.rawX > rightThreshold) {
                        flipSide(PanelPreferences.SIDE_RIGHT)
                        dragStartRawX = event.rawX
                    }
                    return true
                }

                // ── Slide Seek Gesture (Volume/Brightness) ────────────────────
                val slideEnabled = panelPrefs.slideBrightnessEnabled || panelPrefs.slideVolumeEnabled
                val absDx = Math.abs(event.rawX - startX)
                val absDyFromStart = Math.abs(currentY - startY)

                if (slideEnabled && !hasPassedThreshold && !isTriggered && !isScrollingApp) {
                    if (!isSlidingSeek && absDyFromStart > triggerThreshold / 2 && absDyFromStart > absDx * 2) {
                        // Volume/Brightness takes priority OVER the open-panel gesture
                        val volumeOn = panelPrefs.slideVolumeEnabled
                        val brightnessOn = panelPrefs.slideBrightnessEnabled
                        
                        isSlidingVolume = when {
                            volumeOn && brightnessOn -> isTopHalf 
                            volumeOn -> true
                            else -> false
                        }
                        
                        isSlidingSeek = true
                        accumulatedDy = 0f 
                        handler.removeCallbacks(longPressRunnable)
                        handler.removeCallbacks(holdRunnable)
                        vibrateHaptic(10)
                    }

                    if (isSlidingSeek) {
                        accumulatedDy += dySinceLast
                        val sensitivity = panelPrefs.slideSensitivity.coerceIn(1, 200)
                        val multiplier = 100f / sensitivity
                        
                        if (isSlidingVolume) {
                            val pixelsPerUnit = (25f * density * multiplier).coerceAtLeast(1f)
                            if (Math.abs(accumulatedDy) >= pixelsPerUnit) {
                                val units = (accumulatedDy / pixelsPerUnit).toInt()
                                onAdjustVolume?.invoke(-units)
                                accumulatedDy -= units * pixelsPerUnit
                            }
                        } else {
                            val pixelsPerUnit = (3f * density * multiplier).coerceAtLeast(1f)
                            if (Math.abs(accumulatedDy) >= pixelsPerUnit) {
                                val units = (accumulatedDy / pixelsPerUnit).toInt()
                                onAdjustBrightness?.invoke(-units)
                                accumulatedDy -= units * pixelsPerUnit
                            }
                        }
                        return true
                    }
                } else if (!slideEnabled && !hasPassedThreshold && !isTriggered) {
                    // Edge seek is DISABLED, but user is moving vertically (scrolling foreground app)
                    if (!isScrollingApp && absDyFromStart > triggerThreshold / 2 && absDyFromStart > absDx * 2) {
                        isScrollingApp = true
                        handler.removeCallbacks(longPressRunnable)
                        handler.removeCallbacks(holdRunnable)
                        if (showPill) {
                            animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                        }
                    }
                }

                // If user is vertically scrolling through the background app, ignore sidebar open
                if (isScrollingApp) {
                    return true
                }

                // ── Normal panel-open gesture ─────────────────────────────────
                if (!panelPrefs.gesturesEnabled || isTriggered) return true
                val dx = if (isRightSide) (startX - event.rawX) else (event.rawX - startX)
                
                // Sensitivity scaling: 100% = base (16dp), 200% = 8dp, 50% = 32dp
                val sensitivity = panelPrefs.swipeSensitivity.coerceIn(10, 300)
                val baseThreshold = 16 * density
                val scaledThreshold = baseThreshold * (100f / sensitivity)
                
                val effectiveThreshold = if (isGameActive && panelPrefs.deliberateGestureInGames) {
                    scaledThreshold * 2.5f 
                } else {
                    scaledThreshold
                }

                // Tolerance for horizontal movement before cancelling long-press
                // We double it to allow for more natural finger roll/wobble when trying to move handle
                if (dx > triggerThreshold * 2.5f) {
                    handler.removeCallbacks(longPressRunnable)
                }
                
                // Tolerance for vertical movement before cancelling long-press
                // Very generous vertical tolerance (4x) so users can start moving without cancellation
                if (!hasPassedThreshold && Math.abs(totalDy) > triggerThreshold * 4f && Math.abs(totalDy) > Math.abs(event.rawX - startX) * 2f) {
                    handler.removeCallbacks(longPressRunnable)
                }

                if (!hasPassedThreshold && dx > effectiveThreshold) {
                    hasPassedThreshold = true
                    handler.removeCallbacks(longPressRunnable)
                    
                    val effectiveHoldTime = if (isGameActive && panelPrefs.deliberateGestureInGames) {
                        holdDurationMs * 2 
                    } else {
                        holdDurationMs
                    }
                    
                    handler.postDelayed(holdRunnable, effectiveHoldTime)
                    if (showPill) {
                        animate().scaleX(0.7f).scaleY(0.9f).setDuration(effectiveHoldTime).start()
                    }
                }

                if (hasPassedThreshold && dx < 4 * density) {
                    hasPassedThreshold = false
                    handler.removeCallbacks(holdRunnable)
                    if (showPill) {
                        animate().scaleX(0.85f).scaleY(0.95f).setDuration(80).start()
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isTouchDown = false
                handler.removeCallbacks(holdRunnable)
                handler.removeCallbacks(longPressRunnable)

                if (isDragMode) {
                    saveFinalPosition()
                    isDragMode = false

                    // Proportional snap-back easing (borrowed from QuickBall)
                    val screenW = resources.displayMetrics.widthPixels.toFloat()
                    val snapDistance = Math.abs(event.rawX - (if (isRightSide) screenW else 0f))
                    val snapDuration = ((snapDistance / screenW) * 350f).coerceIn(180f, 320f).toLong()

                    animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(snapDuration)
                        .setInterpolator(android.view.animation.PathInterpolator(0.4f, 0f, 0.2f, 1f))
                        .start()
                    return true
                }

                if (showPill) {
                    animate().scaleX(1f).scaleY(1f).setDuration(150).start()
                }

                if (hasPassedThreshold && !isTriggered) {
                    triggerPanel()
                    isTriggered = true
                }

                if (event.action == MotionEvent.ACTION_UP && !isTriggered) {
                    val duration = System.currentTimeMillis() - downTime
                    if (isScrollingApp) {
                        // User was scrolling the background app!
                        val gestureDuration = duration.coerceIn(50L, 300L)
                        val endX = event.rawX
                        val endY = event.rawY
                        passThroughGesture(
                            accessibilityTimeoutMs = gestureDuration + 100L,
                            shellTimeoutMs = gestureDuration + 600L,
                            accessibilityDispatch = {
                                PanelAccessibilityService.dispatchScroll(startX, startY, endX, endY, gestureDuration)
                            },
                            shellDispatch = { onComplete ->
                                AutomationManager.swipe(startX, startY, endX, endY, gestureDuration, onComplete)
                            }
                        )
                    } else if (!hasPassedThreshold && !isSlidingSeek) {
                        if (duration < ViewConfiguration.getLongPressTimeout()) {
                            if (hasAnyTapAction()) {
                                handleTap()
                            } else {
                                // No tap action in Smart Edge: dispatch tap to foreground app
                                val tapX = event.rawX
                                val tapY = event.rawY
                                passThroughGesture(
                                    accessibilityTimeoutMs = 150L,
                                    shellTimeoutMs = 600L,
                                    accessibilityDispatch = {
                                        PanelAccessibilityService.dispatchTap(tapX, tapY)
                                    },
                                    shellDispatch = { onComplete ->
                                        AutomationManager.tap(tapX, tapY, onComplete)
                                    }
                                )
                            }
                        } else if (panelPrefs.longPressAction == PanelPreferences.ACTION_NONE) {
                            // Long press held but disabled in Smart Edge: dispatch long press to foreground app
                            passThroughGesture(
                                accessibilityTimeoutMs = 550L,
                                shellTimeoutMs = 1100L,
                                accessibilityDispatch = {
                                    PanelAccessibilityService.dispatchLongPress(startX, startY)
                                },
                                shellDispatch = { onComplete ->
                                    AutomationManager.swipe(startX, startY, startX, startY, 500L, onComplete)
                                }
                            )
                        }
                    }
                }

                isSlidingSeek = false
                isSlidingVolume = false
                isScrollingApp = false
                hasPassedThreshold = false
                resetIdleFadeTimer()
                return true
            }
        }
        return true
    }

    private fun flipSide(newSide: String) {
        if ((newSide == PanelPreferences.SIDE_RIGHT) == isRightSide) return

        vibrateHaptic(30)
        isRightSide = newSide == PanelPreferences.SIDE_RIGHT

        val params = layoutParams as? WindowManager.LayoutParams ?: return
        params.gravity = if (isRightSide) Gravity.END or Gravity.CENTER_VERTICAL
                        else Gravity.START or Gravity.CENTER_VERTICAL

        updateLayoutSafely(params)
        
        // If we are dragging, re-snapshot coordinates because the gravity change
        // might have shifted the relative center of the Y axis on some devices.
        if (isDragMode) {
            dragStartWindowY = params.y.toFloat()
            dragStartRawY = lastMoveRawY
            dragStartRawX = lastMoveRawX
        }

        updatePill()
    }

    private fun saveFinalPosition() {
        val params = layoutParams as? WindowManager.LayoutParams ?: return
        val offsetDp = (params.y / density).toInt()
        panelPrefs.handleVerticalOffset = offsetDp

        // Compute Y fraction (0.0 to 1.0) based on screen height for orientation independence
        val screenH = resources.displayMetrics.heightPixels
        if (screenH > 0) {
            val fraction = (params.y.toFloat() / screenH + 0.5f).coerceIn(0.05f, 0.95f)
            val isLandscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            if (isLandscape) {
                panelPrefs.handleYFractionLandscape = fraction
            } else {
                panelPrefs.handleYFraction = fraction
            }
        }

        val newSide = if (isRightSide) PanelPreferences.SIDE_RIGHT else PanelPreferences.SIDE_LEFT
        if (panelPrefs.panelSide != newSide) {
            panelPrefs.panelSide = newSide
            onSideChanged?.invoke(newSide)
        }
    }

    private fun vibrateHaptic(durationMs: Long = 25) {
        ActionDispatcher.vibrateHaptic(context, panelPrefs, durationMs)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (panelPrefs.pillStyle == PanelPreferences.PILL_STYLE_ARC) {
            updateArcBounds()
            invalidate()
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            systemGestureExclusionRects = listOf(Rect(0, 0, width, height))
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        restoreTouchableRunnable?.let { handler.removeCallbacks(it) }
        restoreTouchableRunnable = null
        imeAnimator?.cancel()
        imeAnimator = null
        internalInsetsListenerProxy?.let { proxy ->
            try {
                val listenerClass = Class.forName("android.view.ViewTreeObserver\$OnComputeInternalInsetsListener")
                val removeMethod = android.view.ViewTreeObserver::class.java.getMethod("removeOnComputeInternalInsetsListener", listenerClass)
                removeMethod.invoke(viewTreeObserver, proxy)
            } catch (e: Throwable) {}
            internalInsetsListenerProxy = null
        }
    }

    fun updateFromPrefs() {
        restoreTouchableRunnable?.let { handler.removeCallbacks(it) }
        restoreTouchableRunnable = null
        val prefs = PanelPreferences(context)
        isRightSide = prefs.panelSide == PanelPreferences.SIDE_RIGHT
        showPill = prefs.showPill
        imeAnimator?.cancel()
        isImeShifted = false

        if (!isTempHighAlpha) {
            alpha = prefs.panelOpacity / 100f
        }

        val params = layoutParams as? WindowManager.LayoutParams
        if (params != null) {
            val h = if (showPill) (prefs.handleHeight * density).toInt()
                    else (prefs.handleHeight * 1.5f * density).toInt()

            params.y = computeConfiguredTargetY(prefs)
            params.width = (prefs.handleWidth * density).toInt()
            params.height = h

            if (!hasAnyActiveTriggers()) {
                params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            } else {
                params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            }

            updateLayoutSafely(params)
        }
        updatePill()
    }
}
