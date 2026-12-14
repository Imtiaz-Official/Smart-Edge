package com.imi.smartedge.sidebar.panel

import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class PanelTileService : TileService() {
    
    companion object {
        private var isProcessingToggle = false
    }

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val prefs = PanelPreferences(this)
        val isEnabled = prefs.serviceEnabled
        val hasEngine = hasActiveControlEngine(prefs) && hasOverlayPermission()
        updateTileInternal(isEnabled, hasEngine)
    }

    private fun updateTileOptimistic(newState: Boolean) {
        val prefs = PanelPreferences(this)
        val hasEngine = hasActiveControlEngine(prefs) && hasOverlayPermission()
        updateTileInternal(newState, hasEngine)
    }

    private fun updateTileInternal(isEnabled: Boolean, hasEngine: Boolean) {
        val tile = qsTile ?: return
        if (isEnabled && hasEngine) {
            tile.state = Tile.STATE_ACTIVE
            tile.label = "Sidebar"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Service Active"
            }
        } else if (isEnabled && !hasEngine) {
            tile.state = Tile.STATE_INACTIVE
            tile.label = "Sidebar"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Setup Required"
            }
        } else {
            tile.state = Tile.STATE_INACTIVE
            tile.label = "Sidebar"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Service Stopped"
            }
        }
        tile.updateTile()
    }

    private fun hasOverlayPermission(): Boolean =
        android.provider.Settings.canDrawOverlays(this)

    override fun onClick() {
        super.onClick()
        
        // 1. Debounce rapid clicks
        if (isProcessingToggle) return
        isProcessingToggle = true

        val prefs = PanelPreferences(this)
        val isEnabled = prefs.serviceEnabled
        
        // 2. Immediate Haptic Feedback
        triggerHapticFeedback()

        // 3. Permission Check (Instant)
        if (!hasOverlayPermission() || !hasActiveControlEngine(prefs)) {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startAction(intent)
            isProcessingToggle = false
            return
        }

        // 4. Optimistic UI Update (Near Instant)
        val targetState = !isEnabled
        updateTileOptimistic(targetState)

        // 5. Background Execution to prevent blocking Tile UI
        Thread {
            try {
                // Centralized Toggle Logic with explicit target state
                prefs.toggleService(this@PanelTileService, forcedState = targetState)
                
                // Keep the debounce active for a short while to prevent system-retriggering 
                // and allow the service to actually start/stop.
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    updateTile()
                    isProcessingToggle = false
                }, 800)
            } catch (e: Exception) {
                e.printStackTrace()
                isProcessingToggle = false
            }
        }.start()
        
        // No shade collapse here, making the toggle seamless for the user!
    }

    private fun startAction(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // For Android 14+, use the official way to collapse and start activity
            startActivityAndCollapse(intent)
        } else {
            // Legacy collapse
            @Suppress("DEPRECATION")
            sendBroadcast(Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS))
            startActivity(intent)
        }
    }

    private fun triggerHapticFeedback() {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = getSystemService(android.content.Context.VIBRATOR_MANAGER_SERVICE) as android.os.VibratorManager
                vibratorManager.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(android.content.Context.VIBRATOR_SERVICE) as android.os.Vibrator
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // Short light tap for tactile feel
                vibrator.vibrate(android.os.VibrationEffect.createOneShot(10, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(10)
            }
        } catch (e: Exception) {
            // Ignore if vibrator fails
        }
    }
}
