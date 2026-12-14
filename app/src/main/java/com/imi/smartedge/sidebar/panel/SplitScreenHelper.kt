package com.imi.smartedge.sidebar.panel

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.util.Log
import org.lsposed.hiddenapibypass.HiddenApiBypass

object SplitScreenHelper {
    private const val TAG = "SplitScreenHelper"

    private const val WINDOWING_MODE_FULLSCREEN = 1
    private const val WINDOWING_MODE_PINNED = 2
    private const val WINDOWING_MODE_SPLIT_SCREEN_PRIMARY = 3
    private const val WINDOWING_MODE_SPLIT_SCREEN_SECONDARY = 4
    private const val WINDOWING_MODE_FREEFORM = 5

    const val MODE_TOP = WINDOWING_MODE_SPLIT_SCREEN_PRIMARY
    const val MODE_BOTTOM = WINDOWING_MODE_SPLIT_SCREEN_SECONDARY
    const val MODE_FREEFORM = WINDOWING_MODE_FREEFORM

    fun launchApp(context: Context, packageName: String, mode: Int) {
        val pm = context.packageManager
        val launchIntent = pm.getLaunchIntentForPackage(packageName) ?: return

        if (mode == WINDOWING_MODE_FREEFORM) {
            launchFreeform(context, launchIntent)
            return
        }

        launchIntent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or
                Intent.FLAG_ACTIVITY_MULTIPLE_TASK
        )

        // OriginOS/FuntouchOS: ask the native multi-window policy to enter split (same request the
        // system's own float-message / launch-adjacent paths send) instead of legacy windowing modes.
        if (VivoUtils.isVivo() && requestVivoSplit(launchIntent, mode)) {
            return
        }

        val options = ActivityOptions.makeBasic()
        try {
            // Android 12L+ / WM Shell (including OriginOS 7) handles split-screen placement via
            // GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN + FLAG_ACTIVITY_LAUNCH_ADJACENT; legacy windowing
            // modes 3/4 are removed in WM Shell and can cause launches to revert to fullscreen.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S_V2) {
                HiddenApiBypass.invoke(
                    ActivityOptions::class.java,
                    options,
                    "setLaunchWindowingMode",
                    mode
                )
                val dm = context.resources.displayMetrics
                val w = dm.widthPixels
                val h = dm.heightPixels
                options.launchBounds = if (mode == MODE_TOP) {
                    Rect(0, 0, w, h / 2)
                } else {
                    Rect(0, h / 2, w, h)
                }
            }

            Log.i(TAG, "Launching split $packageName: mode=$mode, sdk=${Build.VERSION.SDK_INT}")
            context.startActivity(launchIntent, options.toBundle())
        } catch (e: Exception) {
            Log.e(TAG, "Split launch failed: ${e.message}")
            try {
                context.startActivity(launchIntent)
            } catch (e2: Exception) {
                Log.e(TAG, "Fallback split launch failed: ${e2.message}")
            }
        }
    }

    /**
     * Mirrors com.vivo.smartmultiwindow's e9.c.g(): builds a VivoMultiWindowRequest (ENTER) and hands it to
     * IActivityTaskManager.performVivoMultiWindowPolicy(displayId, Bundle). Returns true if the call was
     * delivered without throwing.
     */
    @SuppressLint("PrivateApi")
    private fun requestVivoSplit(intent: Intent, mode: Int): Boolean {
        if (!AutomationManager.isShizukuAvailable()) {
            Log.d(TAG, "Vivo split skipped: Shizuku not available")
            return false
        }
        return try {
            val reqCls = Class.forName("com.vivo.smartmultiwindow.VivoMultiWindowRequest")
            val builder = HiddenApiBypass.invoke(reqCls, null, "createBuilder")
            val builderCls = builder.javaClass
            val position = if (mode == MODE_TOP) VIVO_POSITION_TOP else VIVO_POSITION_BOTTOM

            HiddenApiBypass.invoke(builderCls, builder, "setRequestCode", VIVO_REQUEST_ENTER)
            HiddenApiBypass.invoke(builderCls, builder, "setRequestWay", VIVO_WAY_OTHER)
            HiddenApiBypass.invoke(builderCls, builder, "setDisplayId", 0)
            HiddenApiBypass.invoke(builderCls, builder, "setIntent", intent, 0, position)
            val request = HiddenApiBypass.invoke(builderCls, builder, "build")

            val bundle = android.os.Bundle()
            bundle.putInt("parameters_count", 1)
            bundle.putString("parameter1_type", request.javaClass.name)
            try {
                HiddenApiBypass.invoke(
                    android.os.BaseBundle::class.java, bundle, "putObject", "parameter1_data", request
                )
            } catch (_: Throwable) {
                bundle.putParcelable("parameter1_data", request as android.os.Parcelable)
            }

            val smCls = Class.forName("android.os.ServiceManager")
            val rawBinder = HiddenApiBypass.invoke(smCls, null, "getService", "activity_task") as? android.os.IBinder
                ?: return false
            val wrapped = rikka.shizuku.ShizukuBinderWrapper(rawBinder)
            val stubCls = Class.forName("android.app.IActivityTaskManager\$Stub")
            val atm = HiddenApiBypass.invoke(stubCls, null, "asInterface", wrapped) ?: return false
            val atmIface = Class.forName("android.app.IActivityTaskManager")
            HiddenApiBypass.invoke(atmIface, atm, "performVivoMultiWindowPolicy", 0, bundle)
            Log.d(TAG, "Vivo split requested: position=$position")
            true
        } catch (e: Throwable) {
            Log.w(TAG, "Vivo split request failed: ${e.javaClass.simpleName}: ${e.cause ?: e.message}")
            false
        }
    }

    private const val VIVO_REQUEST_ENTER = 1
    private const val VIVO_WAY_OTHER = 100
    private const val VIVO_POSITION_TOP = 8
    private const val VIVO_POSITION_BOTTOM = 16

    @SuppressLint("BlockedPrivateApi")
    fun launchFreeform(context: Context, intent: Intent) {
        val prefs = PanelPreferences(context)
        val pkg = intent.`package` ?: intent.component?.packageName ?: return
        val modeInt = prefs.freeformWindowingModeInt

        // Prefer Shizuku/Root shell launch when enabled & active (most reliable on OriginOS mode 106).
        // On Vivo (mode 106) we must pass vivofreeform start info through ActivityOptions so the window
        // opens already scaled like the native floating window; `am start` cannot supply it.
        if (modeInt != 106 && prefs.useShellForFreeform && AutomationManager.isAutomationPossible()) {
            if (AutomationManager.launchApp(context, pkg, modeInt)) {
                return
            }
        }

        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (modeInt == 5) {
            intent.addFlags(Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        }

        intent.putExtra("android.intent.extra.WINDOWING_MODE", modeInt)
        intent.putExtra("android.intent.extra.LAUNCH_WINDOWING_MODE", modeInt)
        if (modeInt == 106) {
            intent.putExtra("vivo_small_window", true)
            intent.putExtra("is_vivo_freeform", true)
        }

        try {
            val options = ActivityOptions.makeBasic()
            val dm = context.resources.displayMetrics
            val w = dm.widthPixels
            val h = dm.heightPixels
            val prefersLandscape = detectLandscapeOrientation(context, pkg)

            // Let Vivo OriginOS mode 106 choose its native floating window geometry in Standard mode.
            val bounds: Rect? = when {
                modeInt == 106 && prefs.freeformWindowMode == PanelPreferences.FREEFORM_MODE_STANDARD -> null
                prefs.freeformWindowMode == PanelPreferences.FREEFORM_MODE_PORTRAIT -> {
                    val left = w / 3
                    val top = h / 15
                    Rect(left, top, w - left, h - top)
                }
                prefs.freeformWindowMode == PanelPreferences.FREEFORM_MODE_MAXIMIZED -> Rect(0, 0, w, h)
                prefs.freeformWindowMode == PanelPreferences.FREEFORM_MODE_CUSTOM -> {
                    val winW = (w * prefs.freeformCustomWidth / 100.0).toInt()
                    val winH = (h * prefs.freeformCustomHeight / 100.0).toInt()
                    val left = (w - winW) / 2
                    val top = (h - winH) / 2
                    Rect(left, top, left + winW, top + winH)
                }
                else -> {
                    val factor = if (modeInt == 5) 0.8 else 0.7
                    if (prefersLandscape) {
                        val targetW = if (w > h) (w * factor).toInt() else (w * (factor + 0.1)).toInt()
                        val targetH = (targetW / 1.77).toInt().coerceAtMost((h * (factor + 0.05)).toInt())
                        val left = (w - targetW) / 2
                        val top = (h - targetH) / 2
                        Rect(left, top, left + targetW, top + targetH)
                    } else {
                        val targetH = (h * (factor + 0.05)).toInt()
                        val targetW = (targetH * 9 / 16).toInt().coerceAtMost((w * factor).toInt())
                        val left = (w - targetW) / 2
                        val top = (h - targetH) / 2
                        Rect(left, top, left + targetW, top + targetH)
                    }
                }
            }

            if (modeInt == 106) {
                applyVivoFreeformStartInfo(options, w, h, bounds)
            } else if (bounds != null) {
                options.launchBounds = bounds
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                HiddenApiBypass.invoke(
                    ActivityOptions::class.java,
                    options,
                    "setLaunchWindowingMode",
                    modeInt
                )
            }

            Log.d(TAG, "Launching freeform $pkg: mode=$modeInt, bounds=$bounds")
            context.startActivity(intent, options.toBundle())
        } catch (e: Exception) {
            Log.e(TAG, "Freeform launch failed: ${e.message}")
            if (modeInt == 106 && prefs.useShellForFreeform && AutomationManager.isAutomationPossible() &&
                AutomationManager.launchApp(context, pkg, modeInt)
            ) return
            try {
                context.startActivity(intent)
            } catch (e2: Exception) {
                Log.e(TAG, "Fallback launch failed: ${e2.message}")
            }
        }
    }

    /**
     * Mirrors what com.vivo.smartmultiwindow does (ha.c.c): launchBounds is the *logical* (unscaled) task
     * rect, while "vivofreeform_display_bounds" + "pending_scale" tell the system where/how large the
     * scaled floating window appears on screen from the first frame.
     */
    @SuppressLint("BlockedPrivateApi")
    private fun applyVivoFreeformStartInfo(options: ActivityOptions, w: Int, h: Int, requested: Rect?) {
        val display = requested?.takeIf { !it.isEmpty && it.width() < w } ?: run {
            val dw = (w * 0.75f).toInt()
            val dh = (h * 0.75f).toInt()
            val left = (w - dw) / 2
            val top = (h - dh) / 2
            Rect(left, top, left + dw, top + dh)
        }
        val scale = (display.width().toFloat() / w).coerceIn(0.3f, 1f)
        val logical = Rect(0, 0, (display.width() / scale + 0.5f).toInt(), (display.height() / scale + 0.5f).toInt())

        val info = android.os.Bundle().apply {
            putParcelable("vivofreeform_display_bounds", Rect(display))
            putString("entrance_way", "thirdCalling")
            putInt("screen_orientation", 0)
            putFloat("pending_scale", scale)
            putInt("pending_type", 0)
            putInt("pending_task_id", -1)
            putInt("special_freeform_mode", 0)
            putInt("pending_window_level", 0)
            putInt("pending_adjust_range", -1)
            putBoolean("pending_mini_state", false)
            putBoolean("pendingLandscapeFreeForm", false)
        }
        options.launchBounds = logical
        options.launchDisplayId = 0
        try {
            HiddenApiBypass.invoke(ActivityOptions::class.java, options, "setVivoFreeformStartInfo", info)
        } catch (e: Throwable) {
            Log.w(TAG, "setVivoFreeformStartInfo unavailable: ${e.message}")
        }
        Log.d(TAG, "Vivo freeform display=$display logical=$logical scale=$scale")
    }

    private fun detectLandscapeOrientation(context: Context, pkg: String): Boolean {
        return try {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg)
            val component = launchIntent?.component ?: return false
            val activityInfo = context.packageManager.getActivityInfo(component, PackageManager.GET_META_DATA)
            when (activityInfo.screenOrientation) {
                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
                ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE,
                ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE -> true
                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }
}

