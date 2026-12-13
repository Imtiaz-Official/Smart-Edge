package com.imi.smartedge.sidebar.panel

import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class PanelAppsAdapter(
    private val context: Context,
    private val onRemove: (AppInfo) -> Unit,
    private val onAddClick: (Boolean) -> Unit,
    private val onAppLaunched: () -> Unit,
    private val onFolderClick: (String) -> Unit,
    private val onToolClick: (String) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val panelPrefs = PanelPreferences(context)
    var showAddButton: Boolean = false
        private set
    var isEditMode: Boolean = false // Expose to SidePanelView for ItemTouchHelper
    private var currentColumns: Int = 1
    private var forceFreeform: Boolean = false
    
    private var mutableApps = mutableListOf<AppInfo>()
    val currentList: List<AppInfo> get() = mutableApps

    fun submitList(list: List<AppInfo>?) {
        mutableApps = list?.toMutableList() ?: mutableListOf()
        notifyDataSetChanged()
    }

    fun submitList(list: List<AppInfo>?, commitCallback: Runnable?) {
        mutableApps = list?.toMutableList() ?: mutableListOf()
        notifyDataSetChanged()
        commitCallback?.run()
    }

    fun moveItem(from: Int, to: Int) {
        if (from < 0 || to < 0 || from >= mutableApps.size || to >= mutableApps.size) return
        val item = mutableApps.removeAt(from)
        mutableApps.add(to, item)
        notifyItemMoved(from, to)
    }

    fun getApps(): List<AppInfo> = mutableApps

    fun setShowAddButton(show: Boolean) {
        if (showAddButton != show) {
            showAddButton = show
            isEditMode = show
            notifyDataSetChanged()
        }
    }

    fun setForceFreeform(force: Boolean) {
        forceFreeform = force
    }

    fun setColumns(cols: Int) {
        if (currentColumns != cols) {
            currentColumns = cols
            notifyDataSetChanged()
        }
    }

    fun refreshIcons() {
        notifyDataSetChanged()
    }

    companion object {
        private const val VIEW_TYPE_APP = 0
        private const val VIEW_TYPE_ADD = 1
        private const val VIEW_TYPE_FOLDER = 2
        private const val VIEW_TYPE_TOOL = 3
    }

    inner class AppViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val ivIcon: ImageView = itemView.findViewById(R.id.ivAppIcon)
        val tvName: TextView = itemView.findViewById(R.id.tvAppName)
        val tvNotifBadge: TextView? = itemView.findViewById(R.id.tvNotifBadge)
    }

    inner class AddViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val ivAdd: ImageView = itemView.findViewById(R.id.ivAddIcon)
    }

    override fun getItemViewType(position: Int): Int {
        if (position >= mutableApps.size) return VIEW_TYPE_ADD
        return when (mutableApps[position].type) {
            AppInfo.Type.FOLDER -> VIEW_TYPE_FOLDER
            AppInfo.Type.TOOL -> VIEW_TYPE_TOOL
            else -> VIEW_TYPE_APP
        }
    }

    override fun getItemCount(): Int {
        return if (showAddButton) mutableApps.size + 1 else mutableApps.size
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (viewType) {
            VIEW_TYPE_APP, VIEW_TYPE_FOLDER, VIEW_TYPE_TOOL -> {
                val layoutId = if (panelPrefs.uiTheme == PanelPreferences.THEME_RICH)
                    R.layout.item_panel_app_rich else R.layout.item_panel_app
                
                val view = LayoutInflater.from(parent.context)
                    .inflate(layoutId, parent, false)
                AppViewHolder(view)
            }
            else -> {
                val view = LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_panel_add, parent, false)
                AddViewHolder(view)
            }
        }
    }

    private var highlightIdentifier: String? = null

    fun highlightItem(identifier: String) {
        highlightIdentifier = identifier
        val index = currentList.indexOfFirst { it.identifier == identifier }
        if (index != -1) {
            notifyItemChanged(index)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val scale = context.getAutoScalingFactor() * panelPrefs.scaleFactor
        val isRich = panelPrefs.uiTheme == PanelPreferences.THEME_RICH
        
        if (holder is AppViewHolder) {
            // Restore original sizes + scaling
            var baseIconSize = if (isRich) 44 else 40
            if (currentColumns == 2) baseIconSize = (baseIconSize * 1.1).toInt() // 10% larger in 2-col
            
            val baseTextSize = if (isRich) 9f else 8f

            holder.ivIcon.layoutParams.let { lp ->
                lp.width = (context.dpToPx(baseIconSize) * scale).toInt()
                lp.height = (context.dpToPx(baseIconSize) * scale).toInt()
                holder.ivIcon.layoutParams = lp
            }
            holder.tvName.textSize = baseTextSize * scale
            
            // Keep app labels white for the dark floating panel
            holder.tvName.setTextColor(android.graphics.Color.parseColor("#D9FFFFFF"))

            // Adjust padding for 2-column mode to look more centered
            if (currentColumns == 2) {
                holder.itemView.setPadding(context.dpToPx(8), holder.itemView.paddingTop, context.dpToPx(8), holder.itemView.paddingBottom)
            } else {
                holder.itemView.setPadding(context.dpToPx(2), holder.itemView.paddingTop, context.dpToPx(2), holder.itemView.paddingBottom)
            }

            // Fetch from mutableApps so it stays synchronous with rapid dragging
            val app = if (position < mutableApps.size) mutableApps[position] else return
            
            if (app.type == AppInfo.Type.FOLDER || app.type == AppInfo.Type.TOOL || app.packageName.startsWith("smartedge.shortcut.")) {
                Glide.with(context).clear(holder.ivIcon)
                val iconRes = when {
                    app.type == AppInfo.Type.FOLDER -> R.drawable.ic_section_tools
                    app.packageName == "smartedge.tool.screenshot" -> android.R.drawable.ic_menu_camera
                    app.packageName == "smartedge.tool.tools" -> R.drawable.ic_section_tools
                    app.packageName == "smartedge.tool.volume_up" -> R.drawable.ic_brightness_up // Using placeholders if specific ones not available
                    app.packageName == "smartedge.tool.volume_down" -> R.drawable.ic_brightness_down
                    app.packageName == "smartedge.tool.brightness_up" -> R.drawable.ic_brightness_up
                    app.packageName == "smartedge.tool.brightness_down" -> R.drawable.ic_brightness_down
                    app.packageName == "smartedge.shortcut.one_hand" -> android.R.drawable.ic_menu_crop
                    app.packageName == "smartedge.shortcut.reboot" -> android.R.drawable.ic_lock_power_off
                    else -> android.R.drawable.sym_def_app_icon
                }
                
                // Specific adjustments for placeholders to look like volume
                if (app.packageName.contains("volume")) {
                    holder.ivIcon.setImageResource(R.drawable.ic_plus) // Better placeholder for +
                    if (app.packageName.endsWith("down")) holder.ivIcon.setImageResource(R.drawable.ic_minus)
                }

                holder.ivIcon.setImageResource(iconRes)
                holder.ivIcon.imageTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.WHITE)
                holder.ivIcon.background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(android.graphics.Color.parseColor("#33FFFFFF"))
                    cornerRadius = context.dpToPx(12).toFloat()
                }
                holder.ivIcon.setPadding(context.dpToPx(8), context.dpToPx(8), context.dpToPx(8), context.dpToPx(8))
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
                    holder.ivIcon.clipToOutline = true
                }
                holder.tvNotifBadge?.visibility = View.GONE
            } else {
                Glide.with(context).clear(holder.ivIcon)
                holder.ivIcon.imageTintList = null
                holder.ivIcon.background = null
                holder.ivIcon.setPadding(0, 0, 0, 0)
                
                Glide.with(context)
                    .load(AppIconRequest(app.packageName, panelPrefs.appearanceKey))
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .placeholder(android.R.drawable.sym_def_app_icon)
                    .error(android.R.drawable.sym_def_app_icon)
                    .override((120 * scale).toInt(), (120 * scale).toInt())
                    .into(holder.ivIcon)
                    
                IconShapeHelper.applyShape(holder.ivIcon, panelPrefs.iconShape)

                val notifCount = if (panelPrefs.showIconBadges && app.type != AppInfo.Type.SHORTCUT) {
                    NotificationTrackingService.getNotificationCount(app.packageName)
                } else {
                    0
                }
                if (notifCount > 0) {
                    holder.tvNotifBadge?.visibility = View.VISIBLE
                    holder.tvNotifBadge?.text = if (notifCount > 9) "9+" else notifCount.toString()
                } else {
                    holder.tvNotifBadge?.visibility = View.GONE
                }
            }
                
            if (panelPrefs.showAppNames) {
                holder.tvName.visibility = View.VISIBLE
                holder.tvName.text = app.appName
            } else {
                holder.tvName.visibility = View.GONE
            }
            holder.itemView.contentDescription = app.appName

            if (app.identifier == highlightIdentifier) {
                SpringAnimator.gentleHighlight(holder.itemView)
                highlightIdentifier = null
            }

            holder.itemView.setOnClickListener {
                if (panelPrefs.hapticEnabled) {
                    holder.itemView.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
                }
                SpringAnimator.scalePulse(holder.itemView)

                if (isEditMode && app.type != AppInfo.Type.TOOL) {
                    showRemoveConfirmationDialog(app, holder.bindingAdapterPosition)
                    return@setOnClickListener
                }

                if (app.type == AppInfo.Type.FOLDER) {
                    onFolderClick(app.identifier)
                    return@setOnClickListener
                }

                if (app.type == AppInfo.Type.TOOL) {
                    if (app.packageName == "smartedge.tool.tools") {
                        onFolderClick("smartedge.folder.tools")
                    } else {
                        onToolClick(app.packageName)
                    }
                    return@setOnClickListener
                }

                val launchIntent = when {
                    app.type == AppInfo.Type.SHORTCUT && app.packageName == "smartedge.shortcut.one_hand" -> {
                        Intent(context, PanelAccessibilityService::class.java).apply {
                            action = PanelAccessibilityService.ACTION_ONE_HANDED
                        }
                    }
                    app.type == AppInfo.Type.SHORTCUT && app.packageName == "smartedge.shortcut.reboot" -> {
                        Intent(context, PanelAccessibilityService::class.java).apply {
                            action = PanelAccessibilityService.ACTION_SHOW_POWER_MENU
                        }
                    }
                    app.intentUri != null -> {
                        try {
                            Intent.parseUri(app.intentUri, Intent.URI_INTENT_SCHEME)
                        } catch (e: Exception) {
                            context.packageManager.getLaunchIntentForPackage(app.packageName)
                        }
                    }
                    else -> context.packageManager.getLaunchIntentForPackage(app.packageName)
                }

                if (launchIntent != null) {
                    launchIntent.addFlags(
                        android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                        android.content.Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                    )
                    
                    val shouldFreeform = forceFreeform || (panelPrefs.freeformEnabled && context.isFreeformEnabled())
                    val isAccessibilityShortcut = app.type == AppInfo.Type.SHORTCUT && 
                                               (app.packageName == "smartedge.shortcut.one_hand" || 
                                                app.packageName == "smartedge.shortcut.reboot")
                    
                    if (app.type == AppInfo.Type.APP) {
                        panelPrefs.recordAppLaunch(app.packageName)
                    }
                    if (shouldFreeform && context.isFreeformEnabled() && app.type != AppInfo.Type.SHORTCUT) {
                        launchFreeform(launchIntent)
                    } else {
                        try {
                            if (isAccessibilityShortcut) {
                                context.startService(launchIntent)
                            } else {
                                context.startActivity(launchIntent)
                            }
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                    // Close panel AFTER initiating launch
                    onAppLaunched()
                }
            }

            holder.itemView.setOnLongClickListener {
                if (isEditMode) {
                    return@setOnLongClickListener false // Let ItemTouchHelper handle dragging
                }

                if (!panelPrefs.dragToSplit) {
                    // Enter re-order edit mode on long press so user can freely drag & sort
                    isEditMode = true
                    if (panelPrefs.hapticEnabled) {
                        holder.itemView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                    }
                    return@setOnLongClickListener false
                }

                // Drag to Split Logic
                if (panelPrefs.hapticEnabled) {
                    holder.itemView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                }
                
                val clipData = android.content.ClipData.newPlainText("pkg", app.packageName)
                val shadow = View.DragShadowBuilder(holder.ivIcon)
                
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                    holder.itemView.startDragAndDrop(clipData, shadow, app.packageName, 0)
                } else {
                    @Suppress("DEPRECATION")
                    holder.itemView.startDrag(clipData, shadow, app.packageName, 0)
                }
                
                true
            }
        } else if (holder is AddViewHolder) {
            val baseIconSize = 40
            holder.ivAdd.layoutParams.let { lp ->
                lp.width = (context.dpToPx(baseIconSize) * scale).toInt()
                lp.height = (context.dpToPx(baseIconSize) * scale).toInt()
                holder.ivAdd.layoutParams = lp
            }

            // Revert back to original dark-centric tints for the add button, with custom accent support
            val bgTint = android.graphics.Color.parseColor("#4DFFFFFF")
            val iconTint = if (panelPrefs.useCustomAccent) {
                try { android.graphics.Color.parseColor(panelPrefs.accentColor) } catch (e: Exception) { android.graphics.Color.WHITE }
            } else {
                android.graphics.Color.WHITE
            }
            
            holder.ivAdd.backgroundTintList = android.content.res.ColorStateList.valueOf(bgTint)
            holder.ivAdd.imageTintList = android.content.res.ColorStateList.valueOf(iconTint)

            val tvEdit = holder.itemView.findViewById<TextView>(R.id.tvEdit)
            if (tvEdit != null) {
                if (panelPrefs.showAppNames) {
                    tvEdit.visibility = View.VISIBLE
                    tvEdit.setTextColor(android.graphics.Color.WHITE)
                    tvEdit.textSize = 11f * scale
                } else {
                    tvEdit.visibility = View.GONE
                }
            }
            holder.itemView.contentDescription = context.getString(R.string.picker_btn_edit)

            holder.itemView.animate().cancel()
            holder.itemView.alpha = 1f
            holder.itemView.scaleX = 1f
            holder.itemView.scaleY = 1f
            
            holder.itemView.setOnClickListener {
                if (panelPrefs.hapticEnabled) {
                    holder.itemView.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                }
                SpringAnimator.scalePulse(holder.itemView)
                onAddClick(true)
            }
        }
    }

    @android.annotation.SuppressLint("BlockedPrivateApi")
    private fun launchFreeform(intent: Intent) {
        val pkg = intent.`package` ?: return
        
        // Use Shell Launch engine if enabled and possible
        if (panelPrefs.useShellForFreeform && AutomationManager.isAutomationPossible()) {
            val launched = AutomationManager.launchApp(context, pkg, panelPrefs.freeformWindowingModeInt)
            if (launched) {
                Log.d("PanelAppsAdapter", "Shell launch success: $pkg")
                return
            }
            Log.w("PanelAppsAdapter", "Shell launch failed, falling back to standard launch")
        }

        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        
        // Some OEMs (like Vivo) glitch if MULTIPLE_TASK is used with their native modes
        if (panelPrefs.freeformWindowingModeInt == 5) {
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        }
        
        // Add intent extras that some OEMs/ROMs respect for freeform launching
        intent.putExtra("android.intent.extra.WINDOWING_MODE", panelPrefs.freeformWindowingModeInt)
        intent.putExtra("android.intent.extra.LAUNCH_WINDOWING_MODE", panelPrefs.freeformWindowingModeInt)
        
        // Vivo/OriginOS specific extras
        if (panelPrefs.freeformWindowingModeInt == 106) {
            intent.putExtra("vivo_small_window", true)
            intent.putExtra("is_vivo_freeform", true)
        }
        
        try {
            val options = android.app.ActivityOptions.makeBasic()
            val displayMetrics = context.resources.displayMetrics
            val w = displayMetrics.widthPixels
            val h = displayMetrics.heightPixels
            val prefersLandscape = detectLandscapeOrientation(intent.`package`, intent)

            val bounds: Rect? = when (panelPrefs.freeformWindowMode) {
                PanelPreferences.FREEFORM_MODE_PORTRAIT -> {
                    val left = w / 3
                    val top = h / 15
                    Rect(left, top, w - left, h - top)
                }
                PanelPreferences.FREEFORM_MODE_MAXIMIZED -> Rect(0, 0, w, h)
                PanelPreferences.FREEFORM_MODE_CUSTOM -> {
                    val winW = (w * panelPrefs.freeformCustomWidth / 100.0).toInt()
                    val winH = (h * panelPrefs.freeformCustomHeight / 100.0).toInt()
                    val left = (w - winW) / 2
                    val top = (h - winH) / 2
                    Rect(left, top, left + winW, top + winH)
                }
                else -> {
                    // Use a slightly smaller centered Rect for custom modes (0.7 instead of 0.8)
                    // This helps the OEM engine snap it correctly.
                    val factor = if (panelPrefs.freeformWindowingModeInt == 5) 0.8 else 0.7
                    
                    if (prefersLandscape) {
                        // 16:9 wide aspect for games/landscape apps
                        val targetW = if (w > h) (w * factor).toInt() else (w * (factor + 0.1)).toInt()
                        val targetH = (targetW / 1.77).toInt().coerceAtMost((h * (factor + 0.05)).toInt())
                        val left = (w - targetW) / 2
                        val top = (h - targetH) / 2
                        Rect(left, top, left + targetW, top + targetH)
                    } else {
                        // 9:16 portrait aspect for normal apps (fixed for landscape host)
                        val targetH = (h * (factor + 0.05)).toInt()
                        val targetW = (targetH * 9 / 16).toInt().coerceAtMost((w * factor).toInt())
                        val left = (w - targetW) / 2
                        val top = (h - targetH) / 2
                        Rect(left, top, left + targetW, top + targetH)
                    }
                }
            }
            if (bounds != null) {
                options.launchBounds = bounds
            }
            Log.d("PanelAppsAdapter", "Launching Freeform: pkg=${intent.`package`}, bounds=$bounds")

            // Use HiddenApiBypass instead of direct reflection to avoid F-Droid lint errors
            try {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    org.lsposed.hiddenapibypass.HiddenApiBypass.invoke(
                        android.app.ActivityOptions::class.java,
                        options,
                        "setLaunchWindowingMode",
                        panelPrefs.freeformWindowingModeInt
                    )
                    Log.d("PanelAppsAdapter", "HiddenApiBypass: setLaunchWindowingMode(${panelPrefs.freeformWindowingModeInt}) success")
                }
            } catch (e: Exception) {
                Log.e("PanelAppsAdapter", "HiddenApiBypass fail: ${e.message}")
            }
            context.startActivity(intent, options.toBundle())
            Log.d("PanelAppsAdapter", "startActivity called with options")
        } catch (e: Exception) {
            context.startActivity(intent)
        }
    }

    private fun detectLandscapeOrientation(packageName: String?, intent: Intent? = null): Boolean {
        val pkg = packageName ?: intent?.`package` ?: intent?.component?.packageName ?: return false
        return try {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg)
            val component = launchIntent?.component ?: return false
            val activityInfo = context.packageManager.getActivityInfo(component, android.content.pm.PackageManager.GET_META_DATA)
            when (activityInfo.screenOrientation) {
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE,
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE -> true
                else -> false
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun showRemoveConfirmationDialog(app: AppInfo, position: Int) {
        try {
            val themedContext = ContextThemeWrapper(context, R.style.Theme_SidePanel_M3)
            val dialog = MaterialAlertDialogBuilder(themedContext)
                .setTitle(app.appName)
                .setMessage(R.string.dialog_remove_app_msg)
                .setPositiveButton(R.string.btn_remove) { _, _ ->
                    performRemoveApp(app, position)
                }
                .setNegativeButton(android.R.string.cancel, null)
                .create()

            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                dialog.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
            } else {
                @Suppress("DEPRECATION")
                dialog.window?.setType(WindowManager.LayoutParams.TYPE_SYSTEM_ALERT)
            }
            dialog.show()
        } catch (e: Exception) {
            e.printStackTrace()
            performRemoveApp(app, position)
        }
    }

    private fun performRemoveApp(app: AppInfo, position: Int) {
        onRemove(app)
        val pos = if (position != RecyclerView.NO_POSITION && position < mutableApps.size && mutableApps[position].identifier == app.identifier) {
            position
        } else {
            mutableApps.indexOfFirst { it.identifier == app.identifier }
        }
        if (pos != RecyclerView.NO_POSITION && pos < mutableApps.size) {
            mutableApps.removeAt(pos)
            notifyItemRemoved(pos)
        }
    }
}
