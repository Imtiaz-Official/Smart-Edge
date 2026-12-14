package com.imi.smartedge.sidebar.panel

import android.app.Activity
import android.app.AppOpsManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.google.android.material.color.MaterialColors
import com.google.android.material.snackbar.Snackbar
import java.lang.reflect.Method

private const val TAG_MODERN_TOAST = "smart_edge_modern_toast"

private var activeOverlayToast: View? = null
private var activeOverlayDismiss: Runnable? = null
private val toastMainHandler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

internal object PendingToastBus {
    private var pendingMessage: String? = null
    private var pendingLong: Boolean = false

    fun enqueue(message: String, isLong: Boolean = false) {
        pendingMessage = message
        pendingLong = isLong
    }

    fun consume(): Pair<String, Boolean>? {
        val msg = pendingMessage ?: return null
        val isLong = pendingLong
        pendingMessage = null
        pendingLong = false
        return msg to isLong
    }
}

fun Activity.scheduleToastAfterRecreate(message: String, isLong: Boolean = false) {
    PendingToastBus.enqueue(message, isLong)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun View.findToastHost(): ViewGroup? {
    val activity = context.findActivity()
    val ownRoot = rootView
    if (activity != null && ownRoot === activity.window?.decorView) {
        activity.findViewById<ViewGroup>(android.R.id.content)?.let { return it }
    }
    var current: View? = this
    var lastFrame: FrameLayout? = null
    while (current != null) {
        if (current is FrameLayout) lastFrame = current
        val parent = current.parent
        current = if (parent is View) parent else null
    }
    return lastFrame ?: (ownRoot as? ViewGroup)
}

private enum class ToastTone { SUCCESS, ERROR, INFO }

private fun classifyToastTone(message: String): ToastTone {
    val lower = message.lowercase()
    return when {
        listOf("fail", "error", "invalid", "could not", "not found", "required", "does not support", "falló", "tidak ditemukan")
            .any { lower.contains(it) } -> ToastTone.ERROR
        listOf("copied", "saved", "reset", "restored", "imported", "cleared", "added", "sent", "disalin", "tersimpan", "berhasil")
            .any { lower.contains(it) } -> ToastTone.SUCCESS
        else -> ToastTone.INFO
    }
}

/**
 * Displays a modern floating frosted acrylic capsule toast inside the host window
 * with dynamic accent / semantic status badge and smooth entrance/exit motion.
 */
fun View.showModernToast(message: String, duration: Int = Snackbar.LENGTH_SHORT) {
    val host = findToastHost()
    if (host == null) {
        val len = if (duration == Snackbar.LENGTH_LONG) android.widget.Toast.LENGTH_LONG else android.widget.Toast.LENGTH_SHORT
        android.widget.Toast.makeText(context.applicationContext, message, len).show()
        return
    }

    // Dismiss any active toast capsule smoothly before showing the next one
    for (i in host.childCount - 1 downTo 0) {
        val child = host.getChildAt(i)
        if (child.tag == TAG_MODERN_TOAST) {
            child.animate().cancel()
            host.removeViewAt(i)
        }
    }

    val density = resources.displayMetrics.density
    val isDark = isModernToastDark(context)
    val fallbackBg = if (isDark) 0xFF1F222C.toInt() else Color.WHITE
    val fallbackText = if (isDark) 0xFFECEEF4.toInt() else 0xFF111318.toInt()
    val fallbackPrimary = resolveToastAccentFallback(context, isDark)

    val surfaceBase = MaterialColors.getColor(
        this,
        com.google.android.material.R.attr.colorSurfaceContainerHigh,
        fallbackBg
    )
    val textColor = MaterialColors.getColor(
        this,
        com.google.android.material.R.attr.colorOnSurface,
        fallbackText
    )
    val colorPrimary = MaterialColors.getColor(
        this,
        com.google.android.material.R.attr.colorPrimary,
        fallbackPrimary
    )

    val container = buildModernToastCapsule(
        context = context,
        message = message,
        isDark = isDark,
        surfaceBase = surfaceBase,
        textColor = textColor,
        colorPrimary = colorPrimary
    )

    val navInsetBottom = ViewCompat.getRootWindowInsets(host)
        ?.getInsets(WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.ime())
        ?.bottom ?: 0
    val bottomMargin = (26 * density).toInt() + navInsetBottom

    val lp = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
        Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
    ).apply {
        leftMargin = (20 * density).toInt()
        rightMargin = (20 * density).toInt()
        this.bottomMargin = bottomMargin
    }

    container.alpha = 0f
    container.translationY = 18f * density
    container.scaleX = 0.94f
    container.scaleY = 0.94f

    host.addView(container, lp)

    container.animate()
        .alpha(1f)
        .translationY(0f)
        .scaleX(1f)
        .scaleY(1f)
        .setDuration(220L)
        .setInterpolator(FastOutSlowInInterpolator())
        .start()

    val dismissDelayMs = if (duration == Snackbar.LENGTH_LONG) 3400L else 2200L
    val dismissRunnable = Runnable {
        if (container.parent != null) {
            container.animate()
                .alpha(0f)
                .translationY(10f * density)
                .scaleX(0.96f)
                .scaleY(0.96f)
                .setDuration(180L)
                .withEndAction {
                    (container.parent as? ViewGroup)?.removeView(container)
                }
                .start()
        }
    }
    container.setOnClickListener {
        container.removeCallbacks(dismissRunnable)
        dismissRunnable.run()
    }
    container.postDelayed(dismissRunnable, dismissDelayMs)
}

fun Context.showModernToast(message: String, isLong: Boolean = false) {
    val runAction = Runnable {
        val duration = if (isLong) Snackbar.LENGTH_LONG else Snackbar.LENGTH_SHORT
        val activityRoot = findActivity()?.takeIf { !it.isFinishing && !it.isDestroyed }
            ?.findViewById<View>(android.R.id.content)
        if (activityRoot != null) {
            activityRoot.showModernToast(message, duration)
            return@Runnable
        }

        if (showModernOverlayToast(message, isLong)) {
            return@Runnable
        }

        val len = if (isLong) android.widget.Toast.LENGTH_LONG else android.widget.Toast.LENGTH_SHORT
        android.widget.Toast.makeText(applicationContext, message, len).show()
    }
    if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
        runAction.run()
    } else {
        toastMainHandler.post(runAction)
    }
}

private fun isModernToastDark(context: Context): Boolean {
    return when (PanelPreferences(context).themeMode) {
        PanelPreferences.MODE_LIGHT -> false
        PanelPreferences.MODE_DARK -> true
        else -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }
}

private fun resolveToastAccentFallback(context: Context, isDark: Boolean): Int {
    val prefs = PanelPreferences(context)
    if (prefs.dynamicColorEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        try {
            return androidx.core.content.ContextCompat.getColor(
                context,
                if (isDark) android.R.color.system_accent1_300 else android.R.color.system_accent1_600
            )
        } catch (_: Throwable) {}
    }
    if (prefs.appAccentPreset == PanelPreferences.ACCENT_CUSTOM) {
        return AppAccentHelper.parseCustomColor(prefs.appAccentCustomHex)
    }
    return AppAccentHelper.PRESETS.firstOrNull { it.key == prefs.appAccentPreset }?.swatchColor
        ?: if (isDark) 0xFFA5A1FF.toInt() else 0xFF4F46E5.toInt()
}

private fun buildModernToastCapsule(
    context: Context,
    message: String,
    isDark: Boolean,
    surfaceBase: Int,
    textColor: Int,
    colorPrimary: Int
): LinearLayout {
    val density = context.resources.displayMetrics.density
    val cardBg = if (isDark) {
        ColorUtils.compositeColors(ColorUtils.setAlphaComponent(Color.WHITE, 14), surfaceBase or (0xFF shl 24))
    } else {
        Color.WHITE
    }
    val cardBorder = if (isDark) 0x26FFFFFF else 0x1A000000

    val tone = classifyToastTone(message)
    val accentColor = when (tone) {
        ToastTone.SUCCESS -> if (isDark) 0xFF34D399.toInt() else 0xFF059669.toInt()
        ToastTone.ERROR -> if (isDark) 0xFFFB7185.toInt() else 0xFFE11D48.toInt()
        ToastTone.INFO -> colorPrimary
    }
    val iconRes = when (tone) {
        ToastTone.SUCCESS -> R.drawable.ic_check
        ToastTone.ERROR -> R.drawable.ic_clear
        ToastTone.INFO -> R.drawable.ic_check
    }

    return LinearLayout(context).apply {
        tag = TAG_MODERN_TOAST
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(
            (12 * density).toInt(),
            (10 * density).toInt(),
            (16 * density).toInt(),
            (10 * density).toInt()
        )
        background = GradientDrawable().apply {
            cornerRadius = 24f * density
            setColor(cardBg)
            setStroke((1f * density).toInt().coerceAtLeast(1), cardBorder)
        }
        elevation = 8f * density
        isClickable = true
        isFocusable = false

        val badgeSize = (22 * density).toInt()
        val badge = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(badgeSize, badgeSize).apply {
                marginEnd = (10 * density).toInt()
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(ColorUtils.setAlphaComponent(accentColor, if (isDark) 52 else 36))
            }
            addView(ImageView(context).apply {
                layoutParams = FrameLayout.LayoutParams((13 * density).toInt(), (13 * density).toInt(), Gravity.CENTER)
                setImageResource(iconRes)
                imageTintList = ColorStateList.valueOf(accentColor)
            })
        }
        addView(badge)

        val maxTextWidth = (context.resources.displayMetrics.widthPixels - (96 * density)).toInt()
            .coerceAtMost((310 * density).toInt())
            .coerceAtLeast((160 * density).toInt())

        addView(TextView(context).apply {
            text = message
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxWidth = maxTextWidth
            maxLines = 3
            setLineSpacing(0f, 1.12f)
        })
    }
}

private fun Context.showModernOverlayToast(message: String, isLong: Boolean): Boolean {
    val windowType = when {
        this is android.accessibilityservice.AccessibilityService ->
            android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        Settings.canDrawOverlays(this) ->
            android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else -> return false
    }

    val wm = getSystemService(Context.WINDOW_SERVICE) as? android.view.WindowManager ?: return false
    val appCtx = applicationContext
    val density = resources.displayMetrics.density
    val isDark = isModernToastDark(appCtx)
    val surfaceBase = if (isDark) 0xFF1F222C.toInt() else Color.WHITE
    val textColor = if (isDark) 0xFFECEEF4.toInt() else 0xFF111318.toInt()
    val colorPrimary = resolveToastAccentFallback(appCtx, isDark)

    // Remove previous overlay toast cleanly before presenting the next one.
    activeOverlayDismiss?.let { toastMainHandler.removeCallbacks(it) }
    activeOverlayDismiss = null
    activeOverlayToast?.let { old ->
        old.animate().cancel()
        try {
            if (old.isAttachedToWindow) wm.removeViewImmediate(old)
        } catch (_: Throwable) {}
    }
    activeOverlayToast = null

    val wrapper = FrameLayout(appCtx)
    val capsule = buildModernToastCapsule(appCtx, message, isDark, surfaceBase, textColor, colorPrimary)
    wrapper.addView(
        capsule,
        FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT).apply {
            val hMargin = (20 * density).toInt()
            leftMargin = hMargin
            rightMargin = hMargin
            topMargin = (8 * density).toInt()
            bottomMargin = (8 * density).toInt()
        }
    )

    val lp = android.view.WindowManager.LayoutParams(
        android.view.WindowManager.LayoutParams.WRAP_CONTENT,
        android.view.WindowManager.LayoutParams.WRAP_CONTENT,
        windowType,
        android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        android.graphics.PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        y = (76 * density).toInt()
    }

    return try {
        wm.addView(wrapper, lp)
        activeOverlayToast = wrapper
        capsule.alpha = 0f
        capsule.translationY = 18f * density
        capsule.scaleX = 0.94f
        capsule.scaleY = 0.94f
        capsule.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(220L)
            .setInterpolator(FastOutSlowInInterpolator())
            .start()

        val dismissDelayMs = if (isLong) 3400L else 2200L
        val dismissRunnable = Runnable {
            capsule.animate()
                .alpha(0f)
                .translationY(10f * density)
                .scaleX(0.96f)
                .scaleY(0.96f)
                .setDuration(180L)
                .withEndAction {
                    try {
                        if (wrapper.isAttachedToWindow) wm.removeViewImmediate(wrapper)
                    } catch (_: Throwable) {}
                    if (activeOverlayToast === wrapper) {
                        activeOverlayToast = null
                        activeOverlayDismiss = null
                    }
                }
                .start()
        }
        activeOverlayDismiss = dismissRunnable
        toastMainHandler.postDelayed(dismissRunnable, dismissDelayMs)
        true
    } catch (_: Throwable) {
        false
    }
}

/**
 * Smoothly scrolls the container so targetView (and its section header if enclosed) 
 * is positioned comfortably below the top edge with generous breathing room,
 * and triggers a highlight pulse.
 */
fun ViewGroup.scrollToTargetView(targetView: View, postDelay: Long = 300L) {
    postDelayed({
        val rect = android.graphics.Rect()
        targetView.getDrawingRect(rect)
        offsetDescendantRectToMyCoords(targetView, rect)

        val currentScrollY = when (this) {
            is android.widget.ScrollView -> this.scrollY
            is androidx.core.widget.NestedScrollView -> this.scrollY
            else -> 0
        }

        val absoluteY = currentScrollY + rect.top

        // If targetView is inside a section or CardView, check if the section/card header
        // is just above it so we don't clip the section title
        var containerTopOffset = 0
        var p: android.view.ViewParent? = targetView.parent
        while (p != null && p != this) {
            if (p is View) {
                val pView = p
                val idName = if (pView.id != View.NO_ID) {
                    try { resources.getResourceEntryName(pView.id) } catch (e: Exception) { "" }
                } else ""

                if (pView is com.google.android.material.card.MaterialCardView || 
                    idName.startsWith("layoutShowAppNames") || 
                    idName.startsWith("feature_") || 
                    idName.startsWith("layout_")) {
                    val pRect = android.graphics.Rect()
                    pView.getDrawingRect(pRect)
                    offsetDescendantRectToMyCoords(pView, pRect)
                    val pAbsoluteY = currentScrollY + pRect.top
                    val diff = absoluteY - pAbsoluteY
                    val maxHeaderOffset = (140 * resources.displayMetrics.density).toInt()
                    if (diff in 1..maxHeaderOffset) {
                        containerTopOffset = diff
                    }
                    if (pView is com.google.android.material.card.MaterialCardView) {
                        break
                    }
                }
            }
            p = p.parent
        }

        // Generous, comfortable margin from the viewport top (36dp)
        val margin = (36 * resources.displayMetrics.density).toInt()
        val targetScrollY = (absoluteY - containerTopOffset - margin).coerceAtLeast(0)

        when (this) {
            is android.widget.ScrollView -> this.smoothScrollTo(0, targetScrollY)
            is androidx.core.widget.NestedScrollView -> this.smoothScrollTo(0, targetScrollY)
        }
        targetView.highlightView()
    }, postDelay)
}

/**
 * Highly visible modern highlight animation for search results.
 * Uses a prominent rounded foreground pill that fades out, plus a gentle bounce.
 */
fun View.highlightView() {
    val typedValue = android.util.TypedValue()
    // Use colorPrimary for maximum contrast and brand consistency
    context.theme.resolveAttribute(com.google.android.material.R.attr.colorPrimary, typedValue, true)
    val highlightColor = typedValue.data
    
    // 1. Attention-grabbing Bounce
    this.animate()
        .scaleX(1.05f)
        .scaleY(1.05f)
        .setDuration(200)
        .setInterpolator(android.view.animation.OvershootInterpolator())
        .withEndAction {
            this.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(300)
                .setInterpolator(android.view.animation.DecelerateInterpolator())
                .start()
        }
        .start()

    // 2. High-visibility rounded flash overlay
    val flashDrawable = android.graphics.drawable.GradientDrawable().apply {
        shape = android.graphics.drawable.GradientDrawable.RECTANGLE
        cornerRadius = 12f * resources.displayMetrics.density // Modern 12dp rounded corners
        setColor(highlightColor)
    }

    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
        val originalForeground = this.foreground
        this.foreground = flashDrawable
        
        android.animation.ValueAnimator.ofInt(120, 0).apply { // ~45% opacity
            duration = 1800
            startDelay = 200 // Hold peak color for a moment
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { animator ->
                flashDrawable.alpha = (animator.animatedValue as? Int) ?: 0
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    this@highlightView.foreground = originalForeground
                }
            })
            start()
        }
    } else {
        val originalBackground = this.background
        val layerDrawable = if (originalBackground != null) {
            android.graphics.drawable.LayerDrawable(arrayOf(originalBackground, flashDrawable))
        } else {
            flashDrawable
        }
        this.background = layerDrawable

        android.animation.ValueAnimator.ofInt(120, 0).apply {
            duration = 1800
            startDelay = 200
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { animator ->
                flashDrawable.alpha = (animator.animatedValue as? Int) ?: 0
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    this@highlightView.background = originalBackground
                }
            })
            start()
        }
    }
}

    /**
    * Opens the accessibility settings. On Android 12+, it deep-links directly to 
 * this app's specific service toggle. On older versions, it opens the general
 * list and attempts to highlight this app if the OEM supports it.
 */
fun Context.openAccessibilitySettings() {
    val componentName = android.content.ComponentName(this, PanelAccessibilityService::class.java)
    val flattenedName = componentName.flattenToString()
    
    // We'll try the most specific action first (Android 12+)
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS").apply {
            putExtra(Intent.EXTRA_COMPONENT_NAME, flattenedName)
            // System highlight/flash tricks for modern Android
            putExtra(":settings:fragment_args_key", flattenedName)
            putExtra(":settings:show_fragment_args", Bundle().apply {
                putString(":settings:fragment_args_key", flattenedName)
            })
            // Force highlighting the specific preference
            putExtra("highlight_key", flattenedName)
        }
    } else {
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            putExtra(":settings:fragment_args_key", flattenedName)
            putExtra(":settings:show_fragment_args", Bundle().apply {
                putString(":settings:fragment_args_key", flattenedName)
            })
            putExtra("EXTRA_FRAGMENT_ARG_KEY", flattenedName)
            putExtra("EXTRA_SHOW_FRAGMENT_ARGUMENTS", Bundle().apply {
                putString(":settings:fragment_args_key", flattenedName)
            })
            // Legacy highlight key
            putExtra("highlight_key", flattenedName)
        }
    }
    
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    
    try {
        startActivity(intent)
    } catch (e: Exception) {
        // Fallback 1: Specifically for Xiaomi/MIUI/HyperOS to open the "Downloaded Apps" section
        if (MIUIUtils.isMIUI()) {
            try {
                val miuiIntent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra(":settings:show_fragment", "com.android.settings.accessibility.AccessibilitySettingsForUnderO")
                }
                startActivity(miuiIntent)
                return
            } catch (e2: Exception) {
                // Ignore and fall through to other fallbacks
            }
        }

        // Fallback 2: Specifically for Vivo/OriginOS/Chinese ROMs which often 
        // have a dedicated "Downloaded Services" or "Installed Apps" list.
        try {
            val vivoIntent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                // This extra often forces the "Downloaded Apps" section to open on Funtouch/OriginOS
                putExtra(":settings:show_fragment_args", Bundle().apply {
                    putString(":settings:fragment_args_key", flattenedName)
                })
            }
            startActivity(vivoIntent)
        } catch (e2: Exception) {
            // Ultimate fallback to general settings
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e3: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
}

object MIUIUtils {
    private const val OP_AUTO_START = 10008

    fun isAutoStartEnabled(context: Context): Boolean {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        return try {
            val method: Method = AppOpsManager::class.java.getMethod(
                "checkOpNoThrow",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                String::class.java
            )
            val result = method.invoke(
                ops,
                OP_AUTO_START,
                Binder.getCallingUid(),
                context.packageName
            ) as Int
            result == AppOpsManager.MODE_ALLOWED
        } catch (e: Exception) {
            false
        }
    }

    fun isMIUI(): Boolean {
        return try {
            val manufacturer = android.os.Build.MANUFACTURER.lowercase()
            val property = Class.forName("android.os.SystemProperties")
                .getMethod("get", String::class.java)
                .invoke(null, "ro.miui.ui.version.name")
                .toString()
            manufacturer.contains("xiaomi") || property.isNotEmpty()
        } catch (e: Exception) {
            false
        }
    }
}

object VivoUtils {
    private const val OP_AUTO_START = 10002

    fun isAutoStartEnabled(context: Context): Boolean {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        return try {
            val method: Method = AppOpsManager::class.java.getMethod(
                "checkOpNoThrow",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                String::class.java
            )
            val result = method.invoke(
                ops,
                OP_AUTO_START,
                Binder.getCallingUid(),
                context.packageName
            ) as Int
            result == AppOpsManager.MODE_ALLOWED
        } catch (e: Exception) {
            false
        }
    }

    fun isVivo(): Boolean {
        val manufacturer = android.os.Build.MANUFACTURER.lowercase()
        return manufacturer.contains("vivo") || manufacturer.contains("iqoo")
    }
}

/**
 * Checks if 'Enable freeform windows' is turned on in Developer Options.
 */
fun Context.isFreeformEnabled(): Boolean {
    if (VivoUtils.isVivo()) return true
    val freeformPref = android.provider.Settings.Global.getInt(contentResolver, "freeform_window_management", 0) != 0
    val freeformSupport = android.provider.Settings.Global.getInt(contentResolver, "enable_freeform_support", 0) != 0
    val forceResizable = android.provider.Settings.Global.getInt(contentResolver, "force_resizable_activities", 0) != 0

    // Relaxed check: if any of the core freeform toggles are enabled.
    return freeformPref || freeformSupport || forceResizable
}
/**
 * Attempts to open Developer Options and highlight the Freeform windows toggle.
 */
fun Context.openFreeformDeveloperSettings() {
    val highlightKey = "freeform_window_management"
    val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Modern Android highlight keys
        putExtra(":settings:fragment_args_key", highlightKey)
        putExtra(":settings:show_fragment_args", Bundle().apply {
            putString(":settings:fragment_args_key", highlightKey)
        })
        putExtra("highlight_key", highlightKey)
        putExtra("EXTRA_FRAGMENT_ARG_KEY", highlightKey)
        putExtra("EXTRA_SHOW_FRAGMENT_ARGUMENTS", Bundle().apply {
            putString(":settings:fragment_args_key", highlightKey)
        })
    }
    
    try {
        startActivity(intent)
    } catch (e: Exception) {
        // Fallback to general developer settings if deep-link fails
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e2: Exception) {
            showModernToast("Developer Options not found")
        }
    }
}

/**
 * Attempts to write a Global system setting. Requires WRITE_SECURE_SETTINGS.
 */
fun Context.putGlobalSetting(setting: String, value: Int): Boolean {
    return try {
        android.provider.Settings.Global.putInt(contentResolver, setting, value)
        true
    } catch (e: SecurityException) {
        false
    }
}

/**
 * Calculates an automatic scaling factor based on screen size and orientation.
 * Returns 1.0f for all devices to keep original sizes as requested.
 */
fun Context.getAutoScalingFactor(): Float {
    return 1.0f
}

/**
 * Detects if an app's primary activity prefers landscape orientation.
 */
fun Context.isLandscapeApp(packageName: String): Boolean {
    return try {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return false
        val componentName = intent.component ?: return false
        val activityInfo = packageManager.getActivityInfo(componentName, 0)
        activityInfo.screenOrientation == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE ||
                activityInfo.screenOrientation == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE ||
                activityInfo.screenOrientation == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    } catch (e: Exception) {
        false
    }
}

/**
 * Extension to convert DP to PX.
 */
fun Context.dpToPx(dp: Int): Int {
    return (dp * resources.displayMetrics.density).toInt()
}

/**
 * Applies the selected theme mode (System, Light, Dark) to the application.
 */
fun applyAppTheme(context: Context) {
    val prefs = PanelPreferences(context)
    val mode = when (prefs.themeMode) {
        PanelPreferences.MODE_LIGHT -> androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO
        PanelPreferences.MODE_DARK -> androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES
        else -> androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
    }
    androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(mode)
}

/**
 * Checks if the app's Accessibility Service is currently running.
 */
fun Context.isAccessibilityServiceEnabled(): Boolean {
    if (PanelAccessibilityService.isRunning) return true
    
    val enabledServices = Settings.Secure.getString(
        contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false
    
    val colonSplitter = android.text.TextUtils.SimpleStringSplitter(':')
    colonSplitter.setString(enabledServices)
    
    while (colonSplitter.hasNext()) {
        val componentName = colonSplitter.next()
        if (componentName.equals("$packageName/${PanelAccessibilityService::class.java.name}", ignoreCase = true)) {
            return true
        }
    }
    return false
}

/**
 * Returns true only when a live gesture/control engine is active:
 * either the Accessibility Service is enabled OR user-enabled Native Automation
 * has active Shizuku/Root permission.
 */
fun Context.hasActiveControlEngine(panelPrefs: PanelPreferences = PanelPreferences(this)): Boolean {
    if (isAccessibilityServiceEnabled()) return true
    return panelPrefs.useAutomationForGestures && AutomationManager.isAutomationPossible()
}

/**
 * Returns true when both Draw Over Other Apps and an active control engine are available.
 */
fun Context.canRunFloatingService(panelPrefs: PanelPreferences = PanelPreferences(this)): Boolean {
    return Settings.canDrawOverlays(this) && hasActiveControlEngine(panelPrefs)
}

/**
 * Stops [FloatingPanelService] and optionally clears `service_enabled` so no stale
 * notification or overlay handle survives after Shizuku/Accessibility turns off.
 */
fun Context.stopFloatingPanelService(disablePref: Boolean = true) {
    if (disablePref) {
        PanelPreferences(this).setServiceEnabled(false, commit = true)
    }
    try {
        stopService(Intent(this, FloatingPanelService::class.java))
    } catch (_: Exception) {}
}

/**
 * Sends [FloatingPanelService.ACTION_REFRESH] only when the service is already active
 * or enabled, avoiding spurious service launches when stopped.
 */
fun Context.notifyFloatingPanelRefresh() {
    if (!FloatingPanelService.isRunning && !PanelPreferences(this).serviceEnabled) return
    val intent = Intent(this, FloatingPanelService::class.java).apply {
        action = FloatingPanelService.ACTION_REFRESH
    }
    try {
        startService(intent)
    } catch (_: Exception) {}
}

/**
 * Opens a modern Material 3 Bottom Sheet color picker with curated 1-tap swatches,
 * manual #AARRGGBB Hex input, and live HSV/alpha/brightness sliders.
 */
fun Context.openColorPicker(initialColor: Int, onPick: (Int) -> Unit) {
    val scaffold = createBottomSheetScaffold(
        title = "Choose Color",
        subtitle = "Pick a swatch, wheel color, or enter #AARRGGBB hex",
        headerIconRes = R.drawable.ic_row_palette
    )

    val colorPrimary = resolveM3Color(com.google.android.material.R.attr.colorPrimary)
    val colorOutlineVariant = resolveM3Color(com.google.android.material.R.attr.colorOutlineVariant)

    // 1. Live Swatch + Hex Input Row
    val topRow = android.widget.LinearLayout(this).apply {
        orientation = android.widget.LinearLayout.HORIZONTAL
        gravity = android.view.Gravity.CENTER_VERTICAL
        layoutParams = android.widget.LinearLayout.LayoutParams(
            android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dpToPx(12) }
    }

    val previewTile = com.skydoves.colorpickerview.AlphaTileView(this).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        setPaintColor(initialColor)
    }

    val previewCard = com.google.android.material.card.MaterialCardView(this).apply {
        layoutParams = android.widget.LinearLayout.LayoutParams(dpToPx(56), dpToPx(56)).apply {
            marginEnd = dpToPx(12)
        }
        radius = dpToPx(16).toFloat()
        cardElevation = 0f
        setContentPadding(0, 0, 0, 0)
        setCardBackgroundColor(Color.TRANSPARENT)
        strokeWidth = dpToPx(1)
        strokeColor = colorOutlineVariant
        addView(previewTile)
    }
    topRow.addView(previewCard)

    val hexInputLayout = com.google.android.material.textfield.TextInputLayout(
        this,
        null,
        com.google.android.material.R.attr.textInputOutlinedStyle
    ).apply {
        hint = "Hex Color (#AARRGGBB)"
        endIconMode = com.google.android.material.textfield.TextInputLayout.END_ICON_CLEAR_TEXT
        boxBackgroundColor = resolveModalPalette().wellBg
        setBoxCornerRadii(dpToPx(14).toFloat(), dpToPx(14).toFloat(), dpToPx(14).toFloat(), dpToPx(14).toFloat())
        layoutParams = android.widget.LinearLayout.LayoutParams(
            0,
            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
            1f
        )
    }
    val hexEditText = com.google.android.material.textfield.TextInputEditText(hexInputLayout.context).apply {
        setSingleLine()
        setText(String.format("#%08X", initialColor))
        filters = arrayOf(android.text.InputFilter.LengthFilter(9))
    }
    hexInputLayout.addView(hexEditText)
    topRow.addView(hexInputLayout)
    scaffold.bodyHost.addView(topRow)

    // 2. Quick Preset Swatches
    val quickSwatches = listOf(
        Color.TRANSPARENT,
        Color.WHITE,
        Color.parseColor("#FF181A21"),
        Color.parseColor("#FF818CF8"),
        Color.parseColor("#FF2DD4BF"),
        Color.parseColor("#FFFB7185"),
        Color.parseColor("#FFFBBF24"),
        Color.parseColor("#FF60A5FA")
    )
    val swatchRow = android.widget.LinearLayout(this).apply {
        orientation = android.widget.LinearLayout.HORIZONTAL
        gravity = android.view.Gravity.CENTER_VERTICAL
        layoutParams = android.widget.LinearLayout.LayoutParams(
            android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dpToPx(12) }
    }

    // 3. Skydoves ColorPickerView + Sliders
    val colorPickerView = com.skydoves.colorpickerview.ColorPickerView.Builder(this)
        .setInitialColor(initialColor)
        .build()
        .apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(190)
            )
        }

    val alphaSlideBar = com.skydoves.colorpickerview.sliders.AlphaSlideBar(this).apply {
        setSelectorDrawableRes(com.skydoves.colorpickerview.R.drawable.colorpickerview_wheel)
        layoutParams = android.widget.LinearLayout.LayoutParams(
            android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
            dpToPx(24)
        ).apply { topMargin = dpToPx(12) }
    }

    val brightnessSlideBar = com.skydoves.colorpickerview.sliders.BrightnessSlideBar(this).apply {
        setSelectorDrawableRes(com.skydoves.colorpickerview.R.drawable.colorpickerview_wheel)
        layoutParams = android.widget.LinearLayout.LayoutParams(
            android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
            dpToPx(24)
        ).apply { topMargin = dpToPx(8) }
    }

    colorPickerView.attachAlphaSlider(alphaSlideBar)
    colorPickerView.attachBrightnessSlider(brightnessSlideBar)

    var isUpdatingFromPicker = false
    var isUpdatingFromHex = false
    var isInitializing = true
    var currentColor = initialColor

    quickSwatches.forEachIndexed { idx, swatchColor ->
        val tile = com.skydoves.colorpickerview.AlphaTileView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPaintColor(swatchColor)
        }
        val swatchCard = com.google.android.material.card.MaterialCardView(this).apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(0, dpToPx(32), 1f).apply {
                if (idx < quickSwatches.lastIndex) marginEnd = dpToPx(6)
            }
            radius = dpToPx(16).toFloat()
            cardElevation = 0f
            setContentPadding(0, 0, 0, 0)
            setCardBackgroundColor(Color.TRANSPARENT)
            strokeWidth = dpToPx(if (swatchColor == initialColor) 2 else 1)
            strokeColor = if (swatchColor == initialColor) colorPrimary else colorOutlineVariant
            addView(tile)
            setOnClickListener {
                currentColor = swatchColor
                previewTile.setPaintColor(swatchColor)
                isUpdatingFromPicker = true
                hexEditText.setText(String.format("#%08X", swatchColor))
                isUpdatingFromPicker = false
                isUpdatingFromHex = true
                try {
                    colorPickerView.selectByHsvColor(swatchColor)
                } catch (_: Exception) {}
                isUpdatingFromHex = false
            }
        }
        swatchRow.addView(swatchCard)
    }
    scaffold.bodyHost.addView(swatchRow)

    var initialSynced = false
    brightnessSlideBar.viewTreeObserver.addOnGlobalLayoutListener(object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
        override fun onGlobalLayout() {
            if (initialSynced) return
            if (colorPickerView.width > 0 && alphaSlideBar.width > 0 && brightnessSlideBar.width > 0) {
                initialSynced = true
                brightnessSlideBar.viewTreeObserver.removeOnGlobalLayoutListener(this)
                colorPickerView.post {
                    try {
                        colorPickerView.selectByHsvColor(initialColor)
                    } catch (_: Exception) {}
                    colorPickerView.post {
                        currentColor = initialColor
                        previewTile.setPaintColor(initialColor)
                        isInitializing = false
                    }
                }
            }
        }
    })

    scaffold.bodyHost.addView(colorPickerView)
    scaffold.bodyHost.addView(alphaSlideBar)
    scaffold.bodyHost.addView(brightnessSlideBar)

    colorPickerView.setColorListener(object : com.skydoves.colorpickerview.listeners.ColorEnvelopeListener {
        override fun onColorSelected(envelope: com.skydoves.colorpickerview.ColorEnvelope, fromUser: Boolean) {
            if (isInitializing) return
            if (!fromUser || isUpdatingFromHex) {
                previewTile.setPaintColor(currentColor)
                return
            }

            currentColor = envelope.color
            previewTile.setPaintColor(currentColor)

            isUpdatingFromPicker = true
            val hexStr = "#" + envelope.hexCode
            if (hexEditText.text.toString().uppercase() != hexStr) {
                hexEditText.setText(hexStr)
            }
            isUpdatingFromPicker = false
        }
    })

    hexEditText.addTextChangedListener(object : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: android.text.Editable?) {
            if (isUpdatingFromPicker) return
            try {
                val colorStr = s.toString()
                val c = Color.parseColor(if (colorStr.startsWith("#")) colorStr else "#$colorStr")
                currentColor = c
                previewTile.setPaintColor(c)

                isUpdatingFromHex = true
                colorPickerView.post {
                    try {
                        colorPickerView.selectByHsvColor(c)
                    } catch (_: Exception) {
                    } finally {
                        isUpdatingFromHex = false
                    }
                }
            } catch (_: Exception) {}
        }
    })

    val btnRow = android.widget.LinearLayout(this).apply {
        orientation = android.widget.LinearLayout.HORIZONTAL
        gravity = android.view.Gravity.CENTER_VERTICAL
        layoutParams = android.widget.LinearLayout.LayoutParams(
            android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dpToPx(18) }
    }
    btnRow.addView(
        createDialogSecondaryButton(
            label = getString(android.R.string.cancel)
        ) { scaffold.dialog.dismiss() }.apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(0, dpToPx(44), 1f).apply {
                marginEnd = dpToPx(10)
            }
        }
    )
    btnRow.addView(
        com.google.android.material.button.MaterialButton(this).apply {
            text = "Apply"
            cornerRadius = dpToPx(22)
            insetTop = 0
            insetBottom = 0
            layoutParams = android.widget.LinearLayout.LayoutParams(0, dpToPx(44), 1f)
            setOnClickListener {
                scaffold.dialog.dismiss()
                onPick(currentColor)
            }
        }
    )
    scaffold.bodyHost.addView(btnRow)
    scaffold.dialog.show()
}

/**
 * Applies cohesive green / warm-amber / muted pill styling to permission status badges
 * across [SetupActivity] and [PermissionsActivity].
 */
internal fun Context.applyPermissionBadge(
    badge: android.widget.TextView,
    isGranted: Boolean,
    grantedText: String,
    missingText: String,
    isRequired: Boolean = false
) {
    val isNightMode = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
        android.content.res.Configuration.UI_MODE_NIGHT_YES
    if (isGranted) {
        badge.text = grantedText
        badge.setTextColor(android.graphics.Color.parseColor(if (isNightMode) "#6EE7B7" else "#15803D"))
        badge.backgroundTintList = android.content.res.ColorStateList.valueOf(
            android.graphics.Color.parseColor(if (isNightMode) "#14532D" else "#DCFCE7")
        )
    } else if (isRequired) {
        badge.text = missingText
        badge.setTextColor(android.graphics.Color.parseColor(if (isNightMode) "#FCD34D" else "#B45309"))
        badge.backgroundTintList = android.content.res.ColorStateList.valueOf(
            android.graphics.Color.parseColor(if (isNightMode) "#452A0A" else "#FEF3C7")
        )
    } else {
        badge.text = missingText
        val typedValue = android.util.TypedValue()
        theme.resolveAttribute(com.google.android.material.R.attr.colorOnSurfaceVariant, typedValue, true)
        badge.setTextColor(typedValue.data)
        theme.resolveAttribute(com.google.android.material.R.attr.colorSurfaceContainerHigh, typedValue, true)
        badge.backgroundTintList = android.content.res.ColorStateList.valueOf(typedValue.data)
    }
}
