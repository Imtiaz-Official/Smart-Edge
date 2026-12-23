package com.imi.smartedge.sidebar.panel

import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import rikka.shizuku.Shizuku
import java.util.concurrent.Executors

object AutomationManager {
    private const val TAG = "AutomationManager"
    private const val TOUCH_DISPATCH_SETTLE_MS = 50L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val gestureExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "SmartEdge-Automation").apply { isDaemon = true }
    }

    @Volatile
    private var cachedRootAvailable: Boolean? = null

    fun isShizukuAvailable(): Boolean {
        return try {
            Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (e: Exception) {
            false
        }
    }

    fun isRootAvailable(): Boolean {
        val available = try {
            val process = Runtime.getRuntime().exec("su -c id")
            val reader = process.inputStream.bufferedReader()
            val output = reader.readLine()
            process.waitFor() == 0 && output != null && output.contains("uid=0")
        } catch (e: Exception) {
            false
        }
        cachedRootAvailable = available
        return available
    }

    fun warmUpRootCache() {
        if (cachedRootAvailable == null && !isShizukuAvailable()) {
            gestureExecutor.execute { isRootAvailable() }
        }
    }

    /** Non-blocking check safe to call on the main thread during touch handling. */
    fun hasFastAutomation(): Boolean {
        if (isShizukuAvailable()) return true
        val cached = cachedRootAvailable
        if (cached == null) {
            warmUpRootCache()
            return false
        }
        return cached
    }

    fun requestRootPermission(onResult: (Boolean) -> Unit) {
        // Run a simple command to trigger the SU dialog
        try {
            val process = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
            val thread = Thread {
                try {
                    val exitCode = process.waitFor()
                    onResult(exitCode == 0)
                } catch (e: Exception) {
                    onResult(false)
                }
            }
            thread.start()
        } catch (e: Exception) {
            onResult(false)
        }
    }

    fun isAutomationPossible(): Boolean {
        return isShizukuAvailable() || isRootAvailable()
    }

    fun checkRootAndRequestPermission(context: Context, onResult: (Boolean) -> Unit) {
        if (isRootAvailable()) {
            onResult(true)
            return
        }

        // Check if 'su' binary exists
        val suExists = try {
            Runtime.getRuntime().exec("which su").waitFor() == 0
        } catch (e: Exception) {
            false
        }

        if (suExists) {
            com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
                .setTitle("Root Detected")
                .setIcon(R.drawable.ic_row_shizuku)
                .setMessage("Smart Edge has detected root access. Using root for gestures is more efficient and saves battery compared to the Accessibility Service.\n\nWould you like to grant root permission now?")
                .setPositiveButton("Grant Permission") { _, _ ->
                    requestRootPermission(onResult)
                }
                .setNegativeButton("Not Now") { _, _ ->
                    onResult(false)
                }
                .show()
        } else {
            onResult(false)
        }
    }

    fun execute(command: String): Boolean {
        if (isShizukuAvailable()) {
            return try {
                val process = Shizuku.newProcess(arrayOf("sh", "-c", command), null, null)
                process.waitFor() == 0
            } catch (e: Exception) {
                Log.e(TAG, "Shizuku execution failed: $command", e)
                false
            }
        } else if (isRootAvailable()) {
            return try {
                val process = Runtime.getRuntime().exec(arrayOf("su", "-c", command))
                process.waitFor() == 0
            } catch (e: Exception) {
                Log.e(TAG, "Root execution failed: $command", e)
                false
            }
        }
        return false
    }

    private fun enqueueAsync(
        delayMs: Long = 0L,
        onComplete: (() -> Unit)? = null,
        block: () -> Unit
    ): Boolean {
        if (!isShizukuAvailable() && cachedRootAvailable == false) {
            return false
        }
        gestureExecutor.execute {
            try {
                if (delayMs > 0L) Thread.sleep(delayMs)
                block()
            } catch (e: Exception) {
                Log.e(TAG, "Async automation task failed", e)
            } finally {
                onComplete?.let { callback ->
                    mainHandler.post { callback() }
                }
            }
        }
        return true
    }

    fun performBack() = enqueueAsync { execute("input keyevent 4") }
    fun performHome() = enqueueAsync { execute("input keyevent 3") }
    fun performRecents() = enqueueAsync { execute("input keyevent 187") }
    fun performNotifications() = enqueueAsync { execute("cmd statusbar expand-notifications") }
    fun performQuickSettings() = enqueueAsync { execute("cmd statusbar expand-settings") }
    fun performSplitScreen() = enqueueAsync { execute("cmd statusbar toggle-split-screen") }

    fun performPowerMenu() = enqueueAsync { execute("input keyevent --longpress 26") } // Long press power for menu

    fun performLockScreen() {
        // Locking is tricky via shell. input keyevent 26 (power) is the best fallback
        enqueueAsync { execute("input keyevent 26") }
    }

    fun performPreviousApp() {
        // Previous app is usually two recents taps executed sequentially off the UI thread
        enqueueAsync {
            execute("input keyevent 187")
            Thread.sleep(200)
            execute("input keyevent 187")
        }
    }

    fun takeScreenshot() {
        // Shell screenshot command varies, but 'screencap' is common.
        // However, triggering the system screenshot UI is better.
        enqueueAsync { execute("input keyevent 120") } // KEYCODE_SYSRQ/Screenshot
    }

    @JvmOverloads
    fun tap(x: Float, y: Float, onComplete: (() -> Unit)? = null): Boolean =
        enqueueAsync(delayMs = TOUCH_DISPATCH_SETTLE_MS, onComplete = onComplete) {
            execute("input tap ${x.toInt()} ${y.toInt()}")
        }

    @JvmOverloads
    fun swipe(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long,
        onComplete: (() -> Unit)? = null
    ): Boolean = enqueueAsync(delayMs = TOUCH_DISPATCH_SETTLE_MS, onComplete = onComplete) {
        execute("input swipe ${startX.toInt()} ${startY.toInt()} ${endX.toInt()} ${endY.toInt()} $durationMs")
    }

    fun launchApp(context: Context, packageName: String, windowingMode: Int): Boolean {
        return try {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
            val component = intent.component?.flattenToShortString() ?: return false

            val extraFlags = if (windowingMode == 106) {
                "--ez vivo_small_window true --ez is_vivo_freeform true"
            } else {
                ""
            }
            val cmd = "am start -n $component --windowingMode $windowingMode $extraFlags".trim()
            execute(cmd)
        } catch (e: Exception) {
            Log.e(TAG, "Shell launch failed", e)
            false
        }
    }
}
